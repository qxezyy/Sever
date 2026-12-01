#!/usr/bin/env python3
"""Build the dependency-free Windows shutdown agent (JDK 17+)."""
from pathlib import Path
from tempfile import TemporaryDirectory
from zipfile import ZipFile, ZIP_DEFLATED
import os
import shutil
import subprocess

ROOT = Path(__file__).resolve().parent


def build_launcher():
    java_home = os.environ.get('JAVA_HOME')
    candidate = Path(java_home) / 'bin' / ('javac.exe' if os.name == 'nt' else 'javac') if java_home else None
    javac = str(candidate) if candidate and candidate.is_file() else shutil.which('javac')
    if not javac:
        raise SystemExit('JDK 17+ is required to build the Windows launcher agent.')
    (ROOT / 'run').mkdir(exist_ok=True)
    with TemporaryDirectory(prefix='delivery-launcher-') as directory:
        subprocess.run([javac, '--release', '17', '-encoding', 'UTF-8', '-d', directory,
                        str(ROOT / 'launcher' / 'ShutdownAgent.java')], check=True)
        with ZipFile(ROOT / 'run' / 'launcher-agent.jar', 'w', ZIP_DEFLATED) as archive:
            archive.writestr('META-INF/MANIFEST.MF',
                            'Manifest-Version: 1.0\r\n'
                            'Premain-Class: ru.delivery.launcher.ShutdownAgent\r\n\r\n')
            for file in sorted(Path(directory).rglob('*.class')):
                archive.write(file, file.relative_to(directory).as_posix())
    print('Windows shutdown agent ready: run/launcher-agent.jar')


if __name__ == '__main__':
    build_launcher()
