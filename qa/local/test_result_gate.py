import unittest
from result_gate import scan_result_cards, result_swipe

PKG = 'com.conversor.clases.parakeet.qa'


def xml(*labels, package=PKG):
    cards = ''.join(f'<node package="{package}" class="android.widget.TextView" text="{label}"/>' for label in labels)
    return f'<hierarchy><node package="{package}" scrollable="true" bounds="[0,0][320,640]">{cards}</node></hierarchy>'


class ResultGateTests(unittest.TestCase):
    def test_separate_visible_cards(self):
        first = xml('✓ Archivo TXT listo (0 KB)', 'M4A · Audio')
        second = xml('✓ Archivo M4A listo (45 KB)')
        self.assertEqual({'TXT'}, scan_result_cards(first, PKG))
        self.assertEqual({'TXT', 'M4A'}, scan_result_cards(first, PKG) | scan_result_cards(second, PKG))
        self.assertEqual(('160', '512', '160', '160', '400'), result_swipe(first, PKG, {'TXT'}))
        self.assertEqual(('160', '160', '160', '512', '400'), result_swipe(second, PKG, {'M4A'}))

    def test_simultaneous_cards(self):
        both = xml('✓ Archivo TXT listo (0 KB)', '✓ Archivo M4A listo (1 KB)')
        self.assertEqual({'TXT', 'M4A'}, scan_result_cards(both, PKG))
        self.assertIsNone(result_swipe(both, PKG, {'TXT', 'M4A'}))

    def test_not_ready_or_foreign_package(self):
        self.assertFalse(scan_result_cards(xml('Audio M4A no disponible', 'Archivo TXT listo'), PKG))
        self.assertFalse(scan_result_cards(xml('✓ Archivo TXT listo (1 KB)', package='other'), PKG))
        self.assertIsNone(result_swipe(xml('M4A · Audio'), PKG, set()))
        self.assertIsNone(result_swipe(xml('✓ Archivo TXT listo (1 KB)', package='other'), PKG, {'TXT'}))


if __name__ == '__main__':
    unittest.main()
