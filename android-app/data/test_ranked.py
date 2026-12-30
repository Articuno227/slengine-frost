from pathlib import Path
import tempfile
import struct
import unittest
import pyarrow as pa
import pyarrow.parquet as pq
import ranked


def read_fixture(path, maps, width):
    raw = path.read_bytes()
    magic = raw[:4]
    offset = 4
    labels = []
    for _ in range(4):
        n, = struct.unpack_from('>H', raw, offset)
        offset += 2
        labels.append(raw[offset:offset+n].decode('ascii'))
        offset += n
    values = ranked.np.frombuffer(raw[offset:], dtype='>i2')
    count = maps * width
    base = values[:count].reshape(maps, width)
    if magic == b'DCQ1':
        pairs = values[count:].reshape(2, maps, width, width)
    else:
        assert magic == b'DCQ2'
        pairs = ranked.np.zeros((2, maps, width, width), dtype='>i2')
        row, col = ranked.np.triu_indices(width)
        n = maps * len(row)
        ally = values[count:count+n].reshape(maps, len(row))
        pairs[0][:, row, col] = ally
        pairs[0][:, col, row] = ally
        row, col = ranked.np.triu_indices(width, k=1)
        enemy = values[count+n:].reshape(maps, len(row))
        pairs[1][:, row, col] = enemy
        pairs[1][:, col, row] = -enemy
    return magic, labels, base, pairs


