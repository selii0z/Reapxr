#!/usr/bin/env python3
"""Extract metadata only from the installed base TaCZ pack; no textures or models."""
import json, re, sys, zipfile, pathlib, hashlib
jar=pathlib.Path(sys.argv[1]); dest=pathlib.Path(sys.argv[2]); dest.mkdir(parents=True,exist_ok=True)
prefix='assets/tacz/custom/tacz_default_gun/data/tacz/'
with zipfile.ZipFile(jar) as z:
    def read(path):
        s=z.read(prefix+path+'.json').decode('utf-8-sig')
        s=re.sub(r'("(?:\\.|[^"\\])*"|//[^\n]*|/\*[\s\S]*?\*/)',lambda m:m[0] if m[0].startswith('"') else '',s)
        return json.loads(re.sub(r',\s*([}\]])',r'\1',s))
    def index(kind):
        pre=prefix+'index/'+kind+'/'
        return {n[len(pre):-5]:read('index/'+kind+'/'+n[len(pre):-5]) for n in z.namelist() if n.startswith(pre) and n.endswith('.json')}
    guns=index('guns'); attachments=index('attachments'); missing=set()
    def expand(tag, stack=()):
        if tag in stack: raise ValueError('Tag cycle '+tag)
        if not tag.startswith('#tacz:'): return {tag.removeprefix('tacz:')} if tag.startswith('tacz:') else set()
        name=tag[6:]
        try: values=read('tacz_tags/attachments/'+name)
        except KeyError: missing.add(name); return set()
        return set().union(*(expand(t,stack+(tag,)) for t in values))
    lines=['# id\tslot']
    for key,v in sorted(attachments.items()):lines.append(f'tacz:{key}\t{v["type"]}')
    (dest/'attachments.tsv').write_text('\n'.join(lines)+'\n')
    starts=['m4a1','hk_mp5a5','m249','m700','m870','glock_17']; other=sorted(set(guns)-set(starts))
    lines=['# id\ttype\tmilitary level (provisional)\tcompatible candidate accessory ids']
    for key,v in sorted(guns.items()):
        path=v['data'].removeprefix('tacz:'); data=read('data/guns/'+path)
        allowed=expand('#tacz:allow_attachments/'+key)
        builtin={a.removeprefix('tacz:') for b in data.get('builtin_attachments',{}).values() for a in (b.get('attachments',[]) if isinstance(b,dict) else [b] if isinstance(b,str) else b)}
        allowed=sorted(a for a in allowed if a in attachments and attachments[a]['type'] in data.get('allow_attachment_types',[]) and a not in builtin and not a.startswith(('riser_','oem_')))
        rank=1 if key in starts else 2+other.index(key)*53//max(1,len(other)-1)
        lines.append(f'tacz:{key}\t{v["type"]}\t{rank}\t'+','.join('tacz:'+a for a in allowed))
    (dest/'guns.tsv').write_text('\n'.join(lines)+'\n')
    print(f'{len(guns)} guns; {len(attachments)} attachments; missing tags: {sorted(missing)}; source SHA256 {hashlib.sha256(jar.read_bytes()).hexdigest()}')
