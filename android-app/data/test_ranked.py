import hashlib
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


class IndependentTest(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.path = Path(self.tmp.name) / 'sample.parquet'
        self.out = self.path.with_suffix('.bin')
        self.maps = {'GEMFORT': 0}
        self.keys = {k:i for i,k in enumerate('ABCDEF')}
        self.cfg = dict(season=57, revision='a'*40, balance='2026-11-11',
                        start='2026-12-18', validation='2026-12-26',
                        endExclusive='2026-12-27', testEndExclusive='2026-12-28',
                        expireExclusive='2027-01-10')
        self.out.write_bytes(b'previous')

    def sample(self, hours=24, reverse=False):
        def row(day, hour, result):
            return dict(zip(ranked.SLOTS, 'ABCDEF'), map='Gem Fort', record=result,
                        battle_time=f'202612{day}T{hour:02d}0000.000Z')
        rows = [row(18, 0, 'T1-T1')] * 100000
        rows += [row(26, h, 'T1-T1') for h in range(24)]
        rows += [row(27, h, 'T2-T2' if reverse else 'T1-T1') for h in range(hours)]
        rows += [row(28, 0, 'T2-T2'), row(27, 1, 'T1')]
        pq.write_table(pa.Table.from_pylist(rows), self.path)
        self.cfg['sha256'] = hashlib.sha256(self.path.read_bytes()).hexdigest()

    def run_build(self):
        ranked.checked_build(self.path, self.out, self.cfg, self.maps, self.keys)

    def test_legacy_cannot_be_relabelled(self):
        with self.assertRaisesRegex(ValueError, 're-date'):
            ranked.needs_audit(dict(self.cfg, sha256=ranked.LEGACY_SHA))
        with self.assertRaises(ValueError):
            ranked.needs_audit(dict(self.cfg, sha256='b'*64, validation='2026-12-25'))
        with self.assertRaises(ValueError):
            ranked.needs_audit(dict(self.cfg, sha256='b'*64, testEndExclusive=None))

    def test_bad_digest(self):
        self.sample()
        self.cfg['sha256'] = '0'*64
        with self.assertRaisesRegex(ValueError, 'digest'):
            self.run_build()
        self.assertEqual(self.out.read_bytes(), b'previous')

    def test_frozen_model_and_boundaries(self):
        self.sample()
        self.run_build()
        report = ranked.audit(self.path, self.out, self.cfg, self.maps, self.keys)
        self.assertEqual((report['scored'], report['frozen'], report['solo']), (24, 1, 1))
        self.assertEqual(report['days']['2026-12-27']['raw'], 25)
        self.assertEqual(report['days']['2026-12-26']['split'], 'selection')
        self.sample(reverse=True)
        other = self.path.with_suffix('.other')
        ranked.build(self.path, other, self.cfg, self.maps, self.keys)
        self.assertEqual(self.out.read_bytes(), other.read_bytes())
        with self.assertRaisesRegex(ValueError, 'Independent test failed'):
            self.run_build()
        self.out.write_bytes(other.read_bytes()[:-1])
        with self.assertRaisesRegex(ValueError, 'DCQ1'):
            ranked.audit(self.path, self.out, self.cfg, self.maps, self.keys)

    def test_partial_day_does_not_replace_asset(self):
        self.sample(hours=23)
        with self.assertRaisesRegex(ValueError, '23/24'):
            self.run_build()
        self.assertEqual(self.out.read_bytes(), b'previous')

    def test_ties_ordered_pairs_and_missing_support(self):
        import independent
        base = ranked.np.zeros((1, 7), dtype=int)
        base[0, 6] = -32768
        pairs = ranked.np.zeros((2, 1, 7, 7), dtype=int)
        pairs[0, 0, 0, 1] = 2
        pairs[1, 0, 3, 0] = 3
        rows = [(0,0,1,2,3,4,5,1), (0,3,4,5,0,1,2,0), (0,0,1,2,3,4,6,1)]
        result = independent.evaluate(rows, base, pairs)
        self.assertEqual((result['scored'], result['frozen_points']), (2, 1))
        pairs[0, 0, 0, 1] += 1
        self.assertEqual(independent.evaluate(rows, base, pairs)['improved'], 2)


if __name__ == '__main__':
    unittest.main()
