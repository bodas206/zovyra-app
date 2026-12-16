# Zovyra UI spec, as the owner stated it

Source: the owner's messages relayed by main, 16 Dec 2026 (text and a 3:24 voice note).
Every line here is his requirement, not a suggestion. Build to it, then prove each
screen on an emulator screenshot before claiming it.

## Font and colour
- Alexandria (Google Font), weight 900 for headings and the wordmark, lighter weights
  for body. Bundled in the APK, not taken from the system.
- One type scale. Brand purple only: no second accent, no cyan, no green.
- Black levels tuned on every screen, not just home.

## Home (the only screen)
- Mark above the search field, ~28-32dp gap, the block optically centred.
- Search field: glyph on the left, and something on the right so the bar is balanced.
  The right side is the account entry point; v1 can be local-only, no logins yet.
- Two unlabelled icons under the field (downloads, history).
- «آخر بحث» on the reading edge, copyright at the very bottom.
- Very simple splash on launch, the download template centred and plain.
- Whole app RTL at the root, digits consistent everywhere.

## Search
- Typing is a transition, not a screen swap: the field lifts into the search state.
- Skeletons shaped like the real cards while loading; never an empty screen, never a spinner.
- Results are works, never rows: one card per film or series, big and wide, artwork
  dominant, title centred under it (two lines max), year on its own line.
- Pull to refresh. No retry button. No diagnostic line in any build that reaches a phone.
- Fuzzy, Arabic-folded matching; never an empty list for an obvious near miss.

## Content page (player)
- Video as a rounded card at the top, inset from both edges, aspect kept, never cropped.
- Title directly under the video, bold, up to two lines.
- ONE horizontal numbered episode strip under the title for series: 1, 2, 3..., swipe
  left/right, tap to play, current episode marked, wrapped into rows of ten when long.
- Actions row that genuinely serves the page: download, share, save, like. Nothing decorative.
- Related content grid below, in the same card language as search.
- The page must not read as empty: title, actions, related content fill it.
- Controls fade when untouched, return on tap.
- Gear sheet, grouped: Quality (with current value), Playback speed (with current value),
  Lock. Nothing that does not apply to this app - no captions, no dead controls.
- Drag down expands the video vertically, drag up expands it horizontally, both
  continuous under the finger, settling at either end.
- Downloads: a real download that saves the file, appears in the downloads list with
  its poster and progress, and plays back from local storage.
- History: what was watched with its position, resumable, kept locally.

## Series and episodes
- A series is one card with all episodes inside; an episode is never its own search result.
- Duplicates are resolved by media identity (URL / duration / size), keeping the lowest
  episode number, so renumbered fakes collapse onto the real episode.
- Bell only for still-releasing series; finished series show nothing.

## Compatibility
- Stock ROM and custom ROMs, Android 5/7 through 17+.
- No Google Play Services anywhere: no Play Integrity, Firebase, GMS-only APIs or Play Core.
- Updates go through PackageInstaller, which works on AOSP.

## Proof
- Every visual claim is a screenshot from the built APK running on an emulator, checked
  with our own eyes before it is sent. A JVM render is internal only.
