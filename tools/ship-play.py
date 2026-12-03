#!/usr/bin/env python3
"""Upload the Google Maps Play build to closed testing, without the Play Console.

This is the playStore flavor (native Maps SDK). It does not upload the MapLibre GitHub flavor.

    python3 tools/ship-play.py --notes "What's new…"             # build the Play bundle, upload, roll out to testers
    python3 tools/ship-play.py --notes "…" --skip-build          # upload the bundle already in app/build/outputs
    python3 tools/ship-play.py --listing                         # also replace phone screenshots + feature graphic
    python3 tools/ship-play.py --dry-run                         # upload into a draft edit, validate, then discard it

Settings live outside the repository in ~/.config/amidst-stores/config.json ("google": service_account_json,
package_name, closed_track). The service account only has testing-track and store-listing permissions, so this
can't release to production. Listing images come from fastlane/metadata/android/en-US/images.

Needs google-auth and requests: it re-runs itself with ~/.local/opt/store-tools/bin/python when that exists.
"""
import argparse
import json
import os
import re
import subprocess
import sys
import warnings
import zipfile
from pathlib import Path

warnings.filterwarnings('ignore')
try:
    import requests
    from google.auth.transport.requests import Request
    from google.oauth2 import service_account
except ImportError:
    venv = os.path.expanduser('~/.local/opt/store-tools')
    if os.path.exists(venv) and os.path.realpath(sys.prefix) != os.path.realpath(venv):
        os.execv(f'{venv}/bin/python', [f'{venv}/bin/python'] + sys.argv)
    sys.exit('Missing google-auth/requests: python3 -m venv ~/.local/opt/store-tools && '
             '~/.local/opt/store-tools/bin/pip install google-auth requests')

ROOT = Path(__file__).resolve().parent.parent
BUNDLE = ROOT / 'app/build/outputs/bundle/playStoreRelease/app-playStore-release.aab'
MAPS_KEY = Path(os.path.expanduser('~/.config/amidst-stores/maps-api-key.txt'))
IMAGES = ROOT / 'fastlane/metadata/android/en-US/images'
API = 'https://androidpublisher.googleapis.com/androidpublisher/v3/applications'
UPLOAD = 'https://androidpublisher.googleapis.com/upload/androidpublisher/v3/applications'


class Play:
    def __init__(self, cfg):
        creds = service_account.Credentials.from_service_account_file(
            os.path.expanduser(cfg['service_account_json']), scopes=['https://www.googleapis.com/auth/androidpublisher'])
        creds.refresh(Request())
        self.headers = {'Authorization': f'Bearer {creds.token}'}
        self.package = cfg['package_name']

    def call(self, method, path, upload=False, **kwargs):
        url = f"{UPLOAD if upload else API}/{self.package}{path}"
        r = requests.request(method, url, headers={**self.headers, **kwargs.pop('headers', {})}, timeout=600, **kwargs)
        if r.status_code >= 400:
            raise RuntimeError(f'{method} {path} -> {r.status_code}: {r.text[:800]}')
        return r.json() if r.text else {}


def require_google_maps(path):
    """Refuse a bundle that would open MapLibre or a map with no SDK key.

    The manifest and dex entries are compressed inside the bundle, so this reads each zip entry.
    """
    if not MAPS_KEY.is_file():
        sys.exit(f'No Maps SDK key at {MAPS_KEY}.')
    key = MAPS_KEY.read_text().strip().encode()
    if not re.fullmatch(rb'[A-Za-z0-9_-]{30,100}', key):
        sys.exit('The Maps SDK key file has an invalid format.')
    key_utf16 = key.decode().encode('utf-16le')
    found_key = found_sdk = False
    with zipfile.ZipFile(path) as bundle:
        for info in bundle.infolist():
            data = bundle.read(info)
            found_key = found_key or key in data or key_utf16 in data
            found_sdk = found_sdk or b'com/google/android/gms/maps' in data or b'com.google.android.gms.maps' in data
    if not found_key:
        sys.exit(f'{path.name} does not contain the Maps SDK key. Refusing to upload it.')
    if not found_sdk:
        sys.exit(f'{path.name} does not contain the Google Maps SDK. Refusing to upload it.')
    print(f'{path.name} is a Google Maps build: Maps SDK key and play-services-maps are present.')


def version_code():
    text = (ROOT / 'app/build.gradle').read_text()
    return int(re.search(r'versionCode (\d+)', text).group(1)), re.search(r'versionName "([^"]+)"', text).group(1)


