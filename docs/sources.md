# Sources: measured playability and extraction protocols

Measured 2026-12-16 from this machine. Every rate below is a count of items where the
stream URL was fetched and its bytes verified, not a count of pages that looked promising.

Rule used everywhere: an item counts as PLAYING only when a range fetch of bytes 0-4095
answers 200 or 206 AND the payload carries the MP4 `ftyp` box, or, for HLS, the URL
answers 200 with `#EXTM3U` and at least one variant/segment also answers 200.

## Shared request rules (all sources)

- User-Agent: a current desktop Chrome string. Mobile UAs and bare curl get blocked or
  get a different, emptier page.
- Headers: full Accept set, `Accept-Language: ar,en-US;q=0.9,en;q=0.8`, HTTP/2,
  `--compressed`. Follow redirects.
- Cookie jar, warmed by loading the site root once before any detail request. Several of
  these sites set a session cookie on the first hit and answer oddly without it.
- Referer: the listing page for detail requests, the detail page for the download/play
  request, and the player page for media requests. Media CDNs 403 without it.
- Pace: one request per 1.2-1.5s. At that pace none of these sites throttled us.
- Arabic path segments MUST be percent-encoded. A raw UTF-8 slug in the path returns
  HTTP 400 on akwam and cima4u, which looks exactly like a dead page.

## akwam - akwam.ss

Domains: `akwam.ss` is the live site. `akwam.tv` is a parked for-sale page and `ak.sv`
does not resolve. If a build reports "connection refused" from akwam, check the domain
first.

- Listing: `/movies` and `/series`, newest first by numeric id, 30 items per page,
  paginated with `?page=N`. Page 1 can be polled and diffed on the numeric id.
- Detail pages: `/movie/<id>/<slug>`, `/episode/<id>/<slug>/<episode>`, `/series/<id>/<slug>`.
- Detail page carries download links of the shape
  `https://akwam.ss/download/<n>/<contentId>/<slug>`.
- Fetch that download page. If the response contains an `.mp4` URL, that is the stream.
  If it does not, it usually carries another `/download/...` link; follow up to 4 hops.
  Roughly one item in eight needs the second hop.
- Stream: a direct MP4 on `sNNNd1.dl365s.com`, Range supported (206), content-type
  application/octet-stream. Send `Referer: https://akwam.ss/`.
- TLS WARNING: that CDN serves an incomplete chain, leaf only. Issuer is
  "SSL2BUY EMEA RSA Domain Validation Secure Server CA", which chains to
  "Sectigo Public Server Authentication Root R46". The intermediate is public at
  http://crt.sectigo.com/SSL2BUYEMEARSADomainValidationSecureServerCA.crt
  Ship that intermediate in the app's trust configuration and keep normal validation.
  Do not disable certificate checking globally.
- Measured: films 7/8 (seed 20261216, sampled from pages 1-2 of /movies). Episodes 5/5
  (5 series from /series, first episode of each). The one film failure is a content gap:
  its download page only links to another download page.

## abyssplayer (Abyss.to / Hydrax) - full protocol

This is a hosting product, not one site's player. Any page that embeds
`player.abyssplayer.com/<token>` (or another Abyss host) can be read with the same code.

1. Embed page: `https://player.abyssplayer.com/<token>` where token is 8-10 chars,
   e.g. `w3svXiHKn`. Fetch it with the referring site page as Referer.
2. The HTML sets a JS constant: `datas = "<base64>"`. Base64-decode it. You get JSON that
   begins `{"slug":"...","md5_id":<int>,"user_id":<int>,"media":"..."}`.
3. `media` is the ciphertext of a JSON document, AES-256-CTR encrypted.
   Key = the ASCII bytes of md5hex("<user_id>:<slug>:<md5_id>") - 32 ASCII bytes, so
   AES-256. Counter block = the first 16 bytes of that same 32-byte key. No IV, no padding.
4. ESCAPING SUBTLETY, this is where implementations break: inside `media`, control bytes
   are JSON-escaped (`\u0013`, `\n`, `\t`, `\b`, `\f`, `\r`, `\/`, `\"`, `\\`) while bytes
   above 0x7F sit raw. So you cannot json-decode the blob as text. Work on bytes:
   take the raw bytes between `"media":"` and the closing quote, then reverse the escapes
   byte by byte (`\uXXXX` -> that byte value, `\n` -> 0x0A, `\t` -> 0x09, `\b` -> 0x08,
   `\f` -> 0x0C, `\r` -> 0x0D, `\/` -> 0x2F, `\"` -> 0x22, `\\` -> 0x5C), and decrypt
   those bytes. Getting one escape wrong corrupts only a few bytes of the plaintext and
   leaves the rest readable, which makes the bug look like a broken source.
5. Plaintext JSON shape: `{"mp4":{"sources":[{"label":"1080p","res_id":5,"size":<bytes>,
   "codec":"h264","status":true,"path":"3/7/d/<hash>.<size>.<res>","url":"https://<host>",
   "partSize":<int>,"sub":"<token>"}],"domains":[...],"fristDatas":[...]},"services":[...]}`
   Note the misspelling `fristDatas` in the payload.
