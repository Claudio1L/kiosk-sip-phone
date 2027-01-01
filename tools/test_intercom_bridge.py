#!/usr/bin/env python3
"""Compile and test the intercom bridge using loopback-only fake endpoints."""
import os
from pathlib import Path
import subprocess
import tempfile

root = Path(__file__).resolve().parents[1]
platform = Path(os.environ['ANDROID_HOME']) / 'platforms/android-35/android.jar'
java = Path(os.environ['JAVA_HOME']) / 'bin'
sources = [*sorted((root / 'sdk/src').rglob('*.java')),
           *sorted((root / 'src').rglob('*.java')),
           *sorted((root / 'tests/intercom').rglob('*.java'))]
with tempfile.TemporaryDirectory(prefix='sip-intercom-test-') as classes:
    subprocess.run([str(java / 'javac'), '--release', '8', '-encoding', 'UTF-8', '-cp', str(platform), '-d', classes, *map(str, sources)], check=True)
    subprocess.run([str(java / 'java'), '-ea', '-cp', os.pathsep.join([classes, str(platform)]), 'kioskvoip.intercom.BridgeSmoke'], check=True)