def main():
    p = argparse.ArgumentParser(description=__doc__, formatter_class=argparse.RawDescriptionHelpFormatter)
    p.add_argument('--notes', help='Release notes shown to testers (en-US, up to 500 characters)')
    p.add_argument('--skip-build', action='store_true', help='Use the bundle already built')
    p.add_argument('--listing', action='store_true', help='Also replace phone screenshots and the feature graphic')
    p.add_argument('--listing-only', action='store_true', help='Only replace the listing images; no bundle')
    p.add_argument('--dry-run', action='store_true', help='Validate everything, then discard the edit')
    args = p.parse_args()
    cfg = json.load(open(os.path.expanduser('~/.config/amidst-stores/config.json')))['google']
    track = cfg['closed_track']
    if args.notes and len(args.notes) > 500:
        sys.exit(f'Release notes are {len(args.notes)} characters; Play allows 500.')

    code, name = version_code()
    if not args.listing_only and not args.skip_build:
        env = {**os.environ, 'JAVA_HOME': os.path.expanduser('~/.local/opt/jdk/Contents/Home'),
               'ANDROID_HOME': os.path.expanduser('~/.local/opt/android-sdk')}
        print(f'Building the Play bundle {name} ({code})…', flush=True)
        if subprocess.run(['./gradlew', '-q', 'bundlePlayStoreRelease'], cwd=ROOT, env=env).returncode:
            sys.exit('Gradle build failed.')
        subprocess.run(['./gradlew', '--stop'], cwd=ROOT, env=env, capture_output=True)

    play = Play(cfg)
    edit = play.call('POST', '/edits')['id']
    try:
        if not args.listing_only:
            if not BUNDLE.exists():
                sys.exit(f'No bundle at {BUNDLE}; run without --skip-build.')
            require_google_maps(BUNDLE)
            highest = max([int(c) for t in play.call('GET', f'/edits/{edit}/tracks').get('tracks', [])
                           for r in t.get('releases', []) for c in r.get('versionCodes', [])] or [0])
            if code <= highest:
                sys.exit(f'versionCode {code} is not above {highest}, the highest Play already has. Bump it first.')
            print(f'Uploading {BUNDLE.name} ({BUNDLE.stat().st_size // 1_000_000} MB)…', flush=True)
            uploaded = play.call('POST', f'/edits/{edit}/bundles', upload=True, data=BUNDLE.read_bytes(),
                                 params={'uploadType': 'media'}, headers={'Content-Type': 'application/octet-stream'})
            if uploaded['versionCode'] != code:
                sys.exit(f"The bundle is versionCode {uploaded['versionCode']}, but build.gradle says {code}: rebuild.")
            release = {'name': f'{code} ({name})', 'versionCodes': [str(code)], 'status': 'completed'}
            if args.notes:
                release['releaseNotes'] = [{'language': 'en-US', 'text': args.notes}]
            play.call('PUT', f'/edits/{edit}/tracks/{track}', json={'track': track, 'releases': [release]})
            print(f'  {name} ({code}) → {track} track')

        if args.listing or args.listing_only:
            for kind, folder in (('phoneScreenshots', 'phoneScreenshots'), ('featureGraphic', '')):
                files = sorted((IMAGES / folder).glob('*.png')) if folder else [IMAGES / 'featureGraphic.png']
                play.call('DELETE', f'/edits/{edit}/listings/en-US/{kind}')
                for f in files:
                    play.call('POST', f'/edits/{edit}/listings/en-US/{kind}', upload=True, data=f.read_bytes(),
                              params={'uploadType': 'media'}, headers={'Content-Type': 'image/png'})
                print(f'  {kind}: {len(files)} image(s)')

        play.call('POST', f'/edits/{edit}:validate')
        if args.dry_run:
            print('Dry run: Play accepted everything; discarding the edit, nothing was published.')
            play.call('DELETE', f'/edits/{edit}')
            return
        try:
            play.call('POST', f'/edits/{edit}:commit')
        except RuntimeError as e:
            if 'changesNotSentForReview' not in str(e):
                raise
            # Apps with managed publishing (or changes Google must review) need this flag on commit.
            play.call('POST', f'/edits/{edit}:commit', params={'changesNotSentForReview': 'true'})
            print('Committed. Play holds the change until you send it for review (Publishing overview).')
            return
        print('Committed. Testers get it once Google finishes processing (usually minutes; reviews can take longer).')
    except BaseException:
        try:
            play.call('DELETE', f'/edits/{edit}')
        except Exception:
            pass
        raise


if __name__ == '__main__':
    main()
