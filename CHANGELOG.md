# LyricLife — changelog

Versions before 9.0 were built and installed directly on the phone and never committed, so their
entries below are a written record rather than git commits. The git history starts at 9.0.

## 12.10.1 — the release key, the flaky test, and this README

- **The release build works again.** The signing key was made when the app was still called
  LyricMotion, so the alias inside it is `lyricmotion`, and `tools/build_apk.sh` was asking for
  `lyriclife`. It now asks the keystore which private key it holds. That is why no release has gone
  out since 12.7.
- **A test that passed here and failed on CI.** It damaged a random file in the lyric store, and on
  GitHub's runner the user's own file came first in the listing. It now damages a fetched entry, as
  it always meant to.
- README rewritten in my own voice.
- Nothing in the app changed. No new feature, the same code.

## 12.10 — Editorial comes alive, and five more editions

- **The page turns instead of cutting.** When the line changes the page that is leaving drifts up and
  fades while the one that arrived rises into place, and the words of the new line type themselves in
  one after another. A short line turns faster than a long one.
- **The rule no longer snaps back to empty.** It fills across the line and then fades out with the
  page as the next line takes over.
- **Three lines above and three below** the active one, each smaller and quieter than the last, and
  each drifting a little as the line goes on.
- **Five more editions on the same engine**: *Index* (dark, sans, a line number in the margin),
  *Paperback* (a cream page, centred serif), *Oversized* (black, capitals, very large), *Monograph*
  (warm dark, centred serif, a gold rule) and *Proof* (off-white, sans, red rule and number).
  *Margin Notes* is still the first one.
- Checks: `tools/test/EditorialTest.java` grows to 4978 cases across the six editions, four screens
  and seven line lengths.

## 12.9 — Editorial, and the Margin Notes look

- **A fifteenth layout, Editorial**: the lyric as a printed page. The line being sung is set large
  in Instrument Serif across the whole measure, the line before and the line after sit small in
  Inter above and below it, and the words of the active line come up from quiet ink to full as they
  are sung. It is a reading layout, not a moving one: nothing tilts and nothing flies.
- **A hairline above the active line fills from left to right for as long as the line lasts.** It is
  the line's own progress, taken from its times, not a bar that pulses on the beat.
- The translation sits under the active block in small type when the source carries one.
- A footer carries *Title — Artist* on the left and the clock on the right, and hides while the
  controls are on screen.
- **Margin Notes** is the first look built on it: a warm black page, off-white ink and a bronze rule.
- Checks: `tools/test/EditorialTest.java`, 471 cases across four screen sizes and four line lengths
  (row count, the measure, the vertical order, the rule, the word lighting and the clock).

## 12.8 — the app is called LyricLife now

- The name changed from LyricMotion to **LyricLife**. The repository, the app name on the launcher,
  the package (`com.dhruv.lyriclife`), the share provider, the update check's URL and the look file
  key (`lyriclife_look`) all moved with it.
- Because the package id changed, this installs as a new app: uninstall the old one first. Looks,
  timings and imported fonts saved inside the old app do not come across. Export a look as a file
  from *Looks › menu › Share as text* before you uninstall if you want to keep it.
- A look file saved by the old version will not open any more: its first key is still
  `lyricmotion_look`. Nothing else about the format changed.
- Checks: unchanged. `MetadataTest` now looks for `changelogs/23.txt`.

## 12.7 — accents, capitals, and the update row

- **Greek is written with accents and the app now reads them**: Αθήνα → athina, καλημέρα → kalimera,
  and the accented capitals Ά Έ Ή Ί Ό Ύ Ώ. Before this they stayed as Greek letters inside a Latin
  line, which looked like a bug because it was one.
- **Capitals outside а–я are read too**: Ёлка → yolka, Їжак → yizhak, Європа → yevropa. The old
  upper-case rule only covered the Russian letters between а and я.
- **Arabic vowel marks and the stretching line are dropped** instead of being copied through:
  سَلَام → slam, and so is ســـلام.
- **The Updates row opens the release.** It said "tap to open" and then ran the check again. Now it
  opens the page it saved, and only checks when there is nothing to open.
