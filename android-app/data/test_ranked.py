from pathlib import Path
import tempfile
import unittest
import pyarrow as pa
import pyarrow.parquet as pq
import ranked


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
            self.assertEqual(b.read_bytes()[:4], b'DCQ1')
            scores = ranked.np.frombuffer(b.read_bytes()[-156:], dtype='>i2')
            self.assertGreater(scores[0], 0)
            self.assertEqual(scores[0], -scores[3])


if __name__ == '__main__':
    unittest.main()
