import os
import subprocess
import tempfile
import unittest
from pathlib import Path

SCRIPT = Path(__file__).resolve().parents[1] / 'remote' / 'gradle-retry.sh'


class GradleRetryTests(unittest.TestCase):
    def test_bounded_retry(self):
        with tempfile.TemporaryDirectory() as tmp:
            root = Path(tmp)
            sleep = root / 'sleep'
            sleep.write_text('#!/bin/sh\nexit 0\n')
            sleep.chmod(0o755)
            fake = root / 'fake'
            fake.write_text('''#!/bin/bash
n=$(cat "$COUNTER" 2>/dev/null || echo 0); n=$((n+1)); echo "$n" > "$COUNTER"
case "$MODE" in
 success) exit 0;;
 recover) [[ "$n" == 2 ]] && exit 0;;
 fail) echo 'compiler error'; exit 7;;
 other) echo 'https://example.org/file Received status code 429'; exit 8;;
esac
echo "Could not GET 'https://repo.maven.apache.org/maven2/x.pom'. Received status code 429 from server: Too Many Requests"; exit 9
''')
            fake.chmod(0o755)
            counter = root / 'count'
            for mode, status, attempts in [('success', 0, 1), ('recover', 0, 2), ('fail', 7, 1), ('other', 8, 1), ('always', 9, 2)]:
                with self.subTest(mode=mode):
                    counter.unlink(missing_ok=True)
                    env = dict(os.environ, PATH=str(root) + os.pathsep + os.environ['PATH'], COUNTER=str(counter), MODE=mode)
                    result = subprocess.run(['bash', str(SCRIPT), str(fake)], env=env, capture_output=True, text=True, timeout=10)
                    self.assertEqual(status, result.returncode, result.stdout + result.stderr)
                    self.assertEqual(attempts, int(counter.read_text()))
