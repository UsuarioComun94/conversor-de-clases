import subprocess
import tempfile
import unittest
from pathlib import Path
from unittest.mock import patch

from queue_recovery_ui import SOURCE_SHA, active_checkpoint
from test_queue_recovery_gate import JOB, JOURNAL, make, SOURCE, URI, TITLE


class ActiveCheckpointTests(unittest.TestCase):
    def setUp(self):
        self.tmp = tempfile.TemporaryDirectory()
        self.addCleanup(self.tmp.cleanup)
        self.root = Path(self.tmp.name)
        with patch('test_queue_recovery_gate.SOURCE', SOURCE_SHA):
            make(self.root, 'RUNNING', ['Primero.'])
        self.jobs = {JOB: (URI, TITLE, 'BOTH', 'RUNNING', JOURNAL)}

    def read(self, path):
        if path.startswith('transcription-jobs/'):
            return (self.root / 'journal.job').read_bytes()
        return (self.root / Path(path).name).read_bytes()

    def check(self):
        return active_checkpoint(self.jobs, JOB, self.read)

    def test_ready(self):
        self.assertEqual(self.check(), 1)

    def test_queued(self):
        self.jobs[JOB] = (URI, TITLE, 'BOTH', 'QUEUED', None)
        self.assertIsNone(self.check())

    def test_completed_rejected(self):
        self.jobs[JOB] = (URI, TITLE, 'BOTH', 'COMPLETED', JOURNAL)
        with self.assertRaisesRegex(ValueError, 'ended before'):
            self.check()

    def test_partial_publication_waits(self):
        (self.root / 'transcription.txt').write_text('Previous.')
        self.assertIsNone(self.check())

    def test_missing_publication_waits(self):
        def missing(_):
            raise subprocess.CalledProcessError(1, 'adb')
        self.assertIsNone(active_checkpoint(self.jobs, JOB, missing))

    def test_wrong_source(self):
        make(self.root, 'RUNNING', ['Primero.'])
        with self.assertRaisesRegex(ValueError, 'Wrong recovery input'):
            self.check()


if __name__ == '__main__':
    unittest.main()
