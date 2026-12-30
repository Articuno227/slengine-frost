"""Audit a frozen DCQ1 on later UTC days. No fitting, model choice or player IDs."""
from collections import Counter
from datetime import date, datetime, timedelta, timezone
from hashlib import sha256
from pathlib import Path
import re

import numpy as np
import pyarrow.dataset as ds


def decode(path, cfg, maps, keys):
    raw = Path(path).read_bytes()
    header = bytearray(b'DCQ1')
    for label in (cfg['start'], cfg['expireExclusive'], ','.join(keys), ','.join(maps)):
        data = label.encode('ascii')
        header.extend(len(data).to_bytes(2, 'big') + data)
    m, k = len(maps), len(keys)
    if not raw.startswith(header) or len(raw) != len(header) + 2*m*k*(1 + 2*k):
        raise ValueError('DCQ1 header, catalogue or length mismatch')
    scores = np.frombuffer(raw, dtype='>i2', offset=len(header)).astype(np.int64)
    return (scores[:m*k].reshape(m, k), scores[m*k:].reshape(2, m, k, k),
            sha256(raw).hexdigest())


def evaluate(rows, base, pairs):
    # Common support for both scores. Integer sixths keep exact ties exact.
    m, *slots, y = np.asarray(rows, dtype=np.int32).T
    a, b = np.array(slots[:3]).T, np.array(slots[3:]).T
    keep = ((base[m[:, None], a] != -32768) & (base[m[:, None], b] != -32768)).all(1)
    m, a, b, y = m[keep], a[keep], b[keep], y[keep]
    solo = 6 * (base[m[:, None], a] - base[m[:, None], b]).sum(1)
    full = solo.copy()
    for i in range(3):
        for j in range(3):
            if i != j:
                full += 3 * (pairs[0, m, a[:, i], a[:, j]] - pairs[0, m, b[:, i], b[:, j]])
            full += 2 * (pairs[1, m, a[:, i], b[:, j]] - pairs[1, m, b[:, i], a[:, j]])
    def points(score):
        return (1 + np.sign(score) * (2*y - 1)) / 2
    s, f = points(solo), points(full)
    return dict(scored=len(m), solo_points=float(s.sum()), frozen_points=float(f.sum()),
                improved=int((f > s).sum()), worsened=int((f < s).sum()))


def audit(source, binary, cfg, maps, keys):
    valid, cutoff, stop = (date.fromisoformat(cfg[k]) for k in
                           ('validation', 'endExclusive', 'testEndExclusive'))
    if not valid < cutoff < stop <= min(datetime.now(timezone.utc).date(),
                                      date.fromisoformat(cfg['expireExclusive'])):
        raise ValueError('Expected a later, closed UTC test interval')
    base, pairs, digest = decode(binary, cfg, maps, keys)
    fields = ['battle_time', 'record', 'map'] + [
        f't{team}_b{i}_name' for team in (1, 2) for i in range(3)]
    outcomes = {'T1-T1': 1, 'T2-T1-T1': 1, 'T1-T2-T1': 1,
                'T2-T2': 0, 'T1-T2-T2': 0, 'T2-T1-T2': 0}
    def index(labels):
        ids = {label: i for i, label in enumerate(labels)}
        cache = {}
        def lookup(name):
            if name not in cache:
                cache[name] = ids.get(re.sub('[^A-Z0-9]', '', (name or '').upper()), -1)
            return cache[name]
        return lookup
    map_id, pick_id = index(maps), index(keys)
    dataset = ds.dataset(str(source), format='parquet')
    clock = ds.field('battle_time')
    result, total = {}, Counter()
    day = valid
    while day < stop:
        tomorrow = day + timedelta(days=1)
        mask = (clock >= day.strftime('%Y%m%d')) & (clock < tomorrow.strftime('%Y%m%d'))
        hours, stats = set(), Counter()
        for batch in dataset.to_batches(columns=fields, filter=mask, batch_size=65536):
            stats['raw'] += batch.num_rows
            rows = []
            for ts, record, name, *six in zip(*(c.to_pylist() for c in batch.columns)):
                m, y = map_id(name), outcomes.get(record)
                team = [pick_id(x) for x in six]
                if m < 0 or y is None or -1 in team or len(set(team)) != 6:
                    continue
                if not re.fullmatch(r'[0-9]{8}T(?:[01][0-9]|2[0-3])[0-5][0-9][0-5][0-9]\.\d{3}Z', ts):
                    raise ValueError('Invalid UTC timestamp')
                hours.add(ts[9:11])
                rows.append((m, *team, y))
            stats['accepted'] += len(rows)
            if day >= cutoff and rows:
                stats.update(evaluate(rows, base, pairs))
        if len(hours) != 24:
            raise ValueError(f'{day}: only {len(hours)}/24 UTC hours with usable sets')
        if day >= cutoff:
            if not stats['scored']:
                raise ValueError(f'{day}: no supported final lineups')
            total.update(stats)
        result[str(day)] = dict(stats, split='test' if day >= cutoff else 'selection')
        day = tomorrow
    n = total['scored']
    return dict(days=result, binary_sha256=digest, scored=n, accepted=total['accepted'],
                solo=total['solo_points']/n, frozen=total['frozen_points']/n,
                delta_pp=100*(total['frozen_points'] - total['solo_points'])/n)
