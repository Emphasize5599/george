#!/usr/bin/env python3
"""Publish one Android release end to end, so no step is forgotten.

    python3 tools/release.py --notes-file notes.md --play-notes "What's new…"   # full release
    python3 tools/release.py --notes-file notes.md --play-notes "…" --listing   # also replace the Play listing images
    python3 tools/release.py --check                                            # audit the current version's release

Run it after committing and pushing the release commit. It:
  1. refuses a dirty tree, an unpushed commit, or a version whose tag already exists;
  2. builds the GitHub (MapLibre) APK, the Google (playStore) APK and the Play bundle, then stops Gradle;
  3. checks both APKs are signed with the family release key and carry the expected version, and that the Google
     APK has the Maps SDK and key;
  4. creates the GitHub release v<version> with BOTH APKs and checks they are attached;
  5. uploads the bundle to Google Play closed testing with tools/ship-play.py.
It exits non-zero if any of that didn't happen; --check reports what an existing release is missing.
"""
import argparse
import glob
import json
import os
import re
import subprocess
import sys
import zipfile
from pathlib import Path

ROOT = Path(__file__).resolve().parent.parent
REPO = 'Emphasize5599/george'
CERT_SHA256 = 'c41cdd155003cb7ebe258403b27d642597dcab4d6231d885724d0d7451b991f1'
JAVA_HOME = os.path.expanduser('~/.local/opt/jdk/Contents/Home')
SDK = os.path.expanduser('~/.local/opt/android-sdk')
MAPS_KEY = Path(os.path.expanduser('~/.config/amidst-stores/maps-api-key.txt'))
ENV = {**os.environ, 'JAVA_HOME': JAVA_HOME, 'ANDROID_HOME': SDK, 'PATH': f'{JAVA_HOME}/bin:' + os.environ['PATH']}


def sh(*cmd, capture=True, check=True):
    r = subprocess.run(cmd, cwd=ROOT, env=ENV, text=True, capture_output=capture)
    if check and r.returncode:
        sys.exit(f"Failed: {' '.join(cmd)}\n{(r.stdout or '')[-2000:]}{(r.stderr or '')[-2000:]}")
    return (r.stdout or '').strip()


def version():
    gradle = (ROOT / 'app/build.gradle').read_text()
    name = re.search(r'versionName\s+"([^"]+)"', gradle).group(1)
    code = re.search(r'versionCode\s+(\d+)', gradle).group(1)
    return name, code


def assets(tag):
    r = subprocess.run(['gh', 'release', 'view', tag, '-R', REPO, '--json', 'assets,isPrerelease,targetCommitish'],
                       text=True, capture_output=True)
    return json.loads(r.stdout) if r.returncode == 0 else None


LIBRE_APK_FILTER = r'^(?:Amidst-Libre-|FamilyLocator-)\d+\.\d+\.\d+-family\.apk$'


def expected_assets(name):
    # Obtainium defaults to the last APK for a new source without a saved preference.
    return [f'Amidst-Libre-{name}.apk', f'FamilyLocator-{name}-google.apk']


def check_release(name):
    tag = f'v{name}'
    info = assets(tag)
    if info is None:
        return [f'no GitHub release {tag}']
    have = [a['name'] for a in info['assets']]
    problems = [f'GitHub release {tag} is missing {m}' for m in sorted(set(expected_assets(name)) - set(have))]
    if not problems and [item for item in have if item.endswith('.apk')] != expected_assets(name):
        problems.append(f'{tag} must list the Google APK last for the Obtainium default')
    if info['isPrerelease']:
        problems.append(f'{tag} is marked pre-release; family releases are full releases')
    return problems


