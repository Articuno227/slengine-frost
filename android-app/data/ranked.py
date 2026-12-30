"""Rebuild the on-device, anonymous Ranked fallback from one pinned season."""
import hashlib
import json
import re
import struct
import sys
from tempfile import TemporaryDirectory
from datetime import date, timedelta
from pathlib import Path
from urllib.request import urlopen
import numpy as np
import pyarrow.compute as pc
import pyarrow.parquet as pq

from independent import audit

ROOT = Path(__file__).resolve().parents[1]
CFG = json.loads((ROOT / 'data/window.json').read_text())
ASSETS = ROOT / 'app/src/main/assets'
MIN_N = 250
SCALE = 10000
SLOTS = [f't{t}_b{i}_name' for t in (1, 2) for i in range(3)]


def download(path, cfg=CFG):
    url = ('https://huggingface.co/datasets/EliF77/brawlstars-ranked/resolve/'
           f"{cfg['revision']}/data/season%3Dseason{cfg['season']}/data.parquet")
    if not path.exists():
        with urlopen(url, timeout=150) as src, path.open('wb') as dst:
            while chunk := src.read(1024 * 1024):
                dst.write(chunk)
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != cfg['sha256']:
            raise ValueError('Unexpected ranked source digest')


def norm(s):
    return re.sub('[^A-Z0-9]', '', (s or '').upper())


def encoded(col, labels):
    a = col.dictionary_encode()
    table = np.array([labels.get(norm(x), -1) for x in a.dictionary.to_pylist()] + [-1], dtype=np.int32)
    return table[pc.fill_null(a.indices, -1).to_numpy()]


def window(cfg):
    patch, start, valid, end, expiry = [date.fromisoformat(cfg[k]) for k in
        ('balance', 'start', 'validation', 'endExclusive', 'expireExclusive')]
    if not patch < start < valid < end <= expiry <= end + timedelta(days=14):
        raise ValueError('Use complete post-patch UTC days and a held-out final period')
    return [d.strftime('%Y%m%d') for d in (start, valid, end)]


def batches(path, maps, keys, cfg):
    start, valid, end = window(cfg)
    # Read no tags, names of players or other identifiers. The source deduplicates sets.
    fields = ['battle_time', 'record', 'map'] + SLOTS
    outcomes = {'T1T1': 1, 'T2T1T1': 1, 'T1T2T1': 1, 'T2T2': 0, 'T1T2T2': 0, 'T2T1T2': 0}
    for chunk in pq.ParquetFile(path).iter_batches(batch_size=100000, columns=fields):
        dates = pc.utf8_slice_codeunits(chunk.column('battle_time'), 0, 8)
        days = pc.fill_null(dates, '').to_numpy(zero_copy_only=False)
        m = encoded(chunk.column('map'), maps)
        y = encoded(chunk.column('record'), outcomes)
        b = np.array([encoded(chunk.column(k), keys) for k in SLOTS]).T
        good = ((days >= start) & (days < end) & (m >= 0) & (y >= 0) &
                (b.min(axis=1) >= 0) & (np.diff(np.sort(b), axis=1) > 0).all(axis=1))
        yield m[good], b[good], y[good], (days[good] >= valid)


def add(counts, m, b, y):
    # Each team contributes three single picks, six ordered ally pairs and nine opponents.
    for a, other, win in [(b[:, :3], b[:, 3:], y), (b[:, 3:], b[:, :3], 1-y)]:
        for i in range(3):
            x = a[:, i]
            np.add.at(counts[0], (win, m, x, x), 1)
            for j in range(3):
                if i != j:
                    np.add.at(counts[0], (win, m, x, a[:, j]), 1)
                np.add.at(counts[1], (win, m, x, other[:, j]), 1)


def fit(counts):
    n = counts.sum(axis=1)
    delta = counts[:, 1] - n * .5
    total = n[0].diagonal(axis1=1, axis2=2)
    base = delta[0].diagonal(axis1=1, axis2=2) / (total + 500)
    # Subtract the two map effects, then shrink noisy interactions toward zero.
    residual = base[:, :, None] + np.array([1, -1])[:, None, None, None] * base[:, None, :]
    pair = np.clip((delta - residual * n) / (n + 300), -.06, .06)
    pair[n < 50] = 0
    return total, base, pair


