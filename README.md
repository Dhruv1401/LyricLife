# LyricMotion

An Android app that turns the lyrics of whatever music player is playing into kinetic typography —
a liquid mesh coloured by the album art, a vinyl record turning over the cover, and seventeen ways
to set a line, from quiet serif tracking to all-caps block stacks, glitch cuts, a 3D depth stage
and an iMessage thread that keeps scrolling.

It follows any player through the active media session: SimpMusic, Spotify, YouTube Music,
Poweramp, and so on. It is a visualizer only — your player keeps playing the audio; LyricMotion
follows what it plays.

Built for Android 10 (Galaxy Note 9, SM-N960F) and up: `minSdk 26`, `targetSdk 34`, no libraries
(plain Android framework Java), twelve bundled OFL fonts.

![modes](docs/preview-sheet.png)

*Frames rendered by `tools/preview` from the same layout, pose, liquid, vibe and font code the app
runs. Java2D does not shape Devanagari conjuncts, so the phone sets Hindi lines better than these
pictures do.*

## Modes (Settings › The look)

| Mode | What it does |
| --- | --- |
| **Auto** | The infinite canvas: each line keeps its place and the camera travels to the next — down, right, left, up — with a whip-pan, a ±3° tilt, zoom punch and ghost passes while travelling. Per-line style is chosen by the song's vibe |
| **Drift** | Two tilted words at a time joined by a curve, dotted arcs, depth parallax |
| **Angle** | Two or three rows at different tilts; rows fly in with a zoom and skew |
| **Scatter** | A collage: every word placed freely, mixed sizes and tilts, some vertical, joined by curves |
| **Poster** | Editorial cover: full-bleed rows, solid and hollow alternating, accent highlight wipe on the hero, giant watermark, micro-HUD |
| **Depth** | 3D stage on `android.graphics.Camera`: words swing in on X/Y and settle at depths, hero nearest the eye |
| **Impact** | All-caps block stack filling the width; words slam in from 1.45×, hero in an accent box, camera shake and beat dip |
| **Slice** | Hero word cut in two halves whipping in from opposite sides, hairline flash on the cut |
| **Glitch** | Strip slicing, RGB split and glyph scramble on entrance and beats, then razor-sharp hold |
| **Echo** | Hero word as an outline repeat stack, solid word in front, pulsing on the beat |
| **Cinema** | Serif + italic hero, tracking that tightens, rack-focus halo pull |
| **Whip** | The page whips in rotated ±90° and snaps square on the first word, ghost trails while travelling |
| **Message** | The lyric as an iMessage thread: blue and light bubbles, phrases back and forth, a live scrolling thread, a 3D page tilt toward the speaker's side (angle, cross-lean, roll and zoom vary per line), a camera push-in on the bubble being typed into, an incoming typing bubble with three rising dots, and four seeded bubble entries — pop, stretch-morph, letter spread, drop-in |
| **Graph** | One continuous vine for the whole song; the camera follows it |
| **Solo** | One word at a time, large, with a karaoke row below |
| **Auto v2** | The 2.0 auto: drift / angle / graph / solo per line, random accent words, system font |
| **Auto v1** | The 1.0 auto: stack / slide / zoom / letters / scatter / flow / solo, blurred-cover backdrop |

Shared across the v3+ styles: every word is spelled out in letters (each letter starts a little
after the last), the hero word is bigger, hero words sometimes rise out of a baseline mask, and
tracking animates on entrance.

## The five vibes