6. For a rendition that has both `url` and `path` and `partSize: 0`: the file is
   `url + "/" + path`. Range works, answer 206.
7. The FIRST 65536 bytes of that file are themselves AES-256-CTR encrypted, same counter
   rule, key = md5hex(<last path segment>), where the last path segment is the whole
   `<hash>.<size>.<res>` string. Decrypt bytes 0-65535 before handing them to a player;
   everything past 64 KiB is plain. Verified: decrypted bytes begin `00 00 00 20 66 74 79 70`
   ("ftyp" at offset 4).
8. Send `Origin: https://player.abyssplayer.com` and
   `Referer: https://player.abyssplayer.com/<token>/` on the media request.
9. Renditions with `partSize > 0` are served in chunks instead of one file: the first
   `partSize` bytes come from the matching `fristDatas` entry's `url` (a `.fd` URL, same
   head-only encryption keyed by its last path segment), and later parts come from
   `https://<sub-domain>/sora/<size>/<token>` where the token is a double-base64 of an
   AES-256-CTR encryption of the part path. Prefer a `partSize: 0` rendition when one
   exists (usually 360p/720p); only implement the chunked path if the app must offer a
   rendition that is chunked.

## The embed-*.html player family

cdnplus.org, mp4plus.org, anafast.org, vidspeeds.org, vidspeed.org, vfaststream.co,
turboembed.com, vidoba.org, turbovidhls.com. All serve a page of the shape
`https://<host>/embed-<token>.html` built from the same template (jquery, xupload.js,
localstorage-slim), and all are embedded by the same sites.

- anafast.org: the served HTML contains `sources: [{file:"https://...master.m3u8?t=...&s=...&e=..."}]`.
  That is an HLS master with a signed query. Fetch it with the embed page as Referer;
  expect `#EXTM3U`, then fetch the first variant URI from it and expect `#EXTM3U` or
  `#EXTINF`. Both answered 200 in measurement.
- mp4plus.org: the served HTML contains `sources: [{file:"https://.../v.mp4",label:"480p"}, ...]`.
  Direct MP4, Range 206, `ftyp` confirmed.
- vidspeeds.org, vfaststream.co, turboembed.com, vidoba.org: the URL is NOT in the served
  HTML. The page ships a split array of path fragments (e.g.
  `'urlset|jlbhr42wrvrd_|hls2|file|sources|setup|vplayer'.split('|')`) and assembles the
  m3u8 URL in JS. Remaining work: read that script and rebuild the URL. Until then, treat
  these as unplayable.

## dramacafe - dramacafe.co

- Sections: `/moslslat` (series), `/movies`, `/series/<slug>`, `/watch/<slug>` (an episode
  or a film), `/play/<slug>` (the player page).
- The watch page does NOT carry a stream. The play page carries one or more iframes.
  Try every iframe on the play page, in order, and take the first that verifies:
  abyssplayer -> protocol above; embed-*.html family -> rules above.
- Measured: series 5/6 (6 watch pages sampled from /moslslat), films 4/6 (6 sampled from
  /movies). Failures: one episode and one film whose only players are the JS-built family
  (the film also had a `no_path` abyss rendition plus four JS hosts), and one film whose
  play page had no iframe at all.
- The player set varies per item, so the app must try all iframes rather than assume one.

## Not yet solved

- JS-built streams in vidspeeds / vfaststream / turboembed / vidoba / turbovidhls.
- Chunked (`partSize > 0`) abyss renditions.
- The direct-mp4 sweep over arabsed.live, c4u.cam, egbest.net, fasselhd.com,
  movizland.life is not done yet: their listing pages carry no iframe and their detail
  page shapes still need to be walked one by one.

## arabsed.live (ArabSeed) - chain known, streams not solved

- Listing: `/movies/`, `/series/`. Film detail pages are `/<slug>-<year>/`.
- The detail page carries `data-watch-url="https://arabsed.live/<slug>/watch/"`.
- The watch page carries the player list as buttons:
  `<button class="arabsed-watch-server" data-src="https://<host>/e/<token>" data-quality="0">`.
- Hosts seen on one film: doodstream.com (x3), cybervynx.com (x2), mixdrop.ps (x5),
  voe.sx, 1vid.xyz/embed-<token>.html, vidmoly.org/embed-<token>.html, bysesukior.com.
- Measured 0/5 films play, and the cause is the same everywhere: doodstream's embed page
  (4 KB) is behind a Cloudflare Turnstile challenge and has no pass_md5 path in the served
  HTML; 1vid and vidmoly embeds serve the embed-*.html template but build their m3u8 in
  JS. Nothing was refused; the stream is simply not in the HTML for any of them.
- Do not add ArabSeed until the doodstream pass_md5 flow (or the JS-built m3u8) is solved.

## Sites checked whose detail pages carry no player at all

egbest.net, c4u.cam, fasselhd.com, movizland.life: their film and episode detail pages are
100-190 KB of markup with no iframe, no mp4 and no m3u8. Each needs its own player hop
found (a watch page, an ajax endpoint or a JS player) before any playability measurement
is possible. They are unwalked, not dead.
