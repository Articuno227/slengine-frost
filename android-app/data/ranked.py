"""Rebuild the on-device, anonymous Ranked fallback from one pinned season."""
import hashlib
import json
import re
import struct
import sys
from datetime import date, timedelta
from pathlib import Path
from urllib.request import urlopen
import numpy as np
import pyarrow.compute as pc
import pyarrow.parquet as pq

ROOT = Path(__file__).resolve().parents[1]
CFG = json.loads((ROOT / 'data/window.json').read_text())
ASSETS = ROOT / 'app/src/main/assets'
MIN_N = 250
MAX_BUFFERED_HOLDOUT = 100_000  # At most 32 bytes of int32 data per complete set.
SCALE = 10000
SLOTS = [f't{t}_b{i}_name' for t in (1, 2) for i in range(3)]


def download(path):
    url = ('https://huggingface.co/datasets/EliF77/brawlstars-ranked/resolve/'
           f"{CFG['revision']}/data/season%3Dseason{CFG['season']}/data.parquet")
    if not path.exists():
        with urlopen(url, timeout=150) as src, path.open('wb') as dst:
            while chunk := src.read(1024 * 1024):
                dst.write(chunk)
    with path.open('rb') as f:
        if hashlib.file_digest(f, 'sha256').hexdigest() != CFG['sha256']:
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
        days = pc.fill_null(pc.utf8_slice_codeunits(chunk.column('battle_time'), 0, 8), '')
        in_window = pc.and_(pc.greater_equal(days, start), pc.less(days, end)).to_numpy(zero_copy_only=False)
        held = pc.greater_equal(days, valid).to_numpy(zero_copy_only=False)
        m = encoded(chunk.column('map'), maps)
        y = encoded(chunk.column('record'), outcomes)
        b = np.array([encoded(chunk.column(k), keys) for k in SLOTS]).T
        good = (in_window & (m >= 0) & (y >= 0) &
                (b.min(axis=1) >= 0) & (np.diff(np.sort(b), axis=1) > 0).all(axis=1))
        yield m[good], b[good], y[good], held[good]


def add(counts, m, b, y):
    if not len(m):
        return
    # Linearize (win, map, pick, partner) in the same order as counts[kind].
    # The ally diagonal counts single picks. Each other ordered pair occurs once.
    maps, picks = counts.shape[2:4]
    teams = np.ascontiguousarray(b.T, dtype=np.intp)
    for team, opponents, win in [(teams[:3], teams[3:], y), (teams[3:], teams[:3], 1-y)]:
        offset = (win.astype(np.intp) * maps + m) * picks
        rows = (offset + team) * picks
        for dest, partners in [(counts[0], team), (counts[1], opponents)]:
            cells = rows[:, None, :] + partners[None, :, :]
            dest += np.bincount(cells.ravel(), minlength=dest.size).reshape(dest.shape)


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


def compare(path, maps, keys, cfg, model, *, holdout=None):
    _, base, pair = model
    correct = np.zeros(2)
    num = 0
    if holdout is None:
        holdout = ((m[v], b[v], y[v]) for m, b, y, v in batches(path, maps, keys, cfg))
    for m, b, y in holdout:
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



def write_binary(out, labels, base, pairs):
    """Losslessly omit redundant pair cells only when the quantized arrays prove it safe.

    DCQ2: original four labels and full base; for each map, ally upper triangle
    (diagonal included), then for each map, opponent strict upper triangle.
    If a future model has directed ally effects or non-antisymmetric opponent
    effects, preserve every value using the original DCQ1 format instead.
    """
    width = base.shape[1]
    assert base.ndim == 2 and pairs.shape == (2, base.shape[0], width, width)
    # Promote before negation: int16(-32768) cannot safely be negated.
    enemy = pairs[1].astype(np.int32)
    compact = (np.array_equal(pairs[0], pairs[0].swapaxes(1, 2)) and
               np.array_equal(enemy, -enemy.swapaxes(1, 2)))
    magic = b'DCQ2' if compact else b'DCQ1'
    with out.open('wb') as f:
        f.write(magic)
        for label in labels:
            raw = label.encode('ascii')
            f.write(struct.pack('>H', len(raw)) + raw)
        f.write(base.astype('>i2', copy=False).tobytes())
        if compact:
            ally_rows, ally_cols = np.triu_indices(width)
            enemy_rows, enemy_cols = np.triu_indices(width, k=1)
            f.write(pairs[0][:, ally_rows, ally_cols].astype('>i2', copy=False).tobytes())
            f.write(pairs[1][:, enemy_rows, enemy_cols].astype('>i2', copy=False).tobytes())
        else:
            f.write(pairs.astype('>i2', copy=False).tobytes())
    return magic


def build(path, out, cfg, maps, keys, minimum=100000):
    shape = (2, 2, len(maps), len(keys), len(keys))
    train, hold = np.zeros(shape, np.int32), np.zeros(shape, np.int32)
    seen = held = 0
    holdout = []
    for m, b, y, valid in batches(path, maps, keys, cfg):
        seen += len(m)
        training = ~valid
        add(train, m[training], b[training], y[training])
        if valid.any():
            block = m[valid], b[valid], y[valid]
            add(hold, *block)
            # Reuse encoded rows only for scoring after fit(train). For larger
            # windows release the buffer and fall back to a second streaming pass.
            held += len(block[0])
            if held > MAX_BUFFERED_HOLDOUT:
                holdout = None
            else:
                holdout.append(block)
    if seen < minimum or not train.any():
        raise ValueError(f'Insufficient complete sets: {seen}')
    size, accuracy = compare(path, maps, keys, cfg, fit(train), holdout=holdout)
    use_pairs = accuracy[1] > accuracy[0] and accuracy[1] > .5
    if max(accuracy) <= .5:
        raise ValueError('Held-out team prediction did not beat chance')
    n, base, pairs = fit(train + hold)
    assert n.sum() == 6 * seen and ((train + hold)[1].sum() == 18 * seen)
    if not use_pairs:
        pairs.fill(0)
    encoded_scores = np.rint(np.clip(base, -.25, .25) * SCALE).astype('>i2')
    encoded_scores[n < MIN_N] = -32768
    magic = write_binary(out, [cfg['start'], cfg['expireExclusive'], ','.join(keys), ','.join(maps)],
                         encoded_scores, np.rint(pairs * SCALE).astype('>i2'))
    print(json.dumps(dict(sets=seen, train=seen-size, holdout=size, solo=round(accuracy[0], 5),
                          with_pairs=round(accuracy[1], 5), pairs_enabled=bool(use_pairs),
                          maps=int((n.sum(axis=1)>0).sum()), brawlers=int((n.sum(axis=0)>0).sum()),
                          supported_cells=int((n >= MIN_N).sum()), format=magic.decode("ascii"), bytes=out.stat().st_size)))


if __name__ == '__main__':
    source = Path(sys.argv[1])
    download(source)
    catalog = json.loads((ASSETS / 'builds.json').read_text())
    build(source, ASSETS / 'ranked.bin', CFG, {m:i for i,m in enumerate(catalog['maps'])},
          {k:i for i,k in enumerate(sorted(catalog['b']))})