class RankedTest(unittest.TestCase):
    def test_window_uses_full_post_patch_days(self):
        with self.assertRaises(ValueError):
            ranked.window(dict(ranked.CFG, balance=ranked.CFG['start']))
        with self.assertRaises(ValueError):
            ranked.window(dict(ranked.CFG, validation=ranked.CFG['endExclusive']))

    def test_split_filter_signs_and_binary(self):
        with tempfile.TemporaryDirectory() as d:
            a, b = Path(d) / 'sets.parquet', Path(d) / 'ranked.bin'
            maps = {'GEMFORT': 0}
            keys = {k:i for i,k in enumerate('ABCDEF')}
            start, valid, end = ranked.window(ranked.CFG)
            def row(day, names, result):
                return dict(zip(ranked.SLOTS, names), record=result, map='Gem Fort',
                            battle_time=day + 'T060000.000Z')
            rows = [row(start, 'ABCDEF', 'T1-T1'), row(start, 'DEFABC', 'T2-T1-T2')] * 150
            rows += [row(valid, 'ABCDEF', 'T1-T1'), row(valid, 'DEFABC', 'T2-T2')]
            rows += [row(end, 'ABCDEF', 'T1-T1'), row('20260101', 'ABCDEF', 'T1-T1'),
                     row(start, 'ABCDEF', 'T1'), row(start, 'ABCDEF', 'T1-T2'),
                     row(start, 'ABCDEX', 'T1-T1'), row(start, 'ABCDEC', 'T1-T1')]
            pq.write_table(pa.Table.from_pylist(rows), a)
            m, teams, y, held = next(ranked.batches(a, maps, keys, ranked.CFG))
            self.assertEqual((len(m), held.sum(), y.sum()), (302, 2, 151))
            ranked.build(a, b, ranked.CFG, maps, keys, minimum=1)
            magic, _, scores, _ = read_fixture(b, 1, 6)
            self.assertEqual(magic, b'DCQ2')
            self.assertGreater(scores[0, 0], 0)
            self.assertEqual(scores[0, 0], -scores[0, 3])


    def test_count_accumulation_matches_independent_oracle(self):
        """Protect count-kernel optimizations: repeated indices, chunks and both teams."""
        np = ranked.np
        rng = np.random.default_rng(20261230)
        map_count, width = 4, 17
        teams = np.array([rng.choice(width, size=6, replace=False) for _ in range(80)], dtype=np.int32)
        maps = rng.integers(map_count, size=len(teams), dtype=np.int32)
        wins = rng.integers(2, size=len(teams), dtype=np.int32)
        # Duplicate fixtures force collisions (advanced indexing += would silently undercount).
        teams = np.concatenate([teams, teams[:13].repeat(17, axis=0)])
        maps = np.concatenate([maps, maps[:13].repeat(17)])
        wins = np.concatenate([wins, wins[:13].repeat(17)])
        shape = (2, 2, map_count, width, width)
        expected = np.zeros(shape, dtype=np.int32)
        for map_id, row, result in zip(maps, teams, wins):
            for own, other, win in ((row[:3], row[3:], result), (row[3:], row[:3], 1-result)):
                for x in own:
                    for a in own:
                        expected[0, win, map_id, x, a] += 1
                    for opponent in other:
                        expected[1, win, map_id, x, opponent] += 1
        actual = np.zeros_like(expected)
        for indices in (slice(0, 0), slice(0, 10), slice(10, -1), slice(-1, None)):
            ranked.add(actual, maps[indices], teams[indices], wins[indices])
        np.testing.assert_array_equal(actual, expected)
        self.assertEqual(int(actual[0].sum()), 18 * len(teams))
        self.assertEqual(int(actual[1].sum()), 18 * len(teams))
        # Accumulation semantics include a preexisting array, not just a zero destination.
        ranked.add(actual, maps, teams, wins)
        np.testing.assert_array_equal(actual, 2 * expected)

    def test_batch_filter_rejects_null_unknown_duplicate_and_boundary_rows(self):
        """Only complete, uniquely picked, in-window sets are eligible for the local data."""
        with tempfile.TemporaryDirectory() as d:
            path = Path(d) / 'filter.parquet'
            start, valid, end = ranked.window(ranked.CFG)
            def row(day, brawlers='ABCDEF', result='T1-T1', map_name='Gem Fort'):
                return dict(zip(ranked.SLOTS, brawlers), record=result, map=map_name,
                            battle_time=None if day is None else day + 'T060000.000Z')
            rows = [row(start), row(valid, 'FEDCBA', 'T2-T2'), row(end), row(None),
                    row(start, 'ABCDEC'), row(start, 'ABCDEX'), row(start, 'ABCDEF', None),
                    row(start, 'ABCDEF', 'T1-T2'), row(start, 'ABCDEF', map_name=None),
                    row(start, 'ABCDEF', map_name='Unknown map')]
            missing = row(start); missing[ranked.SLOTS[0]] = None
            rows.append(missing)
            pq.write_table(pa.Table.from_pylist(rows), path, row_group_size=3)
            batches = list(ranked.batches(path, {'GEMFORT': 0}, {k:i for i,k in enumerate('ABCDEF')}, ranked.CFG))
            maps, teams, wins, valid_flags = [ranked.np.concatenate([batch[i] for batch in batches]) for i in range(4)]
            self.assertEqual(maps.tolist(), [0, 0])
            self.assertEqual(teams.tolist(), [list(range(6)), list(reversed(range(6)))])
            self.assertEqual(wins.tolist(), [1, 0])
            self.assertEqual(valid_flags.tolist(), [False, True])

    def test_compact_roundtrip_and_asymmetric_fallback(self):
        np = ranked.np
        labels = ['2026-12-17', '2027-01-09', 'A,B,C', 'M1,M2']
        base = np.array([[-32768, 1, -1], [32767, 0, 123]], dtype='>i2')
        ally = np.array([[[4, -5, 8], [-5, 6, -9], [8, -9, 11]],
                         [[-4, 5, -8], [5, -6, 9], [-8, 9, -11]]], dtype='>i2')
        enemy = np.array([[[0, 7, -6], [-7, 0, 4], [6, -4, 0]],
                          [[0, -7, 6], [7, 0, -4], [-6, 4, 0]]], dtype='>i2')
        pairs = np.stack([ally, enemy])
        with tempfile.TemporaryDirectory() as d:
            p = Path(d) / 'ranked.bin'
            def check(expected, data):
                self.assertEqual(ranked.write_binary(p, labels, base, data), expected)
                magic, got_labels, got_base, got_pairs = read_fixture(p, 2, 3)
                self.assertEqual(magic, expected)
                self.assertEqual(got_labels, labels)
                np.testing.assert_array_equal(got_base, base)
                np.testing.assert_array_equal(got_pairs, data)
                return p.stat().st_size
            compact_size = check(b'DCQ2', pairs)
            for change in [(0, 0, 0, 1, 123), (1, 0, 0, 1, 123),
                           (1, 0, 0, 0, 1), (1, 0, 0, 1, -32768)]:
                directed = pairs.copy()
                t, m, r, c, v = change
                directed[t, m, r, c] = v
                dense_size = check(b'DCQ1', directed)
                # Exactly one N^2 matrix per map is omitted.
                self.assertEqual(dense_size - compact_size, 2*2*3*3)


if __name__ == '__main__':
    unittest.main()