- Checks: `tools/test/RomanTest.java` goes from 45 to 53 cases, one per line above.

## 12.6 — bring your own font

- **Import a font** in *Tune › Type*: the last chip, *Import a font…*, opens the phone's file picker;
  pick a `.ttf` or `.otf`, it is copied into the app, checked that it opens, and added to the font
  list for the stage, the share poster and the notification card. A look that uses it saves and
  shares the font id like any other face.
- A file that is not a font, or is larger than 4 MB, is refused with a message and nothing is kept.
  A font that later disappears falls back to the built-in choice instead of failing.
- One loader (`Faces`) now serves assets and imported files, so every place that draws a lyric —
  stage, thumbnails, poster, notification — reads the same face.
- Checks: `tools/test/FontTest.java`, 10 cases (the list, the look resolving an imported face, a
  saved look keeping the id, an unknown id falling back, a bad id being dropped, built-ins unchanged).

## 12.5 — more scripts in Latin letters

- **Lyrics in Latin letters** now reads more than Hindi: Japanese kana (さくら → sakura, がっこう →
  gakkou, コーヒー → koohii, きょう → kyou), Korean Hangul (안녕하세요 → annyeonghaseyo), Cyrillic
  (привет → privet), Greek (γεια σου → geia soy), the Arabic script (سلام → slam) and Hebrew
  (שלום → shlvm). Devanagari goes through the same Hinglish reader as before.
- Han characters need a dictionary, so they are left as they are while the kana around them is read.
- The switch in *App › Words* is renamed to *Lyrics in Latin letters* and says what it does.
- Checks: `tools/test/RomanTest.java`, 45 cases — kana (long vowel mark, small tsu, yōon, katakana,
  lone small kana), Hangul with and without a final, Cyrillic and Greek in both cases, Arabic and
  Urdu letters, Hebrew final letters, text that must not change (Latin, Han, punctuation, null),
  and lines: words read, timing, translation and chorus count kept.

## 12.4 — an update check

- **Updates** in *App › About*: asks GitHub for the newest release once a day on its own, and at once
  when the row is tapped. It says "Up to date · checked today", or "Version 12.5 is available · tap to
  open", which opens the release page.
- A newer version is announced once with a short toast; a check that cannot reach GitHub says nothing
  unless it was asked for by hand, and never blocks or slows the stage.
- The version comparison is numeric, not textual: 12.10 is newer than 12.9, "v12.4" equals "12.4", a
  missing part counts as zero, and a draft, a prerelease, an error object or a page that is not JSON
  is not an update.
- **The notification, richer** (it arrived in 12.3): a *now-playing card* style, drawn by the app —
  the song's three colours as a tonal gradient, the lyric in the face the look uses on the stage, the
  cover in a rounded square, a pill progress line, square corners edge to edge and Material 3
  Expressive shapes. It has a compact row when collapsed and a taller card with the translation when
  expanded. *App › Display › Notification style*: Plain text or Now-playing card, and the row updates
  the moment it is chosen. Plain text shows the line once, with the translation under it when there
  is one. The notification stays put — it cannot be swiped away — and it sorts below the player's own
  notification.
- Checks: `tools/test/UpdateTest.java`, 22 cases on the comparison and the parsing.

## 12.3 — a line in the notification

- **Line in the notification** (App › Display): one quiet, ongoing notification carries the line being
  sung — and its translation on a second row when the source has one — in the shade and on the lock
  screen. Low-importance channel, no sound, no vibration, no badge, one row that updates in place.
- Nothing to see when nobody is singing: the notification hides when the line is empty and the music
  is stopped. Android 13 and later ask for notification permission the first time it is switched on;
  a refusal turns the switch back off instead of asking again.
- Checks: `tools/test/NoteTest.java`, 14 cases on the wording (title with and without an artist,
  a line with and without a translation, a translation equal to the line, null and blank input).

## 12.2 — sleep timer

- **Sleep timer** in *App › Display*: off, 15, 30, 45 or 60 minutes, or *End of this song*. The row
  says what is left ("30 min", "End of song", "Off").
- When it runs out the stage goes black and quiet (the standby look), the screen-on flag is released
  and a tap wakes it again. A song change or a stop fires the end-of-song timer.
