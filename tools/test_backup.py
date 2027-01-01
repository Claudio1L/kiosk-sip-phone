#!/usr/bin/env python3
"""Run portable backup encryption and file validation tests."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
java = Path(os.environ['JAVA_HOME']) / 'bin'
sources = [root / 'src/de/eibelucas/kiosksip/nativephone' / n for n in
           ('BackupCipher.java', 'BackupSettings.java', 'BackupFiles.java')]
sources += [root / 'tests' / n for n in ('BackupCipherTest.java', 'BackupFilesTest.java')]
with tempfile.TemporaryDirectory(prefix='sip-backup-tests-') as classes:
    subprocess.run([str(java / 'javac'), '--release', '8', '-encoding', 'UTF-8', '-d', classes,
                    *map(str, sources)], check=True)
    for name in ('BackupCipherTest', 'BackupFilesTest'):
        subprocess.run([str(java / 'java'), '-ea', '-cp', classes,
                        'de.eibelucas.kiosksip.nativephone.' + name], check=True)
