# Provider audit: crawl state

Written 16 Dec 2026, mid-audit. Read this before touching the crawler.

## What is here

- `crawl.py` - the crawler. Discovers each source's sections from its own
  navigation, paginates with per-page item parsing, saves every page's raw HTML
  under `<source>/pages/`, appends one JSON line per item to
  `<source>/items.jsonl`, and checkpoints progress to `<source>/status.json`.
- `lastpages.json` - the true last page of the sections that have been measured.
- `merged.json` - the merge numbers from the first pass. **The cross-source
  count is 0, which means the merge is not merging.** Do not report it as a
  result.

## Hard limit of the environment

A background process is killed the moment the bash call returns, so the crawl
must run in foreground slices. `BUDGET` (seconds) makes it stop cleanly and keep
its status file; the next call resumes from where it stopped.

    cd ~/zovyra-new/crawl
    BUDGET=100 MAXPAGES=1000 python3 crawl.py akwam

One request at a time, 0.8s pause between pages: the first pass hammered akwam
and its detail pages started refusing connections. Slower is cheaper than being
throttled.

## Totals established (not estimates, real last pages)

| section | last page | per page | total |
|---|---|---|---|
| akwam.ss/movies | 378 | 30 (9 on the last) | ~11,319 |
| akwam.ss/series | 240 | 24 (8 on the last) | ~5,744 |
| akwam.ss/shows | 131 | 24 (2 on the last) | ~3,122 |

Pages past those answer HTTP 200 with zero items: an honest empty page.
myseed `/movies`, dramacafe `/moslslat` and `/movies` were still serving full
pages at page 400 and are **not** exhausted.

## Pagination shapes (they differ; do not assume)

- akwam: `?page=N` on /movies, /series, /shows. `/one` and `/recent` repeat
  page 1 forever - one page pretending to paginate. `/profile`, `/favorite/*`,
  `/logout` redirect to /login.
- myseed: `/page/N/`. A `?page=N` on a category redirects to `/page/N/` and
  continues; `?page=N` on `/movies/` answers 404. `/main/` page 2 answers 403.
- dramacafe: `?page=N`, clean, 24 a page, no repeats.

## What the next run must do, in order

1. Crawl akwam's 20,185 and the other two to their ends, in slices, one request
   a second.
2. The cross-source merge, properly: strip فيلم/مسلسل/الموسم/الحلقة/year/quality,
   strip diacritics, fold hamza and ta-marbuta and alef forms, generate a Latin
   transliteration of the Arabic title and compare it with Latin slugs, require
   kind agreement and year agreement when both sides publish one, and keep them
   apart when either disagrees. A wrong merge is worse than a duplicate.
3. Detail-page sample per source, at the slow rate, reported as n checked /
   n resolved / n with a readable episode list. The first pass's 3-of-4 akwam
   failures were self-inflicted throttling, not a site failure - re-measure.
4. Catalogue depth per source: how far back the listing goes.

## The app side

`~/zovyra-new` is the new project (Gradle 8.9, AGP 8.7.3, Kotlin 2.0.21,
compileSdk 34, Robolectric + Roborazzi). Toolchain: `$HOME/tool/jdk`,
`$HOME/tool/gradle/gradle-8.9`, `$HOME/tool/sdk`.

    cd ~/zovyra-new
    export JAVA_HOME=$HOME/tool/jdk; export ANDROID_HOME=$HOME/tool/sdk
    ~/tool/gradle/gradle-8.9/bin/gradle --no-daemon :app:testDebugUnitTest --tests 'com.zovyra.tv.*'

Pictures land in `app/build/screens/`. `OneScreen.kt` is the whole app so far.
`res/drawable/zovera_mark.xml` is the owner's own logo, generated from
`brand/zovera-logo.svg` in the archive - do not redraw it, do not recolour it.

## Second pass (later the same day)

Confirmed last pages, all by binary search on the site's own answer, none of them
a cap of ours:

| section | last page | per page |
|---|---|---|
| akwam.ss/movies | 378 | 30 |
| akwam.ss/series | 240 | 24 |
| akwam.ss/shows | 131 | 24 |
| myseed.sbs/movies | 556 | 20 |
| dramacafe.co/moslslat | 3195 | 24 |
| dramacafe.co/movies | 436 | 24 |

myseed answers 404 past its end; dramacafe answers HTTP 200 with zero cards.
The crawl holds 29,575 title rows.

Merge state: with Arabic-to-Latin transliteration and kind plus year agreement,
only 6 works are found on more than one source, and all 6 are titles that are
already Latin on both sides (e.g. «Attack of the Meth Gator» on akwam and
«فيلم Attack of the Meth Gator مترجم» on myseed). Arabic-on-one-side against
Latin-on-the-other is not merging yet: that is the open defect, not the count.

Also open: the 3 akwam detail-page failures from the first pass were our own
hammering; re-measure at one request a second before reporting a failure rate.

## Playability (measured 16 Dec, ~13:48-13:51)

Method: one request at a time, 0.9s apart. Chain per source, then a range fetch
(bytes=0-4095) on the stream URL; counted as playing only when the answer is
200/206 and the first bytes carry the MP4 `ftyp` marker.

| source | section | n | played | rate | failures |
|---|---|---|---|---|---|
| myseed | /movies/ | 10 | 9 | 90% | one 503 |
| akwam | /movies | 8 | 5 | 63% | 3 connection refusals (our address throttled) |
| akwam | /series (episodes) | 5 | 0 | unmeasurable | 5/5 detail pages refused - throttled, re-measure slowly |
| dramacafe | /moslslat | 6 | 0 | 0% | no stream URL in the served HTML |

Chains that work:
- myseed: detail page carries a direct mp4. **The media fetch needs a Referer**
  or the CDN answers 403 for a URL that serves real bytes with one. Do not
  report myseed as broken again on the strength of a 403 without a Referer.
- akwam: detail -> /download/ page -> mp4 on dl365s (http only).

dramacafe, investigated: its watch page and its /play/ page both render the
player in JavaScript; the /play/ page embeds a third-party player at
player.abyssplayer.com, whose page also carries no media URL in its HTML. So
dramacafe is a catalogue we can list and cannot play without reverse-engineering
that player. Not a failure of the crawl; a finding.

Ingestion: myseed's /movies/ top three changed within ~30 minutes of the crawl,
so newest-first page 1 is the feed to poll and diff. akwam and dramacafe showed
no change in that window (nothing new arrived); same mechanism assumed, not yet
observed.
