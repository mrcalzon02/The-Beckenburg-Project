"""Verify the published gallery documents and original media."""

import argparse
from concurrent.futures import ThreadPoolExecutor
from datetime import datetime, timezone
from email.utils import parsedate_to_datetime
import hashlib
import json
from pathlib import Path, PurePosixPath
import re
import struct
import time
from urllib.error import HTTPError, URLError
from urllib.parse import quote, unquote, urlsplit
from urllib.request import Request, urlopen

from stage_development_pages import GALLERY, MANIFEST, ROOT, git, original_media_base


BASE = 'https://mrcalzon02.github.io/The-Beckenburg-Project/'
REPORT = ROOT / 'development/verification/live-development-gallery.json'
HASH_MARKERS = (
    '/mill-lighting/', '/defects/', '/hollow-creek/', '/hollow-creek-runtime/',
    '/optical-evidence/', '/terrain-foundations/', '/edge-sky-plans/', '/blockouts/wld-14/',
    '/blockouts/wld-15/', '/blockouts/wld-16/', '/blockouts/wld-17/', '/blockouts/wld-18/',
    '/blockouts/wld-07-mortuary/', 'new-location-blockouts.png', 'new-location-layer-studies.png',
    'level_site_', 'level_camp_tent_', 'level_camp_bedroll_rolled.png', 'level_camp_picnic_table.png',
    'level_camp_fire_ring.png', 'level_camp_pavilion.png', 'level_camp_terrain.png',
    'level_camp_pavilion_services.png',
)


def read_url(url, retries, full=True):
    for attempt in range(4):
        try:
            request = Request(url, headers={'User-Agent': 'Beckenburg-gallery-verifier/1.0'})
            if not full:
                request.add_header('Range', 'bytes=0-31')
            with urlopen(request, timeout=45) as response:
                if response.status != 200 and (full or response.status != 206):
                    raise RuntimeError(f'Unexpected HTTP status {response.status} from {url}')
                return response.read() if full else response.read(32)
        except (HTTPError, URLError, TimeoutError, ConnectionError) as error:
            code = getattr(error, 'code', None)
            if code is not None and code not in (429, 500, 502, 503, 504):
                raise RuntimeError(f'Non-retryable gallery response for {url}: {error}') from error
            if attempt == 3:
                raise RuntimeError(f'Gallery response exhausted four attempts for {url}: {error}') from error
            wait = [1, 3, 7][attempt]
            header = error.headers.get('Retry-After') if isinstance(error, HTTPError) and error.headers else None
            if header:
                try:
                    wait = max(wait, float(header))
                except ValueError:
                    try:
                        wait = max(wait, (parsedate_to_datetime(header) - datetime.now(timezone.utc)).total_seconds())
                    except (TypeError, ValueError):
                        pass
            if wait > 30:
                raise RuntimeError(f'Gallery server requires {wait}s backoff for {url}; defer verification') from error
            retries.append(dict(url=url, attempt=attempt + 1, status=code, delay_seconds=wait))
            if isinstance(error, HTTPError):
                error.close()
            time.sleep(wait)


def digest(data):
    return hashlib.sha256(data).hexdigest()


def verify_document(path, expected, retries):
    # Give a completed deployment a bounded interval to replace stale CDN bodies.
    for wait in (0, 2, 5, 10):
        if wait:
            time.sleep(wait)
        result = read_url(BASE + quote(path), retries)
        if digest(result) == expected:
            return result
    raise ValueError(f'Deployed document differs from staged artifact: {path}')


def readback_documents(receipt, revision, retries):
    if receipt is None:
        live = json.loads(read_url(BASE + MANIFEST, retries))
        local = json.loads((ROOT / MANIFEST).read_bytes())
        if live != local:
            raise ValueError('Deployed gallery manifest is stale')
        if read_url(BASE + GALLERY, retries) != (ROOT / GALLERY).read_bytes():
            raise ValueError('Deployed gallery HTML differs')
        return live, [GALLERY, MANIFEST], BASE

    if receipt.get('version') != 1 or receipt.get('commit') != revision or not re.fullmatch(r'[0-9a-f]{40}', revision):
        raise ValueError('Pages staging receipt does not identify the checked-out commit')
    files = receipt['files']
    if not files.keys() >= {GALLERY, MANIFEST, 'index.html'}:
        raise ValueError('Pages staging receipt omits required public documents')

    def check(item):
        path, expected = item
        parsed = PurePosixPath(path)
        if parsed.is_absolute() or '..' in parsed.parts or not re.fullmatch(r'[0-9a-f]{64}', expected):
            raise ValueError(f'Invalid staged document: {path}')
        return path, verify_document(path, expected, retries)

    with ThreadPoolExecutor(max_workers=4) as pool:
        deployed = dict(pool.map(check, files.items()))
    media_base = original_media_base(revision)
    raw_binding = f'const originalCapture=path=>{json.dumps(media_base)}+path;'.encode()
    if raw_binding not in deployed[GALLERY]:
        raise ValueError('Deployed gallery does not pin its original media to this commit')
    return json.loads(deployed[MANIFEST]), sorted(deployed), media_base


