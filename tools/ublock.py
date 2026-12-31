"""Build assets/ublock.txt from official uBlock Origin uAssets filter lists (GPLv3).
Usage: python3 tools/ublock.py
Safe subset format:
  D host          block domain
  T host          block domain when third-party
  A host          allowlist / unbreak domain
  P fragment      block path substring
  C selector      global cosmetic CSS selector (display:none!important)
  S host selector site-specific cosmetic CSS selector (display:none!important)
"""
import re, urllib.request
from pathlib import Path

BASE = 'https://raw.githubusercontent.com/uBlockOrigin/uAssets/master/filters/'
LISTS = (
    'filters.txt',
    'quick-fixes.txt',
    'unbreak.txt',
    'privacy.txt',
    'badware.txt',
    'resource-abuse.txt',
)
HOST_RE = r'([a-z0-9-]+(?:\.[a-z0-9-]+)+)'
UNSAFE_CSS = re.compile(r':-abp|:has|:contains|:style|:xpath|:upward|:remove|:matches|\+js|[{}]|/\*|\*/|<<|>>|\\')
SAFE_DOMAINS = {
    'youtube.com', 'youtu.be', 'youtube-nocookie.com', 'googlevideo.com',
    'ytimg.com', 'ggpht.com', 'gstatic.com', 'googleapis.com', 'google.com',
    'instagram.com', 'cdninstagram.com', 'facebook.com', 'fbcdn.net',
    'twitter.com', 'x.com', 'twimg.com', 'tiktok.com', 'tiktokcdn.com',
    'reddit.com', 'redd.it', 'v.redd.it', 'vimeo.com', 'vimeocdn.com',
    'dailymotion.com', 'pinterest.com', 'pinimg.com', 'app.localclip.mp4',
}

def is_protected(h):
    h = h.lower().strip('.')
    return any(h == d or h.endswith('.' + d) for d in SAFE_DOMAINS)

base_domains = set(Path('assets/domains.txt').read_text(encoding='utf-8').splitlines())
easy_lines = set(Path('assets/easylist.txt').read_text(encoding='utf-8').splitlines())
easy_domains = {l[2:] for l in easy_lines if l.startswith(('D ', 'T '))}
easy_allow = {l[2:] for l in easy_lines if l.startswith('A ')}
easy_paths = {l[2:] for l in easy_lines if l.startswith('P ')}
easy_css = {l[2:] for l in easy_lines if l.startswith('C ')}

out = set()
site_css_count = {}

for name in LISTS:
    url = BASE + name
    req = urllib.request.Request(url, headers={'User-Agent': 'LocalClip/5.7'})
    with urllib.request.urlopen(req, timeout=20) as resp:
        text = resp.read().decode('utf-8', errors='ignore')
    for raw in text.splitlines():
        line = raw.strip()
        if not line or line.startswith(('!', '[')):
            continue
        if m := re.fullmatch(r'\|\|' + HOST_RE + r'\^', line):
            h = m[1].lower()
            if not is_protected(h) and h not in base_domains and h not in easy_domains:
                out.add('D ' + h)
        elif m := re.fullmatch(r'\|\|' + HOST_RE + r'\^\$(?:third-party|3p)(?:,important)?', line):
            h = m[1].lower()
            if not is_protected(h) and h not in base_domains and h not in easy_domains:
                out.add('T ' + h)
        elif m := re.fullmatch(r'@@\|\|' + HOST_RE + r'\^(?:\$(?:all|document|third-party|3p|important|xmlhttprequest|script|xhr))?', line):
            h = m[1].lower()
            if h not in easy_allow:
                out.add('A ' + h)
        elif name in ('filters.txt', 'quick-fixes.txt', 'privacy.txt') and re.fullmatch(r'/[A-Za-z0-9_\-./]{8,}[/._-]', line):
            if line not in easy_paths and not line.startswith(('/api/', '/video', '/watch', '/embed', '/player', '/media', '/stream')):
                out.add('P ' + line)
        elif '##' in line and not line.startswith(('#', '@')) and '#@#' not in line and '#?#' not in line and '#$#' not in line:
            hosts_part, sel = line.split('##', 1)
            sel = sel.strip()
            if not sel or len(sel) > 160 or UNSAFE_CSS.search(sel):
                continue
            if not hosts_part:
                if sel not in easy_css:
                    out.add('C ' + sel)
            elif name in ('filters.txt', 'quick-fixes.txt') and ',' not in hosts_part:
                h = hosts_part.strip().lower()
                if re.fullmatch(HOST_RE, h) and site_css_count.get(h, 0) < 40:
                    # Skip broad wildcards or rules that could hide YouTube's video player itself
                    if h in ('youtube.com', 'm.youtube.com', 'www.youtube.com', 'youtube-nocookie.com') and ('video' in sel.lower() or 'player' in sel.lower()):
                        continue
                    out.add(f'S {h} {sel}')
                    site_css_count[h] = site_css_count.get(h, 0) + 1

# Prefer D over T when both exist, and drop D/T if explicitly allowed in unbreak list
allowed = {r[2:] for r in out if r.startswith('A ')} | easy_allow
out = {r for r in out if not (r[:2] in ('D ', 'T ') and r[2:] in allowed)}
blocked = {r[2:] for r in out if r.startswith('D ')}
out = {r for r in out if not (r.startswith('T ') and r[2:] in blocked)}

header = '! Subset of uBlock Origin uAssets (' + ', '.join(LISTS) + '). GPLv3, https://github.com/uBlockOrigin/uAssets\n'
Path('assets/ublock.txt').write_text(header + '\n'.join(sorted(out)) + '\n', encoding='utf-8')
counts = {k: sum(1 for r in out if r.startswith(k + ' ')) for k in 'DTAPCS'}
print('Generated assets/ublock.txt:', counts, 'total:', len(out))
