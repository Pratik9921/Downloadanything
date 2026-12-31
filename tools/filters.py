"""Build assets/easylist.txt from a checkout of https://github.com/easylist/easylist.
Usage: python3 tools/filters.py <checkout>. Only a safe subset of the filter syntax is kept:
D host (block), T host (block when third party), A host (allow), P path fragment, C css selector."""
import re, sys, subprocess
from pathlib import Path
root=Path(sys.argv[1])
host=r'([a-z0-9-]+(?:\.[a-z0-9-]+)+)\^'
out=set()
for folder in ('easylist','easyprivacy'):
    for file in sorted((root/folder).glob('*.txt')):
        if 'allowlist' not in file.name and 'whitelist' not in file.name and '_specific' in file.name:
            continue
        for line in file.read_text(encoding='utf-8').splitlines():
            line=line.strip()
            if m:=re.fullmatch(r'\|\|'+host,line):out.add('D '+m[1])
            elif m:=re.fullmatch(r'\|\|'+host+r'\$third-party',line):out.add('T '+m[1])
            elif m:=re.fullmatch(r'@@\|\|'+host+r'(?:\$.*)?',line):
                if 'domain=' not in line:out.add('A '+m[1])
            elif folder=='easylist' and re.fullmatch(r'/[A-Za-z0-9_\-./]{6,}[/._-]',line):
                if not (line.count('/')==2 and line.endswith('/') and len(line)<9):out.add('P '+line)
            elif folder=='easylist' and line.startswith('##') and not re.search(r':-abp|:has|:contains|\+js|[{}]',line):
                out.add('C '+line[2:])
# Deduplicate built-in rules. Preserve scoped third-party rules unless already blocked.
base=set(Path("assets/domains.txt").read_text().splitlines())
out={r for r in out if not (r[:2] in ("D ","T ") and r[2:] in base)}
out={r for r in out if not (r.startswith("T ") and "D "+r[2:] in out)}
commit=subprocess.check_output(['git','-C',str(root),'rev-parse','--short','HEAD'],text=True).strip()
head='! Subset of EasyList and EasyPrivacy, commit '+commit+'. GPLv3 / CC BY-SA 3.0, https://easylist.to\n'
Path('assets/easylist.txt').write_text(head+'\n'.join(sorted(out))+'\n',encoding='utf-8')
print({k:sum(x[0]==k for x in out) for k in 'DTAPC'})