| Vibe | Read from | Display / text face (Latin) | Motion |
| --- | --- | --- | --- |
| **Melancholy** | sad words (cry, alone, tears, tanha, yaad, judai…), slow pace, grey cover | Instrument Serif / Instrument Serif Italic | slow, soft, no motion blur |
| **Calm** | quiet words (ocean, moon, breathe, sukoon, khwab…), slow-medium pace | DM Serif Display / Instrument Serif Italic | gentle |
| **Warm** | love words (heart, pyar, ishq, jaan…), medium pace, romantic genre | Rozha One / Mukta | medium |
| **Bold** | power words (fire, king, rise, jung, jeet…), rock / hip-hop genre | Archivo Black / Khand Medium | fast, more zoom and skew, slight overshoot |
| **Hype** | party words (run, jump, louder, naacho, dhamaka…), fast pace, dance genre | Anton / Khand Bold | fastest, biggest travel, most overshoot |

Hindi songs swap in the Devanagari faces (Tiro Devanagari Hindi, Rozha One, Khand, Mukta).
Tempo (Settings › Rhythm, typed or tapped, or estimated from the sung pace) feeds the motion
energy and a beat swell.

## Where the lyrics come from

Providers are queried at once (≈3.2 s deadline) and ranked: word-synced (NetEase `yrc` /
enhanced LRC) > line-synced > plain text, ties to the higher-priority provider. Titles are cleaned
first ("(Official Video)", "[4K]", "| Full Song", "feat. …", "- Topic", "VEVO").

1. **LRCLIB** — synced and plain lyrics, no key.
2. **NetEase Cloud Music** — synced lyrics and word-level `yrc` timing.
3. **Textyl** — synced lyrics.
4. **Lyrics.ovh** — plain lyrics.

Results are cached per song, so a re-play is instant and works offline. Formats: LRC, enhanced
LRC (`<mm:ss.xx>` word tags), Apple-style TTML (`<p>` / `<span>` timing, `ttm:role="x-bg"` backing
vocals, `ttm:agent="v2"` duets), plain text. Backing vocals (TTML or lines in parentheses) are set
smaller and softer, and speak from the other side in Message.

**Hinglish** (on by default): Devanagari lines are transliterated to Latin letters on the phone,
at the same timing. **Wrong lyrics? Search** (Settings › Lyrics, or the Lyrics chip in the player
bar when a song has none) searches LRCLIB and NetEase, lists the hits (◆ word-timed, ◇ synced,
· plain) and pins the one you pick to the track. You can also load a `.lrc` / `.ttml` file or
paste lyrics; manual lyrics always win. Sync offset is ±0.25 s per song.

## Controls

- **Player bar (bottom, slips away):** appears on a song change, on play/pause and on any tap on
  the stage (~2.5 s), then fades and slides down. ⏮ ▶⏸ ⏭ · song · draggable progress hairline
  (drag to seek) · **↗** share the current moment as a 1080×1920 lyric card · **Lyrics** chip when
  a song has none · ⚙ Settings.
- **Stage:** tap or drag to ripple the surface · double-tap the left third = previous track, the
  right third = next track · pinch = type size. Switching mode cross-fades from the old look to
  the new one over ~0.45 s.
- **Settings (Controls):** a compact header and four segmented tabs — **Look** (live mini stage,
  category filter All / Editorial / AMV / Classic, seventeen mode cards, Edit FX), **Words**
  (live preview, type size 60–130 %, Romanise Hindi, caption line, vinyl), **Rhythm** (tap-tempo
  pad with −5/+5 and Auto, beat swell, Audio reactive), **Lyrics** (sync stepper, providers,
  files, search, player, About). Inter throughout, custom capsule switches and pill sliders,
  accent taken from the song's palette.

**Backgrounds** (Settings › Look › Background): Auto, **Liquid** (the rippling mesh surface), **Mesh**,
**Glass**, **Lines**, **Light**, **Plasma**, **Ink** and **Satin** — procedural engines in the spirit
of Plasmanica's mesh / glass / lines / light / plasma / ink / satin looks, each filled from the
song's colours. Auto picks by vibe (Hype → Plasma, Bold → Lines, Warm → Mesh, Calm → Satin,
Melancholy → Ink); a fixed choice is always used as-is. The gradient customizer switches the
colours from album art to eight presets (Peach, Opal, Sorbet, Lagoon, Dusk, Aurora, Cosmos, Ember)
with Flow and Intensity sliders. Bright backdrops get an automatic contrast veil so every lyric
mode stays readable on every background.