def apk_checks(apk, name, code, google):
    tools = sorted(glob.glob(f'{SDK}/build-tools/*'))[-1]
    certs = sh(f'{tools}/apksigner', 'verify', '--print-certs', str(apk))
    digest = re.search(r'certificate SHA-256 digest: ([0-9a-f]+)', certs)
    if not digest or digest.group(1) != CERT_SHA256:
        sys.exit(f'{apk.name}: not signed with the family release key ({digest and digest.group(1)})')
    badging = sh(f'{tools}/aapt2', 'dump', 'badging', str(apk))
    if f"versionCode='{code}'" not in badging or f"versionName='{name}'" not in badging:
        sys.exit(f'{apk.name}: wrong version in the manifest')
    if google:
        with zipfile.ZipFile(apk) as z:
            dex = b''.join(z.read(n) for n in z.namelist() if n.endswith('.dex'))
        manifest = sh(f'{tools}/aapt2', 'dump', 'xmltree', '--file', 'AndroidManifest.xml', str(apk))
        key = MAPS_KEY.read_text().strip()
        if b'Lcom/google/android/gms/maps/' not in dex or key not in manifest:
            sys.exit(f'{apk.name}: missing the Google Maps SDK or Maps key; this is not the playStore build')
    print(f'  {apk.name}: family key, {name} ({code})' + (', Maps SDK + key' if google else ''))


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--notes-file', help='GitHub release notes (Markdown): what changed, what was verified, what was not')
    p.add_argument('--play-notes', help='Google Play testing-track release notes')
    p.add_argument('--listing', action='store_true', help='Also replace the Play screenshots and feature graphic')
    p.add_argument('--skip-play', action='store_true', help='Only when the user opted out of the Play upload')
    p.add_argument('--check', action='store_true', help='Only report what the current version\'s release is missing')
    args = p.parse_args()
    name, code = version()

    if args.check:
        problems = check_release(name)
        print('\n'.join(problems) or f'v{name}: both APKs attached.')
        sys.exit(1 if problems else 0)
    if not args.notes_file or (not args.play_notes and not args.skip_play):
        sys.exit('--notes-file and --play-notes are required (or --skip-play if the user opted out of Play).')

    # 1. Preconditions
    if sh('git', 'status', '--porcelain', '--untracked-files=no'):
        sys.exit('Commit your changes first; the release must match a pushed commit.')
    branch = sh('git', 'rev-parse', '--abbrev-ref', 'HEAD')
    sh('git', 'fetch', '-q', 'origin', branch)
    head = sh('git', 'rev-parse', 'HEAD')
    if head != sh('git', 'rev-parse', f'origin/{branch}'):
        sys.exit(f'Push {branch} first; HEAD is not on origin.')
    if assets(f'v{name}') is not None:
        sys.exit(f'v{name} is already released. Bump versionCode and versionName in app/build.gradle.')
    print(f'Amidst {name} ({code}) from {branch} @ {head[:7]}')

    # 2. Build everything, then free the memory R8 used.
    try:
        sh('./gradlew', '-q', ':app:assembleGithubRelease', ':app:assemblePlayStoreRelease',
           ':app:bundlePlayStoreRelease', capture=False)
    finally:
        sh('./gradlew', '-q', '--stop', check=False)
    out = ROOT / 'app/build/outputs/apk'
    github = next((out / 'github/release').glob('*.apk'))
    google = next((out / 'playStore/release').glob('*.apk'))

    # 3. Checks
    apk_checks(github, name, code, google=False)
    apk_checks(google, name, code, google=True)

    # 4. Upload the assets in order before publishing so the release is never partially visible.
    stage = Path(sh('mktemp', '-d'))
    named = [stage / filename for filename in expected_assets(name)]
    named[0].write_bytes(github.read_bytes())
    named[1].write_bytes(google.read_bytes())
    notes = stage / 'release-notes.md'
    notes.write_text(Path(args.notes_file).read_text().rstrip() + f"""

### Obtainium

The Google APK is the default choice for new Obtainium entries. To always install the Libre build,
paste this into **Filter APKs by regular expression**:

```text
{LIBRE_APK_FILTER}
```
""")
    tag = f'v{name}'
    sh('gh', 'release', 'create', tag, '-R', REPO, '--target', head, '--draft',
       '--title', f'Amidst {name} · Google and Libre', '--notes-file', str(notes))
    for apk in named:
        sh('gh', 'release', 'upload', tag, str(apk), '-R', REPO)
    problems = check_release(name)
    if problems:
        sys.exit('\n'.join(problems))
    sh('gh', 'release', 'edit', tag, '-R', REPO, '--draft=false', '--latest')
    problems = check_release(name)
    if problems:
        sys.exit('\n'.join(problems))
    print(f'  GitHub release v{name}: both APKs attached')

    # 5. Google Play closed testing (same bundle that was just checked).
    if not args.skip_play:
        cmd = [sys.executable, str(ROOT / 'tools/ship-play.py'), '--notes', args.play_notes, '--skip-build']
        if args.listing:
            cmd.append('--listing')
        sh(*cmd, capture=False)
    print(f'Released {name}: GitHub (both APKs)' + ('' if args.skip_play else ' + Google Play closed testing') + '.')


if __name__ == '__main__':
    main()
