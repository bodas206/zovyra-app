import json, os, re, sys, time, random, urllib.request, urllib.parse
from bs4 import BeautifulSoup
UA='Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36'
BUDGET=float(os.environ.get('BUDGET','90')); T0=time.time()
def get(u, ref=None, rng=False, timeout=25):
    h={'User-Agent':UA,'Accept-Language':'ar'}
    if ref: h['Referer']=ref
    if rng: h['Range']='bytes=0-4095'
    r=urllib.request.Request(u,headers=h)
    try:
        with urllib.request.urlopen(r,timeout=timeout) as x:
            b=x.read(6000) if rng else x.read()
            return x.getcode(), b, x.geturl()
    except Exception as e:
        return getattr(e,'code',0) or 0, b'', u
def text(r): return r.decode('utf-8','replace') if isinstance(r,bytes) else r
MP4=re.compile(r'https?://[^"\'<>\s]+?\.mp4[^"\'<>\s]*')
def stream_for(src, url):
    """Returns (stream_url, cause) - the full chain from a detail page."""
    c,b,final=get(url); time.sleep(0.9)
    if c!=200: return None, f'detail HTTP {c}'
    h=text(b); s=BeautifulSoup(h,'lxml')
    if src=='myseed':
        m=MP4.search(h)
        if m: return m.group(0), None
        dl=[urllib.parse.urljoin(url, a['href']) for a in s.select('a[href*="/download"]')]
        for d in dl[:2]:
            c2,b2,_=get(d, url); time.sleep(0.9)
            if c2==200:
                m=MP4.search(text(b2))
                if m: return m.group(0), None
        return None, 'no mp4 on myseed page'
    if src=='akwam':
        dl=[urllib.parse.urljoin(url, a['href']) for a in s.select('a[href*="/download/"]')]
        if not dl: return None, 'no download link on detail'
        c2,b2,_=get(dl[0], url); time.sleep(0.9)
        if c2!=200: return None, f'download page HTTP {c2}'
        m=MP4.search(text(b2))
        if m: return m.group(0), None
        s2=BeautifulSoup(text(b2),'lxml')
        for a in s2.select('a[href]')[:40]:
            hr=a['href']
            if 'dl365s' in hr or hr.endswith('.mp4'): return hr, None
        return None, 'no mp4 on download page'
    # a series page: take one real episode and continue from it
    eps=[urllib.parse.urljoin(url, a['href']) for a in s.select('a[href*="/episode/"]')]
    if eps:
        return stream_for(src, eps[0])
    # dramacafe and anything else: follow a download/watch link once
    cand=[urllib.parse.urljoin(url, (a.get('href') or a.get('src'))) for a in s.select('a[href*="download"], a[href*="watch"], iframe[src]')]
    m=MP4.search(h)
    if m: return m.group(0), None
    for d in cand[:2]:
        c2,b2,_=get(d, url); time.sleep(0.9)
        if c2==200:
            m=MP4.search(text(b2))
            if m: return m.group(0), None
    return None, 'no mp4 found'
def playable(u, ref=None):
    # A Referer is not optional: without it these CDNs answer 403 for a URL
    # that serves real video bytes with it. Measured, not assumed.
    c,b,final=get(u, ref=ref, rng=True); time.sleep(0.9)
    if c not in (200,206): return False, f'range HTTP {c}'
    if b[:64].find(b'ftyp')>=0 or b[:64].find(b'ftypisom')>=0: return True, None
    return False, 'no ftyp in first bytes'
src=sys.argv[1]; filt=sys.argv[2] if len(sys.argv)>2 else ''
n=int(sys.argv[3]) if len(sys.argv)>3 else 8
seed=int(sys.argv[4]) if len(sys.argv)>4 else 5
items=[json.loads(l) for l in open(f'{src}/items.jsonl',encoding='utf-8')]
seen=set(); pool=[]
for i in items:
    if i['url'] in seen: continue
    seen.add(i['url'])
    if filt and filt not in i.get('section',''): continue
    pool.append(i)
random.seed(seed); sample=random.sample(pool, min(n,len(pool)))
print(f'{src} filter={filt!r} pool={len(pool)} sample={len(sample)}')
out=[]
for i in sample:
    if time.time()-T0>BUDGET: print('  budget stop'); break
    t0=time.time()
    su,cause=stream_for(src, i['url'])
    ok=False; why=cause
    if su:
        ok, why2 = playable(su, ref=urllib.parse.urlsplit(i['url']).scheme + '://' + urllib.parse.urlsplit(i['url']).netloc + '/')
        if not ok: why=why2
    rec={'source':src,'title':i['title'],'url':i['url'],'stream':su,'playable':ok,
         'cause':why,'seconds':round(time.time()-t0,1)}
    out.append(rec)
    print('  ', 'PLAY' if ok else 'FAIL', i['title'][:36], '|', (su or '')[-46:] if su else '', '|', why or '')
with open('playability.jsonl','a',encoding='utf-8') as f:
    for r in out: f.write(json.dumps(r,ensure_ascii=False)+'\n')
print('elapsed', round(time.time()-T0,1),'s for', len(out),'items')
