import unittest
from capture_physical import parse_pss, parse_settings


class CaptureTests(unittest.TestCase):
    def test_pss(self):
        self.assertEqual(parse_pss('App Summary\n TOTAL PSS: 123456 TOTAL RSS: 345678\n'), 123456)

    def test_pss_rejected(self):
        for raw in ('', 'TOTAL PSS: 0', 'TOTAL PSS: 23\nTOTAL PSS: 45'):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                parse_pss(raw)

    def test_settings(self):
        self.assertEqual(parse_settings('1\n0\n0'), dict(airplane=True, wifi=False, mobile_data=False))
        self.assertTrue(parse_settings('1\n1\n0')['wifi'])

    def test_settings_rejected(self):
        for raw in ('1\n0', '1\nnull\n0', '1\n2\n0'):
            with self.subTest(raw=raw), self.assertRaises(ValueError):
                parse_settings(raw)


if __name__ == '__main__':
    unittest.main()
