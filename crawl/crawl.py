import json, os, re, sys, time, hashlib, urllib.parse, urllib.request
from bs4 import BeautifulSoup

UA = 'Mozilla/5.0 (Linux; Android 14; Pixel 8) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/124.0.0.0 Mobile Safari/537.36'
BASE = os.path.expanduser('~/zovyra-new/crawl')
MAXPAGES = int(os.environ.get('MAXPAGES', '120'))
BUDGET = float(os.environ.get('BUDGET', '90'))
T0 = time.time()

def out_of_time():
    return (time.time() - T0) > BUDGET

SOURCES = {
    'akwam': {
        'home': 'https://akwam.ss/',
        'host': 'akwam.ss',
        'item_sel': 'div.entry-box',
        'detail_re': r'/(movie|series|episode|shows?|watch)/',
    },
    'myseed': {
        'home': 'https://myseed.sbs/',
        'host': 'myseed.sbs',
        'item_sel': 'a.movie__block[href]',
        'detail_re': r'/(film|movie|series|episode|حلقة|فيلم|مسلسل)-',
    },
    'dramacafe': {
        'home': 'https://dramacafe.co/',
        'host': 'dramacafe.co',
        'item_sel': 'ul.pm-ul-browse-videos li, div.pm-video-thumb, li.pm-video-thumb, .pm-grid-item',
        'detail_re': r'(watch\.php|video\.php|/watch/)',
    },
}

def get(url, timeout=25):
    req = urllib.request.Request(url, headers={'User-Agent': UA, 'Accept-Language': 'ar,en-US;q=0.9'})
    try:
        with urllib.request.urlopen(req, timeout=timeout) as r:
            return r.getcode(), r.geturl(), r.read().decode('utf-8', 'replace')
    except Exception as e:
        return getattr(e, 'code', 0) or 0, url, ''

def items(soup, sel, base):
    out = []
    for node in soup.select(sel):
        a = node if node.name == 'a' else node.select_one('a[href]')
        if not a:
            continue
        href = urllib.parse.urljoin(base, a.get('href', ''))
        t = a.get('title') or ''
        if not t:
            h = node.select_one('h3.entry-title a') or node.select_one('.entry-title') or node.select_one('h3')
            t = h.get_text(' ', strip=True) if h else ''
        if not t:
            img = node.select_one('img')
            t = (img.get('alt') if img else '') or ''
        if not t:
            continue
        out.append({'title': t.strip(), 'url': href})
    return out

def discover(spec, home_html):
    soup = BeautifulSoup(home_html, 'lxml')
    seen, secs = set(), []
    for a in soup.select('a[href]'):
        href = urllib.parse.urljoin(spec['home'], a['href'])
        pr = urllib.parse.urlparse(href)
        if pr.netloc.replace('www.', '') != spec['host']:
            continue
        if re.search(spec['detail_re'], pr.path):
            continue
        key = pr.path
        if key in ('', '/') or key in seen:
            continue
        seen.add(key)
        secs.append(href.split('?')[0])
    return secs[:16]

def page_url(base_url, n):
    if n == 1:
        return base_url
    sep = '&' if '?' in base_url else '?'
    return f'{base_url}{sep}page={n}'

def crawl_source(name, spec):
    d = os.path.join(BASE, name)
    os.makedirs(os.path.join(d, 'pages'), exist_ok=True)
    sp = os.path.join(d, 'status.json')
    status = json.load(open(sp)) if os.path.exists(sp) else {'source': name, 'sections': {}, 'started': time.time()}
    status.setdefault('sections', {})
    code, final, home = get(spec['home'])
    open(os.path.join(d, 'pages', 'home.html'), 'w', encoding='utf-8').write(home)
    status['home'] = {'code': code, 'final': final, 'bytes': len(home)}
    sections = discover(spec, home) if home else []
    status['sections_found'] = sections
    json.dump(status, open(os.path.join(d, 'status.json'), 'w'), ensure_ascii=False, indent=1)

    for sec in sections:
        if status['sections'].get(sec, {}).get('done'):
            continue
        if out_of_time():
            print('BUDGET reached before', sec, flush=True)
            break
        rec = {'url': sec, 'pages': 0, 'per_page': [], 'items': 0, 'traps': [], 'last': None, 'done': False}
        prev_sig = None
        allitems = []
        for n in range(1, MAXPAGES + 1):
            if out_of_time():
                rec['traps'].append('crawl budget reached at page %d' % n)
                break
            url = page_url(sec, n)
            code, final, html = get(url)
            if code != 200 or not html:
                rec['traps'].append(f'page {n}: HTTP {code}')
                break
            if urllib.parse.urlparse(final).path != urllib.parse.urlparse(url).path:
                rec['traps'].append(f'page {n}: redirected to {final}')
            soup = BeautifulSoup(html, 'lxml')
            got = items(soup, spec['item_sel'], final)
            sig = hashlib.md5('|'.join(i['url'] for i in got).encode()).hexdigest()
            open(os.path.join(d, 'pages', f'{hashlib.md5(url.encode()).hexdigest()}.html'), 'w', encoding='utf-8').write(html)
            if not got:
                rec['traps'].append(f'page {n}: no items parsed')
                break
            if prev_sig and sig == prev_sig:
                rec['traps'].append(f'page {n}: identical to page {n-1}')
                break
            prev_sig = sig
            rec['pages'] = n
            rec['per_page'].append(len(got))
            rec['last'] = final
            allitems += [dict(i, section=sec, page=n) for i in got]
            with open(os.path.join(d, 'items.jsonl'), 'a', encoding='utf-8') as f:
                for i in allitems[-(len(got)):]:
                    f.write(json.dumps(i, ensure_ascii=False) + '\n')
        if rec['pages'] >= MAXPAGES:
            rec['traps'].append('stopped at MAXPAGES cap')
        rec['items'] = len(allitems)
        # A budget stop is not an end: leave the section open so the next
        # slice continues it instead of recording a partial crawl as complete.
        rec['done'] = not any('budget' in t for t in rec['traps'])
        rec['unique_urls'] = len({i['url'] for i in allitems})
        status['sections'][sec] = rec
        json.dump(status, open(os.path.join(d, 'status.json'), 'w'), ensure_ascii=False, indent=1)
        print(name, sec, rec['pages'], 'pages', rec['items'], 'items', rec['traps'][:2], flush=True)

if __name__ == '__main__':
    which = sys.argv[1:] or list(SOURCES)
    for name in which:
        try:
            crawl_source(name, SOURCES[name])
        except Exception as e:
            print('ERR', name, e, flush=True)