def media_url(base, relative):
    parsed = urlsplit(relative)
    path = PurePosixPath(unquote(parsed.path))
    if parsed.scheme or parsed.netloc or parsed.query or parsed.fragment or path.is_absolute() \
            or not path.parts or path.parts[0] != 'development' or '..' in path.parts:
        raise ValueError(f'Invalid gallery media path: {relative}')
    return base + relative


def check_media(item, base, retries, hash_sample):
    path = item['path']
    full = hash_sample or path.endswith(('_refined.png', '_authored.png', '_tailored.png', '_organic.png'))
    full = full or any(marker in path for marker in HASH_MARKERS)
    png = read_url(media_url(base, item['url']), retries, full)
    if len(png) < 24 or png[:8] != b'\x89PNG\r\n\x1a\n' or struct.unpack('>II', png[16:24]) != (item['width'], item['height']):
        raise ValueError(f'PNG signature or dimensions differ: {path}')
    if full and digest(png) != item['sha256']:
        raise ValueError(f'PNG SHA-256 differs: {path}')
    clips = []
    if animation := item.get('animation'):
        for clip in [animation, *animation.get('fallbacks', [])]:
            if digest(read_url(media_url(base, clip['url']), retries)) != clip['sha256']:
                raise ValueError(f'Animation SHA-256 differs: {clip["url"]}')
            clips.append(clip['url'])
    result = dict(path=path, png_dimensions_match=True, full_sha256_verified=full, animation_urls_verified=clips)
    if full:
        result['http'] = 200
    return result


def select_media(items, sample_size):
    if sample_size is None or sample_size >= len(items):
        return items
    indices = [0] if sample_size == 1 else [i * (len(items) - 1) // (sample_size - 1) for i in range(sample_size)]
    if not any(items[i].get('animation') for i in indices):
        animated = next((i for i, item in enumerate(items) if item.get('animation')), None)
        if animated is not None:
            indices[sample_size // 2] = animated
    return [items[i] for i in sorted(indices)]


def verify(revision, receipt=None, sample_size=None):
    if sample_size is not None and sample_size < 1:
        raise ValueError('Media sample size must be positive')
    retries = []
    archive, documents, base = readback_documents(receipt, revision, retries)
    selected = select_media(archive['images'], sample_size)
    with ThreadPoolExecutor(max_workers=4) as pool:
        checks = list(pool.map(lambda item: check_media(item, base, retries, sample_size is not None), selected))
    return dict(
        status='pass', verified_at=datetime.now(timezone.utc).isoformat(), published_commit=revision,
        gallery=BASE + GALLERY, media_base=base, documents_verified=documents,
        image_count=len(archive['images']), checked_image_count=len(checks),
        media_verification='all' if len(checks) == len(archive['images']) else 'sampled',
        checks=checks, request_retries=retries,
    )


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('--staged-receipt', type=Path, help='Exact staging receipt for a custom Pages deployment')
    parser.add_argument('--media-sample-size', type=int, help='Limit media checks and hash every selected original')
    parser.add_argument('--report', type=Path, default=REPORT, help='Where to write the verification report')
    args = parser.parse_args()
    if args.media_sample_size is not None and args.media_sample_size < 1:
        parser.error('--media-sample-size must be positive')
    receipt = json.loads(args.staged_receipt.read_bytes()) if args.staged_receipt else None
    result = verify(git('rev-parse', 'HEAD').strip(), receipt, args.media_sample_size)
    args.report.write_text(json.dumps(result, indent=2) + '\n', encoding='utf-8')
    print(f"PASS {len(result['documents_verified'])} public documents and {result['checked_image_count']} of "
          f"{result['image_count']} gallery PNGs, media verification {result['media_verification']}")