**AOD** (Settings › Rhythm): everything fades to black — a slow, dim, monochrome line drifts to
protect the panel, a quiet clock sits bottom-left, the frame loop drops to ~16 fps, and the screen
stays awake for a stand or a screen share.

**Edit FX** (on by default) covers film grain, vignette, motion trails, RGB split on impact and
the beat punch; off is a clean minimal look. **Audio reactive** is off by default: with microphone
permission it reads the output mix and drives bass → surface swell and camera punch, mids → the
accent word's breathing, highs → grain sparkle; if unavailable it falls back to the tempo engine.

## How it works

```
media session ──▶ MediaWatcher ──▶ TrackInfo (title, artist, album, genre, duration, art, position)
                                       │
                  LyricsRepository     │ providers in parallel → ranked → cached
                                       ▼
                  Deva.romanizeLines() │ Hinglish
                                       ▼
                  Vibe.of(lyrics, pace, palette, genre).withBpm(tempo) → fonts, energy, accent, flow
                                       ▼
   StageLayout (drift / angle / scatter / poster / depth / impact / slice / glitch / echo /
                cinema / whip / message / solo) · InfiniteRun (Auto) · GraphRun (Graph) · LegacyV1
                                       ▼
                  StageView.onDraw() → Canvas: Liquid mesh, vinyl, caption, links, bubbles, type
```

- `core/` is pure Java: `Vibe`, `StageLayout`, `InfiniteRun`, `GraphRun`, `LegacyV1`, `Curve`,
  `Liquid`, `Deva`, `LyricParser`, `TextSanitizer`, `LyricsRank`, `Palette`, `Scene`.
- `tools/test/CoreTest.java` checks the engine on the JVM; `tools/preview/Preview.java` renders
  the same code on the desktop with the real bundled fonts.
- `StageView` is the only renderer: one `Canvas`, one `Paint` for type, layouts cached per line;
  the liquid field is 64 px wide, rebuilt each frame and scaled up (an AGSL shader path refines it
  at full resolution on Android 13+).

## Project layout

```
app/src/main/java/com/dhruv/lyricmotion/
  MainActivity.java        the stage, the player bar, onboarding; applies settings
  SettingsActivity.java    the settings page with live mode previews
  StageView.java           the Canvas renderer: every mode, vinyl, caption, bubbles, effects
  MediaWatcher.java        active media session → track, position, transport, genre
  NowPlayingListener.java  NotificationListenerService (permission + fallback artwork)
  LyricsRepository.java    four providers, parallel lookup, ranking, cache, manual lyrics, search
  AudioPulse.java          Visualizer(0) → bass / mids / highs (optional)
  CardExporter.java        freeze the current moment into a shareable 1080×1920 card
  ShareProvider.java       serves the card to the share sheet
  TrackInfo.java
  core/                    pure-Java engine
    Vibe.java              mood + tempo → fonts, energy, accent, flow, easing personality
    StageLayout.java       all layouts, links, bubbles, per-letter poses, message thread
    InfiniteRun.java       Auto: per-line frames on an endless canvas, camera curves
    GraphRun.java          Graph: trunk/leaf tree per line, placement, camera
    LegacyV1.java          the 1.0 layouts and poses
    Liquid.java            mesh-gradient surface with ripples
    Deva.java              Devanagari → Latin (Hinglish)
    LyricParser.java       LRC, ELRC, TTML, backing vocals, duets
    TextSanitizer.java     strips streaming-title noise
    LyricsRank.java        ranks lyric candidates across providers
    Curve.java  Scene.java  Palette.java  LyricLine.java  LyricWord.java  Rng.java  TextMeasurer.java
app/src/main/assets/fonts/ twelve OFL fonts + LICENSE.txt
app/src/main/res/          themes (stage + settings), strings, adaptive icon
tools/build_apk.sh         Gradle-free build: aapt2 → javac → d8 → zipalign → apksigner
tools/test/CoreTest.java   JVM checks for the core engine
tools/preview/             Java2D preview renderer + sample lyrics and art
docs/                      preview images
.github/workflows/         CI: CoreTest + APK build on push, release asset on v* tags
```

