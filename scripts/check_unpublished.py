"""Fail-closed guard for the unpublished static site, not a release approval tool."""
import argparse
import json
import re
from html.parser import HTMLParser
from pathlib import Path
from urllib.parse import unquote, urlsplit

PAGES = ('index.html', 'guia.html', 'privacidad.html')
ASSETS = {'docs.css', 'logo.png', 'release.json', *PAGES}
APPROVALS = ('qa_approved', 'licenses_approved', 'publication_authorized')
RELEASE_FIELDS = ('download_url', 'version', 'apk_sha256', 'certificate_sha256')
REPO = 'https://github.com/UsuarioComun94/conversor-de-clases'


def require(ok, message):
    if not ok:
        raise ValueError(message)


class Page(HTMLParser):
    def __init__(self):
        super().__init__(convert_charrefs=True)
        self.links = set()

    def handle_starttag(self, tag, attrs):
        require(tag not in {'script', 'iframe', 'object', 'embed', 'form', 'base', 'video', 'audio', 'source', 'svg'}, 'Active content forbidden')
        for key, value in attrs:
            require(not key.startswith('on') and key not in {'srcset', 'action', 'formaction', 'ping', 'download', 'style', 'background'}, 'Active attribute forbidden')
            if tag == 'meta' and key == 'http-equiv':
                raise ValueError('Meta redirect forbidden')
            if key in {'src', 'href'}:
                require(value is not None, 'Empty URL')
                if tag == 'a' and key == 'href' and value == REPO:
                    continue
                parsed = urlsplit(value)
                name = unquote(parsed.path)
                require(not any((parsed.scheme, parsed.netloc, parsed.query)) and name in ASSETS, 'Unexpected URL: ' + value)
                self.links.add(name)


def unique_pairs(pairs):
    out = {}
    for key, value in pairs:
        require(key not in out, 'Duplicate JSON key: ' + key)
        out[key] = value
    return out


def check(root):
    require(root.is_dir(), 'Site directory missing')
    require({p.name for p in root.iterdir()} == ASSETS, 'Unexpected or missing site files')
    for name in ASSETS:
        p = root / name
        require(p.is_file() and not p.is_symlink() and p.stat().st_size > 0, 'Invalid site file: ' + name)
    data = json.loads((root / 'release.json').read_text(), object_pairs_hook=unique_pairs)
    require(data.get('status') == 'NOT_PUBLISHED', 'Release not blocked')
    require(all(k in data and data[k] is False for k in APPROVALS), 'Approval flag changed')
    require(all(k in data and data[k] is None for k in RELEASE_FIELDS), 'Release field enabled')
    links = {}
    for name in PAGES:
        html = (root / name).read_text(encoding='utf-8')
        parser = Page()
        parser.feed(html)
        parser.close()
        require(not re.search(r'@import|url\s*\(', html, re.I), 'CSS resource forbidden')
        links[name] = sorted(parser.links)
    css = (root / 'docs.css').read_text(encoding='utf-8')
    require(not re.search(r'@import|url\s*\(|\\', css, re.I), 'CSS resource forbidden')
    require({'guia.html', 'privacidad.html', 'release.json', 'logo.png'} <= set(links['index.html']), 'Home links missing')
    return {'status': 'UNPUBLISHED_STATIC_GUARD_PASS', 'pages': links, 'download_enabled': False,
            'runtime_verified': False, 'publication_authorized': False}


if __name__ == '__main__':
    p = argparse.ArgumentParser(description=__doc__)
    p.add_argument('root', type=Path)
    print(json.dumps(check(p.parse_args().root), indent=2))