- The deadline is stored as a time, so leaving the app and coming back keeps the countdown.
- Checks: `tools/test/SleepTest.java`, 35 cases on the arithmetic and wording (deadlines, rounding
  up, zero and negative minutes, restoring a deadline that is already past, end of song replacing a
  minute timer and back).

## 12.1 — the second line

- **Translations under the lyric.** When the lyric source carries a translation — NetEase does, for
  most of its songs — it is shown as a small second line under the current lyric: one row when it
  fits, two when it does not, split at the word boundary that keeps the rows the same width. It never
  replaces the lyric and never leaks into it.
- The translation is cached with the lyrics, so it is there on the next play and offline.
- Romanisation and translation can sit on the same line; neither replaces the other.
- New switch: *App › Translation under the line*.
- Checks: 18 new cases in `LyricsTest` for the translation path (attached by time, dropped when it
  repeats the lyric, ignored when it is far away or has no times, kept through the cache, and the
  combined romanised + translated line).

## 12.0 — a stage worth looking at

**The stage**
- Every layout sets real lines: phrases stay together, words have spaces, rows share a baseline, and
  nothing leaves the screen at any size. Drift and Depth no longer print pairs of words backwards.
- Words perform while they are sung: they lift, swell and light up, and long notes stretch.
- New layout **Sing**: whole lines to read ahead, lit as they are sung.
- Three more: **Stairs**, **Wave** and **Spine**.
- Words that act: now and then a word does what it means. Six languages, and it can be switched off.
- The chorus can have its own layout, and six dials can follow the beat, the words, held notes, the
  chorus or the whole song. Both are saved and shared with the look. Fifteen ready looks use them.
- Breaks: when nobody sings, the cover and title take the stage, and three dots count the singer in.
- Backgrounds are mixed from the cover in a colour space that keeps them clean, and stay dark enough to
  read on. New: Art and Flat.
- Arabic, Urdu, Persian and Hebrew lines keep their letters joined and read from the right.

**Controls**
- New player: a small pill, and a full card with a seekable wave and your looks.
- Settings is now a deck under the running stage: **Looks, Tune, Song, App**. Four styles to choose from: Expressive, Studio, Paper and Night.
- **Looks**: save, share, import, undo, compare, surprise me, and one look per song if you like.
- New welcome with a silent demo song and help for Android 13's locked switch.
- The app speaks Hindi, Spanish, Portuguese and Indonesian. A language is one text file.
- Floating lyrics: the stage in a small window over other apps.
- Launcher shortcuts, a themed icon, and back handling for Android 13 and later. Targets Android 16.
- TalkBack, large text, landscape, small phones.

**Music and lyrics**
- Follows whichever player starts. Position comes from the player's own reports.
- The beat is measured, tapped, or absent. It is no longer guessed from the number of words.
- Lyrics appear as soon as one source has a good match, get better if a better one arrives, and are
  checked against the song's title, artist and length. Failed lookups are tried again when you are online.
- New source: AMLL TTML DB. NetEase works outside China,
  with word timing. Textyl is gone: the service has been dead since 2024. Files in any common encoding open.
- Hindi in Latin letters drops the silent vowels: *karte*, not *karate*.
- Headphone delay, for Bluetooth.
- Time a song yourself: press once as each line begins.

**Sharing and releases**
- Share a moment as a video or a picture, drawn by the same code as the stage, or
  the whole song as one page.
- One permanent signing key, one version file, and checks for every change.

## 11.1 — crash fixes and edge cases

- **Settings no longer crashes on any tab.** `toggleRow` returned the capsule switch (already a
  child of its row) instead of the row, so adding it to a tray threw
  `IllegalStateException: The specified child already has a parent` on Look, Words, Rhythm and
  Lyrics. It now returns the row; the audio toggle is kept by reference.
- **Empty lyric lines** (no words) no longer crash a layout: `StageLayout.build` returns an empty
  layout, the Message thread skips them, and the parser drops them at the source.
