# LyricMotion — changelog

Versions before 9.0 were built and installed directly on the phone and never committed, so their
entries below are a written record rather than git commits. The git history starts at 9.0.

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
