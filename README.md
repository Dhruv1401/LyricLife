# LyricLife

The words of the song you are playing, as moving type on your phone.

[![CI](https://github.com/Dhruv1401/LyricLife/actions/workflows/ci.yml/badge.svg)](https://github.com/Dhruv1401/LyricLife/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Dhruv1401/LyricLife?label=release&color=ff375f)](https://github.com/Dhruv1401/LyricLife/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Dhruv1401/LyricLife/total?label=downloads&color=ff375f)](https://github.com/Dhruv1401/LyricLife/releases)
[![Stars](https://img.shields.io/github/stars/Dhruv1401/LyricLife?label=stars&color=ffd60a)](https://github.com/Dhruv1401/LyricLife/stargazers)
[![License: MIT](https://img.shields.io/badge/license-MIT-0a84ff.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](#get-it)
![Size](https://img.shields.io/badge/size-2%20MB-8e8e93)
![Libraries](https://img.shields.io/badge/libraries-none-8e8e93)

<!-- TODO: Drag and drop a 15s .mp4 screen recording here in GitHub's web editor -->

![LyricLife, one song, six styles](docs/hero.webp)

A song's lyric sheet on a player screen is just a dead paragraph with a moving line under it. The
words are all there at once, in the same font, at the same size, and it feels so sterile and
insipid. LyricLife takes the one line being sung and gives it the whole screen: it lands when the
singer lands on it, it stretches on a held note, it tilts, and the next line comes up before you
have to look for it. That is the goal, to breathe life into your lyrics and to watch and enjoy them
instead of reading them.

This is not a music player in any way. You keep using your own music apps and LyricLife is the
companion for the lyrics. Made for desk setups, for a song visualiser, or for anyone who just wants
to enjoy a song like never before.

One Android app, plain Java against the framework, with no libraries at all, in about 2 MB. No
account mess, no adverts and no trackers, just whole immersion.

**Contents:** [Get it](#get-it) · [Why it is different](#why-it-is-different) · [Looks](#looks) ·
[What it does](#what-it-does) · [Privacy](#privacy) ·
[If something does not work](#if-something-does-not-work) ·
[Contributing](#contributing) · [For developers](#for-developers) · [Credits](#credits-and-licence)

## Get it

- Download the APK from **[Releases](../../releases/latest)**. The newest one is always there as
  `LyricLife-<version>.apk`, with a `SHA256SUMS` beside it.
- Or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) and let it pick up
  updates. The address to paste in is `https://github.com/Dhruv1401/LyricLife`.
- Android 8.0 or later, built against Android 16.

**Set up in three steps**

1. Open the app and press **Connect my music**. It opens Android's *Notification access* page.
2. Turn LyricLife on. On Android 13 and later the switch may be greyed out for apps from outside a
   store: open *Settings › Apps › LyricLife*, press **⋮** and choose **Allow restricted settings**,
   then try again.
3. Play a song in any player.

No music at hand? **Try the demo first** plays a built-in song, silently.

## Why it is different

Most lyric views are just a list. A list tells you about the words and nothing about the song. This
is the other way round: the line you are hearing is the biggest thing on the screen. When a word
means something it can do that thing for a moment. The result is the difference between reading a
lyric and watching one.

It is also built differently from most of what is on the store:

- **It works with your player, not instead of it.** No library to import, no account, no scan of
  your storage. If your music player shows a notification, LyricLife can read it and work from there.
- **There is nothing inside it.** No AndroidX or Compose, no image or networking library. The stage
  is one custom `View` and a canvas. That is why the APK is about 2 MB and why it starts instantly.
  Good apps needn't always be huge and hog the system.
- **It knows how long a word takes to sing.** When the source has word timings (TTML, YRC, word-level
  LRC) it uses them. When it does not, it does not give up: it estimates from syllable weight (that
  guess is often wrong), and when it is you can tap the button once per line while the song plays
  and fix it yourself.
- **It reads more than one script.** Japanese kana, Korean, Cyrillic, Hindi, Greek, Arabic script and
  Hebrew can be shown in Latin letters at the same timing, with the original a tap away.
- **It is checked by a computer, not by hope.** The layout engine is plain Java with no Android in
  it, so 3.2 million assertions about spacing and overlap run on a desktop JVM in about half a minute.
- **Nothing is uploaded, ever.** See [Privacy](#privacy).

## Looks

A *look* is one complete style: layout, type, motion, light and background. Six of them on the same
song, at the same line:

![Six looks, same song, same moment](docs/looks.jpg)

Pick one, tune it and give a song its own, or send it to a friend as a small text file.

**Fifteen layouts.** *Director* picks one for each line. The rest are there when you want one kind
only.

| Layout | What it does | | Layout | What it does |
| --- | --- | --- | --- | --- |
| **Director** | chooses a layout for every line | | **Depth** | words at different distances |
| **Sing** | whole lines to read and sing along to | | **Stairs** | each phrase one step further |
| **Poster** | big rows with one word on a bar of colour | | **Wave** | rows that ride a swell |
| **Impact** | heavy caps that fill the screen | | **Spine** | one word upright and the rest beside it |
| **Cinema** | quiet serif type, slow focus | | **Chat** | the song as a conversation |
| **Solo** | one word at a time | | **Vine** | one long line the camera follows |
| **Drift** | tilted words joined by a curve | | **Scatter** | a loose collage of words |
| **Editorial** | one line set large, its neighbours small | | | |

*More:* Angle, Slice, Whip, Glitch, Echo, Auto 2.0, Auto 1.0.

- **Words that act.** Now and then a word does what it means: *fall* falls, *dil* beats, *lejos*
  drifts apart. English, Hindi, Hinglish, Spanish, Portuguese and French — and it can be switched off.
- **The song turns the dials.** Glow, colour, flow, dim, vignette and grain can each follow the beat,
  the words, held notes, the chorus or the whole song. The chorus can have a layout of its own too.
- **Fourteen dials** for size, spacing, motion, singing, beat, camera, spread, tilt, glow, grain and
  more, with undo, a compare button and a *Surprise me*.
- **Your own font**: *Tune › Type › Import a font…* takes any `.ttf` or `.otf` from the phone and adds
  it to the face list, the poster and the notification card.
- **Ten backgrounds** — Liquid, Mesh, Glass, Lines, Light, Plasma, Ink, Satin, Art, Flat — coloured
  from the album art and kept dark enough that white words always read.
- **Twenty-one ready looks** ship in the app: Black Box, Deep Water, Fire Escape, Karaoke Night,
  Lighthouse, Long Way Home, Mehfil, Midnight Desk, Monsoon, Neon Sign, Newsprint, Paper Boat,
  Strobe, Tape Delay, Two Voices, and the six editorial editions Margin Notes, Index, Paperback,
  Oversized, Monograph and Proof.
- **Every song can remember its own look**, its own timing and its own tempo.

## What it does

![The player, the full player, Looks and Tune](docs/controls.jpg)

![Paper and Night, in English, Hindi and Spanish](docs/styles.jpg)

- **Word by word** when the timing exists, line by line when it does not, an estimate when there is none.
- **Hindi, and Hindi in Latin letters**: करते हैं becomes *karte hain*, at the same timing. Arabic, Urdu,
  Persian and Hebrew lines keep their letters joined and read from the right.
- **More scripts in Latin letters**: Japanese kana (さくら → sakura), Korean Hangul (사랑 → sarang),
  Cyrillic, Greek and Arabic-script letters, with the same switch. Han characters stay as they are.
- **A beat you can trust.** Tap it, or let the app listen to what the phone plays. When it is not sure,
  it does nothing instead of pretending.
- **Share a moment** as a video (8, 15 or 30 seconds; tall, square or wide) or a picture — drawn by the
  same code as the stage — or share the whole song as one designed page.
- **Floating lyrics**: leave the app and the stage shrinks into a small window over your other apps.
- **Four styles of controls**: *Expressive*, after Material 3 Expressive; *Studio*, quiet and flat;
  *Paper*, light with serif titles; *Night*, pure black for OLED.
- **In your language**: English, Hindi, Spanish, Portuguese and Indonesian.
  [Adding another](docs/TRANSLATING.md) is only one text file.
- **Standby** for a phone on a stand: black, dim, always on.
- **Sleep timer** for when you are falling asleep to it: 15, 30, 45 or 60 minutes, or the end of the
  song. The stage goes black and a tap brings it back.
- **A line in the notification**, if you want the words in the shade and on the lock screen. Off by
  default, and it can draw the cover and the song's colours instead of plain text.
- **Lyrics wrong?** Search, open a `.lrc` or `.ttml` file, or paste them. Late or early? Press the
  button as the line begins. No timing at all? Press once per line while the song plays, and it is
  timed.
- **Lyric sources**: LRCLIB, the AMLL TTML database, NetEase Cloud Music and Lyrics.ovh — asked in
  parallel, checked against the song's title, artist and length, and cached on the phone.
- **An update check** in *App › About*: it asks GitHub once a day whether a newer release exists and
  opens the release page if there is one. It does not install anything by itself.

## Privacy

To find lyrics, the app sends the song's title, artist, album and length to the lyric sources you leave
switched on: LRCLIB, the AMLL TTML database, NetEase Cloud Music and Lyrics.ovh. If your player
gives the cover as a web address, the app downloads it from there. Nothing else leaves the phone.
Android calls the permission "notification access"; the app uses it only to see which
media session is playing and to take the cover from that player's notification. The microphone permission
is asked for only if you switch on *Listen to the music*, and is used only to follow the sound this phone
plays. Nothing is recorded.

The update check is one request to `api.github.com` for the newest release of this repository. It
sends nothing about you or your music.

## If something does not work

| What you see | What to do |
| --- | --- |
| Notification access is greyed out | *Settings › Apps › LyricLife › ⋮ › Allow restricted settings*, then try again |
| The wrong app is followed | *App › Follow*, and pick the player |
| Words come before you hear them on Bluetooth | *App › Headphone delay* |
| One song is early or late | *Song › Timing* |
| The beat does nothing | Some phones and players do not let other apps hear the sound. Tap it under *Song › Beat* |
| The APK will not install over the old one | Uninstall the old LyricLife first. Builds signed with a different key cannot go over each other |

[Report a bug or a player that works](../../issues/new/choose).

## Contributing

The two easiest things to send are a look and a translation, and neither needs you to write any code.

- **A look** is one JSON file. Make it in the app, choose *Save as file*, and either open a pull
  request that adds it to `app/src/main/assets/looks/` or paste it into a
  [Share a look](../../issues/new?template=look.yml) issue. It ships in the next release with your
  name on it. The format is in [docs/MAKING_LOOKS.md](docs/MAKING_LOOKS.md).
- **A language** is one text file of about 300 lines. Copy `app/src/main/assets/lang/en.txt`, translate
  it line by line, and add the two lines [docs/TRANSLATING.md](docs/TRANSLATING.md) names. `LangTest`
  tells you which line is off.
- **A player report** goes in the [Works with my phone](../../issues/new?template=works-with.yml)
  template. That is how the list of players that work stays honest.
- **A bug** is most useful with the phone, the Android version, the player and a song that shows it.

## For developers

Plain Java on the Android framework and no libraries. `core/` has no Android in it and is tested on a
desktop JVM.

```bash
tools/test.sh                                      # every check, under a minute
ANDROID_HOME=~/Android/Sdk tools/build_apk.sh      # build/LyricLife.apk, signed with a local key
./gradlew assembleDebug                            # or open the folder in Android Studio
```

| Where | What |
| --- | --- |
| `StageView` and `core/StageLayout`, `SingRun`, `InfiniteRun`, `GraphRun` | the stage and its layouts |
| `core/EditorialRun` | the printed page and its editions |
| `core/Performance`, `core/Breaks`, `core/Moments` | what words do while they are sung, and between |
| `core/BeatTracker`, `core/TapTempo`, `AudioPulse` | the beat |
| `core/LyricLookup`, `LyricMatch`, `LyricFormats`, `LyricsRepository` | finding and reading lyrics |
| `MediaWatcher`, `core/PlayClock` | which player, and exactly where in the song |
| `Deck`, `LooksPage`, `TunePage`, `SongPage`, `AppPage`, `ui/` | the controls |
| `core/Look` | what a look is, and its file format |

A new layout needs a case in `StageLayout`, a line in `Modes`, and to pass `LayoutTest`, which sets lines
on four screens and checks that words are spaced, inside the picture and never overlap.

`tools/test.sh` is the whole suite and runs in about half a minute with a JDK and nothing else. The
Android build is checked separately by `tools/build_apk.sh` in CI, which is the only place the
Android-only classes are compiled.

Releases: [docs/RELEASING.md](docs/RELEASING.md). Changes: [CHANGELOG.md](CHANGELOG.md).

## How it was made

My idea and direction, with the entirety of the code written by AI assistants. Before you judge this
as another low effort vibecoded creation, just know that writing code by hand is super mundane. You
know what feels better? Orchestrating it and applying specific changes line by line while reading
the diff. Deciding everything while typing nothing is way better. So yes, the code is AI written,
but most of it came from a human mind.

If LyricLife made your listening better, a star would help other people find it.

## Credits and licence

- LyricLife is MIT licensed, see [LICENSE](LICENSE).
- Layout, motion and palette ideas are ported from [LyricalStudio](https://github.com/arijit-debug/LyricalStudio)
  by Arijit Naskar (MIT); the first lyric parser, palette extractor, scene choosers, the vine and the 1.0 layouts
  follow its design.
- Fonts: Anton, Archivo Black, Instrument Serif, DM Serif Display, Rozha One, Khand, Mukta, Tiro Devanagari Hindi
  and Inter, all under the SIL Open Font License 1.1 (`app/src/main/assets/fonts/LICENSE.txt`).
- Lyrics come from the sources named above and belong to their writers and publishers.
- Not affiliated with any music service.