def compare(path, maps, keys, cfg, model):
    _, base, pair = model
    correct = np.zeros(2)
    num = 0
    for m, b, y, valid in batches(path, maps, keys, cfg):
        m, b, y = m[valid], b[valid], y[valid]
        solo = np.zeros(len(m))
        extra = solo.copy()
        for team, opponent, sign in [(b[:, :3], b[:, 3:], 1), (b[:, 3:], b[:, :3], -1)]:
            for i in range(3):
                solo += sign * base[m, team[:, i]]
                for j in range(3):
                    if j != i:
                        extra += sign * pair[0, m, team[:, i], team[:, j]] / 2
                    extra += sign * pair[1, m, team[:, i], opponent[:, j]] / 3
        for i, score in enumerate([solo, solo + extra]):
            correct[i] += ((score > 0) == y)[score != 0].sum() + .5 * (score == 0).sum()
        num += len(m)
    if not num:
        raise ValueError('No complete validation sets')
    return num, correct / num


def build(path, out, cfg, maps, keys, minimum=100000):
    shape = (2, 2, len(maps), len(keys), len(keys))
    train, hold = np.zeros(shape, np.int32), np.zeros(shape, np.int32)
    seen = 0
    for m, b, y, valid in batches(path, maps, keys, cfg):
        seen += len(m)
        for into, group in [(train, ~valid), (hold, valid)]:
            add(into, m[group], b[group], y[group])
    if seen < minimum or not train.any():
        raise ValueError(f'Insufficient complete sets: {seen}')
    size, accuracy = compare(path, maps, keys, cfg, fit(train))
    use_pairs = accuracy[1] > accuracy[0] and accuracy[1] > .5
    if max(accuracy) <= .5:
        raise ValueError('Held-out team prediction did not beat chance')
    n, base, pairs = fit(train + hold)
    assert n.sum() == 6 * seen and ((train + hold)[1].sum() == 18 * seen)
    if not use_pairs:
        pairs.fill(0)
    encoded_scores = np.rint(np.clip(base, -.25, .25) * SCALE).astype('>i2')
    encoded_scores[n < MIN_N] = -32768
    with out.open('wb') as f:
        f.write(b'DCQ1')
        for label in [cfg['start'], cfg['expireExclusive'], ','.join(keys), ','.join(maps)]:
            raw = label.encode('ascii')
            f.write(struct.pack('>H', len(raw)) + raw)
        f.write(encoded_scores.tobytes())
        f.write(np.rint(pairs * SCALE).astype('>i2').tobytes())
    print(json.dumps(dict(sets=seen, train=seen-size, holdout=size, solo=round(accuracy[0], 5),
                          with_pairs=round(accuracy[1], 5), pairs_enabled=bool(use_pairs),
                          maps=int((n.sum(axis=1)>0).sum()), brawlers=int((n.sum(axis=0)>0).sum()),
                          supported_cells=int((n >= MIN_N).sum()), bytes=out.stat().st_size)))


# Only the original window may use the old two-way split. Never roll it forward.
LEGACY_SHA = '85506a9fc212c1be6a256a414a36ff9ac3f9510d890364c2bbfe22edcd0a1a95'
LEGACY_END = date(2026, 12, 26)


def needs_audit(cfg):
    window(cfg)
    if cfg['sha256'] == LEGACY_SHA:
        if (cfg['season'], cfg['revision'], cfg['balance'], cfg['start'], cfg['validation'],
            cfg['endExclusive'], cfg.get('testEndExclusive')) != (
                57, '6149ec700681ca209e8330ee45de22b915df83a9', '2026-11-11', '2026-12-17',
                '2026-12-25', LEGACY_END.isoformat(), None):
            raise ValueError('Cannot re-date the original season 57 sample')
        return False  # window() already caps its expiry at 2027-01-09.
    if not (re.fullmatch('[0-9a-f]{40}', cfg['revision']) and
            re.fullmatch('[0-9a-f]{64}', cfg['sha256'])):
        raise ValueError('Pin a revision and Parquet SHA-256')
    if date.fromisoformat(cfg['balance']) < date(2026, 11, 11):
        raise ValueError('Balance reference predates the confirmed patch')
    if date.fromisoformat(cfg['validation']) < LEGACY_END or not cfg.get('testEndExclusive'):
        raise ValueError('Reserve new UTC days for selection and independent testing')
    return True


def checked_build(source, out, cfg, maps, keys):
    independent = needs_audit(cfg)
    download(source, cfg)
    with TemporaryDirectory(dir=out.parent) as tmp:
        frozen = Path(tmp) / out.name
        build(source, frozen, cfg, maps, keys)
        if independent:
            report = audit(source, frozen, cfg, maps, keys)
            print(json.dumps({'independent': report}))
            if report['frozen'] <= .5 or report['delta_pp'] < 0:
                raise ValueError('Independent test failed; do not retune on this test set')
        frozen.replace(out)


if __name__ == '__main__':
    catalog = json.loads((ASSETS / 'builds.json').read_text())
    checked_build(Path(sys.argv[1]), ASSETS / 'ranked.bin', CFG,
                  {m:i for i,m in enumerate(catalog['maps'])},
                  {k:i for i,k in enumerate(sorted(catalog['b']))})
