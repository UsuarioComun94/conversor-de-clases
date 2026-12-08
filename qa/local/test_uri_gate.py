import unittest
from uri_gate import persisted_read_records, selected_fixture

PKG = "com.conversor.clases.parakeet.qa"
NAME = "Conversor_QA_M11.mp4"

def record(package=PKG, flags=1, uri="content://media/doc/1"):
    return (f" UriPermission{{abc {uri}}}\n"
            f" targetUserId=0 sourcePkg=provider targetPkg={package}\n"
            f" mode=0x1 owned=0x1 global=0x0 persistable=0x1 persisted=0x{flags:x} persistedCreate=123\n")

class UriGateTests(unittest.TestCase):
    def test_read_bit_and_exact_package(self):
        for flags in (0, 1, 2, 3):
            self.assertEqual(bool(flags & 1), bool(persisted_read_records(record(flags=flags), PKG)))
        self.assertFalse(persisted_read_records(record(PKG + '.other'), PKG))

    def test_cross_record_and_uid_no_false_positive(self):
        a = record(flags=0)
        b = record('other', 1)
        self.assertFalse(persisted_read_records(a + b, PKG))
        self.assertFalse(persisted_read_records(a.split(' mode=')[0] + ' * UID 77 holds:\n persisted=0x1\n', PKG))

    def test_multiple_records_crlf(self):
        dump = 'ACTIVITY MANAGER URI PERMISSIONS\n * UID 123 holds:\n' + record() + record(uri='content://media/doc/2')
        self.assertEqual(2, len(persisted_read_records(dump.replace('\n', '\r\n'), PKG)))

    def test_empty_and_incomplete(self):
        for dump in ('', 'Can\'t find service: uri_grants', record().split(' persisted=')[0], record().replace('persisted=0x1', 'persisted=0x1oops')):
            self.assertFalse(persisted_read_records(dump, PKG))

    def test_real_activity_selection_not_picker(self):
        def xml(pkg, label, cls='android.widget.TextView'):
            return f'<hierarchy><node package="{pkg}" class="{cls}" text="{label}"/></hierarchy>'
        self.assertTrue(selected_fixture(xml(PKG, '✓  ' + NAME), PKG, NAME))
        self.assertFalse(selected_fixture(xml('com.android.documentsui', NAME), PKG, NAME))
        self.assertFalse(selected_fixture(xml(PKG, NAME + '.bak'), PKG, NAME))
        self.assertFalse(selected_fixture(xml(PKG, NAME, 'android.widget.Button'), PKG, NAME))

if __name__ == '__main__':
    unittest.main()
