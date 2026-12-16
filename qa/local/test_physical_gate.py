import unittest
from physical_gate import evaluate


def fixture():
    return dict(profile='edge40', device=dict(qemu=False, native_bridge='0', primary_abi='arm64-v8a', api=35, model='motorola edge 40', declared_ram_gib=8, mem_total_kib=7700000),
                **{k:'a'*64 for k in ('apk_sha256','fixture_sha256','txt_sha256','m4a_sha256')},
                completion_observed=True, output_verified=True, anr_count=0, oom_count=0, source_seconds=15, elapsed_seconds=10,
                samples=[dict(t_seconds=t, pss_kib=2000000, airplane=True, wifi=False, mobile_data=False) for t in (0,5,10)])


class PhysicalGateTests(unittest.TestCase):
    def test_pass(self):
        self.assertTrue(evaluate(fixture())['status'].endswith('_PASS'))

    def test_rtf(self):
        data = fixture(); data['source_seconds'] = 9
        self.assertTrue(evaluate(data)['status'].endswith('_FAIL'))

    def test_memory(self):
        data = fixture(); data['samples'][1]['pss_kib'] = 2700000
        self.assertTrue(evaluate(data)['status'].endswith('_FAIL'))

    def test_4gb(self):
        data = fixture(); data['profile'] = 'arm64_4gb'
        data['device'].update(model='Test 4GB', declared_ram_gib=4, mem_total_kib=3700000)
        self.assertTrue(evaluate(data)['status'].endswith('_FAIL'))
        for sample in data['samples']:
            sample['pss_kib'] = 1700000
        self.assertTrue(evaluate(data)['status'].endswith('_PASS'))

    def test_rejections(self):
        for field, value in [('qemu', True), ('native_bridge', 'libndk_translation.so'), ('model', 'motorola edge 40 neo')]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                data = fixture(); data['device'][field] = value; evaluate(data)
        for field, value in [('elapsed_seconds', 16), ('oom_count', 1), ('apk_sha256', 'wrong')]:
            with self.subTest(field=field), self.assertRaises(ValueError):
                data = fixture(); data[field] = value; evaluate(data)
        data = fixture(); data['samples'][0]['wifi'] = True
        with self.assertRaises(ValueError):
            evaluate(data)
        data = fixture(); del data['samples'][1]
        with self.assertRaises(ValueError):
            evaluate(data)


if __name__ == '__main__':
    unittest.main()