## Build from source

Needs JDK 17, Android SDK platform 34 + build-tools 34.0.0, and `zip`.

```bash
export ANDROID_HOME=~/Android/Sdk
bash tools/build_apk.sh            # -> build/LyricMotion.apk
```

The script signs with `keystore/lyricmotion.keystore` and generates it on first run if it is
missing (it is not committed). Do not reuse that development keystore for a public release —
make your own (`keytool -genkeypair …`) and sign with it, or let CI build with its own.

The folder also opens in Android Studio (Gradle files are included) if you prefer.

**Core checks:**

```bash
mkdir -p build/core build/test
javac -d build/core $(find app/src/main/java/com/dhruv/lyricmotion/core -name '*.java')
javac -cp build/core -d build/test tools/test/CoreTest.java
java -cp build/core:build/test CoreTest
```

**Preview a mode without a phone** (from the project root):

```bash
javac -cp build/core -d build/preview tools/preview/Preview.java
java -Djava.awt.headless=true -cp build/core:build/preview Preview sheet tools/preview/sample.lrc 35.9 sheet.png tools/preview/art.png 4242
java -Djava.awt.headless=true -cp build/core:build/preview Preview one tools/preview/sample.lrc message 35.9 1080 2220 frame.png tools/preview/art.png 4242 warm
```

## Troubleshooting

| Symptom | Fix |
| --- | --- |
| The stage never leaves "Play a song in any player" | Notification access is off, or nothing is playing. Re-check onboarding. |
| Android 13+: the Notification access toggle is greyed out | Android 13 blocks side-loaded apps from sensitive settings until you allow it: Settings › Apps › LyricMotion › ⋮ › **Allow restricted settings**, then turn Notification access on. |
| "No lyrics found" | Tap **Lyrics** (or Settings › Lyrics) → search, load a `.lrc` / `.ttml` file, or paste lyrics. |
| Lyrics early or late | Settings › Lyrics → **− 0.25 s / + 0.25 s**; saved per song. |
| Vibe feels wrong for a song | It is read from the words, pace, cover and genre; pick a mode by hand, or set the tempo yourself. |
| A provider is slow or down | Settings › Lyrics: switch it off; the others are still tried. |
| Several players are open | Settings › Player: pin the one to follow. |

## Privacy

No accounts, no analytics, no ads. The app talks only to the lyric providers (song title and
artist): lrclib.net, music.163.com, api.textyl.co, api.lyrics.ovh. Everything else stays on the
phone. Microphone access is requested only if you turn on Audio reactive, and only to read the
output mix for the visualizer.

## Credits and licence

- LyricMotion is MIT licensed — see [LICENSE](LICENSE).
- Layout, motion and palette ideas are ported from [LyricalStudio](https://github.com/arijit-debug/LyricalStudio) by Arijit Naskar
  (MIT); the lyric parser, palette extractor, scene choosers, the Graph vine and the 1.0 layouts
  follow its design.
- Fonts: Anton, Archivo Black, Instrument Serif, DM Serif Display, Rozha One, Khand, Mukta, Tiro
  Devanagari Hindi and Inter — SIL Open Font License 1.1 (see `app/src/main/assets/fonts/LICENSE.txt`).
- Lyrics: LRCLIB, NetEase Cloud Music, Textyl, Lyrics.ovh. Lyrics belong to their writers and
  publishers.
- Not affiliated with SimpMusic, Spotify, YouTube, Apple or Google.
