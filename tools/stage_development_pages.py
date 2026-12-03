"""Stage public review pages without copying the complete source archive."""

import argparse
import hashlib
from html import escape, unescape
from html.parser import HTMLParser
import json
from pathlib import Path, PurePosixPath
import posixpath
import re
import shutil
import subprocess
from urllib.parse import quote, unquote, urlsplit, urlunsplit


ROOT = Path(__file__).resolve().parents[1]
REPOSITORY = 'mrcalzon02/The-Beckenburg-Project'
FOUNDRY = 'https://mrcalzon02.github.io/HB-TTRPG-tools/'
GALLERY = 'beckenburg-development-gallery.html'
MANIFEST = 'development/gallery/index.json'
SIZE_LIMIT = 900_000_000  # Leave headroom for archive headers and future captures.
ATTRIBUTE = re.compile(r'''\s(?:href|src|poster)\s*=\s*(["'])(.*?)\1''', re.I | re.S)
CSS_URL = re.compile(r'''url\(\s*(["']?)(.*?)\1\s*\)''', re.I)


def git(*args):
    return subprocess.check_output(('git', *args), cwd=ROOT).decode('utf-8')


def original_media_base(revision):
    return f'https://raw.githubusercontent.com/{REPOSITORY}/{revision}/'


class HtmlLinks(HTMLParser):
    def __init__(self, content):
        super().__init__(convert_charrefs=False)
        self.links = []
        self.line_starts = [0, *(match.end() for match in re.finditer('\n', content))]
        self.feed(content)

    def handle_starttag(self, tag, attrs):
        line, column = self.getpos()
        offset = self.line_starts[line - 1] + column
        for match in ATTRIBUTE.finditer(self.get_starttag_text()):
            start, end = match.span(2)
            self.links.append((offset + start, offset + end))


def tracked_files(revision):
    files = {}
    for entry in git('ls-tree', '-r', '-z', revision).split('\0'):
        if not entry:
            continue
        metadata, path = entry.split('\t', 1)
        mode, _, blob = metadata.split()
        if mode in ('100644', '100755'):
            files[path] = blob
    return files


def read_source(path):
    source = ROOT / path
    if source.is_symlink() or not source.resolve().is_relative_to(ROOT) or not source.is_file():
        raise ValueError(f'Missing or non-regular public source file: {path}')
    return source


def stage_links(path, content, tracked, raw):
    html = path.endswith('.html')
    if html:
        links = HtmlLinks(content).links
    else:
        links = [match.span(2) for match in CSS_URL.finditer(content)]
    dependencies = set()
    replacements = []
    for start, end in links:
        url = urlsplit(unescape(content[start:end]))
        if url.scheme or url.netloc or not url.path:
            continue
        target = posixpath.normpath(posixpath.join(posixpath.dirname(path), unquote(url.path)))
        if '/' not in path and target in ('software.html', 'site-map.html'):
            replacement = FOUNDRY + target
        elif target not in tracked:
            raise ValueError(f'Missing tracked public link in {path}: {url.path}')
        elif target.startswith('development/') and target.endswith('.blend'):
            replacement = raw + quote(target)
        else:
            dependencies.add(target)
            continue
        rewritten = urlunsplit((*urlsplit(replacement)[:3], url.query, url.fragment))
        replacements.append((start, end, escape(rewritten, quote=True) if html else rewritten))
    for start, end, url in reversed(replacements):
        content = content[:start] + url + content[end:]
    return content, dependencies


def stage_gallery(content, tracked, raw):
    manifest = json.loads(read_source(MANIFEST).read_bytes())
    embedded = re.search(r'<script type="application/json" id="data">(.*?)</script>', content, re.S)
    if embedded is None or json.loads(embedded[1]) != manifest:
        raise ValueError('Committed gallery page and manifest do not match')
    media = set()
    for image in manifest['images']:
        records = [image]
        if animation := image.get('animation'):
            records.extend([animation, *animation.get('fallbacks', [])])
        for record in records:
            path = unquote(record['url'])
            if not path.startswith('development/') or tracked.get(path) != record['git_blob_sha']:
                raise ValueError(f'Gallery media disagrees with checked-out Git revision: {path}')
            media.add(path)
    changes = {
        'const size=12;': 'const size=12;const originalCapture=path=>' + json.dumps(raw) + '+path;',
        'a.href=i.url;img.src=i.url;': 'a.href=originalCapture(i.url);img.src=a.href;',
        'clip.href=i.animation.url;': 'clip.href=originalCapture(i.animation.url);',
    }
    for old, replacement in changes.items():
        if content.count(old) != 1:
            raise ValueError(f'Gallery template changed; expected one occurrence of {old!r}')
        content = content.replace(old, replacement)
    return content, len(media)


def stage(destination, readback=None):
    if destination.exists():
        raise ValueError(f'Choose a new staging directory: {destination}')
    revision = git('rev-parse', 'HEAD').strip()
    tracked = tracked_files(revision)
    raw = original_media_base(revision)
    paths = {path for path in tracked if path.endswith('.html') and path != 'development/gallery/template.html'}
    pending = sorted(paths | {'.nojekyll', MANIFEST}, reverse=True)
    processed = {}
    gallery_media = 0
    while pending:
        path = pending.pop()
        if path in processed:
            continue
        suffix = PurePosixPath(path).suffix
        source = read_source(path)
        if suffix in ('.html', '.css'):
            content, dependencies = stage_links(path, source.read_bytes().decode('utf-8'), tracked, raw)
            pending.extend(sorted(dependencies - processed.keys(), reverse=True))
            if path == GALLERY:
                content, gallery_media = stage_gallery(content, tracked, raw)
            processed[path] = content.encode('utf-8')
        else:
            processed[path] = source
    size = sum(len(item) if isinstance(item, bytes) else item.stat().st_size for item in processed.values())
    if size > SIZE_LIMIT:
        raise ValueError(f'Public Pages staging needs {size:,} bytes; limit is {SIZE_LIMIT:,}')
    for path, content in sorted(processed.items()):
        output = destination / path
        output.parent.mkdir(parents=True, exist_ok=True)
        if isinstance(content, bytes):
            output.write_bytes(content)
        else:
            shutil.copyfile(content, output)
    if readback is not None:
        files = {
            path: hashlib.sha256((destination / path).read_bytes()).hexdigest()
            for path in sorted(processed)
            if path.endswith(('.html', '.css')) or path == MANIFEST
        }
        receipt = dict(version=1, commit=revision, files=files)
        readback.write_text(json.dumps(receipt, indent=2) + '\n', encoding='utf-8')
    print(f'PASS Pages staging: {len(processed):,} files, {size:,} bytes, {gallery_media:,} immutable gallery media links at {revision}')


if __name__ == '__main__':
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument('destination', type=Path, help='New directory for the staged site')
    parser.add_argument('--readback', type=Path, help='Write an exact staging receipt for deployed verification')
    args = parser.parse_args()
    stage(args.destination.resolve(), args.readback)