- A wide edge-case sweep in `CoreTest`: every mode × {1 word, 1 letter, a 34-letter word, 20 words,
  empty, CJK, emoji, punctuation} × {320×240, 1920×1080, 1080×2400, 2220×1080} × {0.6, 1.0, 1.3}
  type scale; backdrops on 2×2 buffers, zero flow/intensity and unknown style; empty and malformed
  LRC/TTML; null and empty titles; `chooseV3` over negative seeds.

## 11.0 — backgrounds and AOD

- **Backgrounds**: Liquid (the rippling mesh, kept), Mesh, Glass, Lines, Light, Plasma, Ink, Satin,
  plus **Auto** (Hype → Plasma, Bold → Lines, Warm → Mesh, Calm → Satin, Sad → Ink).
- **Gradient customizer**: colours from the album art or a preset (Peach, Opal, Sorbet, Lagoon,
  Dusk, Aurora, Cosmos, Ember), with Flow and Intensity sliders.
- Bright backdrops get an automatic contrast veil so every lyric mode stays readable.
- **AOD** (always-on black): fade to black, slow dim monochrome line, burn-in drift, quiet clock,
  ~16 fps loop, screen stays awake.

## 10.0 — Settings control panel, Message variety, mode transitions

- Settings rebuilt as a control panel: header, Look / Words / Rhythm / Lyrics tabs, grouped trays,
  capsule switches, pill sliders, tap-tempo pad, sync stepper, live mini stage, accent from the song.
- Message: per-line seeded tilt/zoom/roll, four bubble entries (pop, stretch-morph, letter spread,
  drop-in).
- Mode switches cross-fade over ~0.45 s.

## 9.2 — Message fixes and fluidity

- Bubbles stay inside the screen under the tilt and zoom (perspective compensation, gentler zoom).
- No per-frame allocations in the draw path; paused playback draws at ~10 fps.
- One-time gesture hint on the stage.

## 9.1 — Message tilt and zoom

- Page tilt flipped toward the speaker's side.
- Camera pushes in on the bubble being typed into.
- iOS-style typing bubble (8.5 dp dots, 12.5 dp pitch, 0.2 s stagger, 1.2 s loop) and send pop.

## 9.0 — AMV suite and a live Message thread

- Six new modes: Impact, Slice, Glitch, Echo, Cinema, Whip.
- Message: the thread keeps every bubble and scrolls; flat ink; smaller Delivered; 3D page tilt.

## 8.0 — the craft pass

- Message rebuilt to iOS: exact palette, 18 dp corners, wrapping bubbles, tails, typing dots,
  Delivered / Read, timestamp, contact header, composer.
- Player bar: 48 dp targets, hairline progress with a thumb, fade + slide auto-hide, haptics.
- Settings: card grid with a gold ring, haptic detents, insets.

## 7.0 — 3D, editorial, audio-reactive

- Poster and Depth modes; optional audio reactivity (bass / mids / highs);
  TTML, ELRC, backing vocals and duets; shareable 1080×1920 lyric card; AGSL shader path (API 33+).

## 6.0 — edit-grade motion

- Overshoot easing, hero hierarchy (mask reveal, outline, tracking), whip-pan camera with tilt and
  zoom punch, film grain, vignette, RGB split; any-player support; parallel lyric providers with
  ranking; manual search; draggable progress; skip and pinch gestures.

## 5.0 — fixes and the font slider

- Settings crash fixed (graph node loop after letters); player bar auto-hides; vinyl overlaps the
  cover corner; round ripples; type size slider; Message rebuilt with iMessage colours.

## 4.0 — letters, Message, vinyl, Hinglish

- Every word spelled out in letters; Message mode; vinyl record; BPM; Hinglish romanisation;
  four lyric providers; caption line; player bar; quiet-luxury Settings.

## 3.0 — the v3 engine

- Drift, Angle, Scatter, Graph, Solo, Auto (infinite canvas), Auto v2 and Auto v1 kept side by side;
  vibes, palettes, 11 OFL fonts, liquid surface.

## 2.0 — the second engine

- Scene templates (drift / angle / graph / solo), random accent words, system font, auto-hide buttons.

## 1.0 — first build

- Legacy v1 styles (stack, slide, zoom, letters, scatter, flow, solo), lyric parser, palette
  extractor, blurred-cover backdrop.
