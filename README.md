# LyricMotion

**The words of the song you are playing, as moving type on your phone.**

[![CI](https://github.com/Dhruv1401/LyricMotion/actions/workflows/ci.yml/badge.svg)](https://github.com/Dhruv1401/LyricMotion/actions/workflows/ci.yml)
[![Release](https://img.shields.io/github/v/release/Dhruv1401/LyricMotion?label=release&color=ff375f)](https://github.com/Dhruv1401/LyricMotion/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Dhruv1401/LyricMotion/total?label=downloads&color=ff375f)](https://github.com/Dhruv1401/LyricMotion/releases)
[![License: MIT](https://img.shields.io/badge/license-MIT-0a84ff.svg)](LICENSE)
[![Android 8.0+](https://img.shields.io/badge/Android-8.0%2B-3ddc84?logo=android&logoColor=white)](#get-it)
![Size](https://img.shields.io/badge/size-2%20MB-8e8e93)

![Six looks, one song](docs/hero.webp)

LyricMotion is a stage, not a player. Keep your music in Spotify, YouTube Music, Poweramp, SimpMusic
or anything else that shows a media notification. LyricMotion finds the lyrics, follows the song and
sets every line as if someone had designed it: words land as they are sung, long notes stretch, the
page turns with the phrase, and the cover steps forward when nobody sings.

Native Android, plain Java, no libraries, no account, no ads, no tracking. MIT licensed, about 2 MB.
Built for and tested on a Galaxy Note 9 (Android 10), runs on Android 8.0 and up.

**Contents:** [Get it](#get-it) · [Looks](#looks) · [What else it does](#what-else-it-does) ·
[Privacy](#privacy) · [If something does not work](#if-something-does-not-work) ·
[For developers](#for-developers) · [Credits](#credits-and-licence)

## Get it

- Download the APK from **[Releases](../../releases/latest)** — `LyricMotion-12.0.apk`.
- Or add this repository to [Obtainium](https://github.com/ImranR98/Obtainium) and get updates by itself.
- Android 8.0 or later (built for Android 16).

**Set up in three steps**

1. Open the app and press **Connect my music**. It opens Android's *Notification access* page.
2. Turn LyricMotion on. Greyed out? Android 13 and later lock this switch for apps from outside a
   store: open *Settings › Apps › LyricMotion*, press **⋮** and choose **Allow restricted settings**,
   then try again.
3. Play a song in any player.

No music at hand? **Try the demo first** plays a built-in song, silently.

## Looks

A *look* is one complete style: layout, type, motion, light and background. Pick one, tune it, give a
song its own, or send it to a friend as a small text file.

![Billboard, Slow Cinema, Sing Along, Orbit, Broken Signal, Magazine](docs/looks.jpg)

**Fourteen layouts.** *Director* picks one for each line. The rest are there when you want one kind
only — and the older ones live under *More*.

| Layout | What it does | | Layout | What it does |
| --- | --- | --- | --- | --- |
| **Director** | chooses a layout for every line | | **Depth** | words at different distances |
| **Sing** | whole lines to read and sing along to | | **Stairs** | each phrase one step further |
| **Poster** | big rows, one word on a bar of colour | | **Wave** | rows that ride a swell |
| **Impact** | heavy caps that fill the screen | | **Spine** | one word upright, the rest beside it |
| **Cinema** | quiet serif type, slow focus | | **Chat** | the song as a conversation |
| **Solo** | one word at a time | | **Vine** | one long line the camera follows |
| **Drift** | tilted words joined by a curve | | **Scatter** | a loose collage of words |

*More:* Angle, Slice, Whip, Glitch, Echo, Auto 2.0, Auto 1.0.

- **Words that act.** Now and then a word does what it means: *fall* falls, *dil* beats, *lejos*
  drifts apart. English, Hindi, Hinglish, Spanish, Portuguese and French — and it can be switched off.
- **The song turns the dials.** Glow, colour, flow, dim, vignette and grain can each follow the beat,
  the words, held notes, the chorus or the whole song. The chorus can have a layout of its own.
- **Fourteen dials** for size, spacing, motion, singing, beat, camera, spread, tilt, glow, grain and
  more, with undo, a compare button and a *Surprise me*.
- **Your own font**: *Tune › Type › Import a font…* takes any `.ttf` or `.otf` from the phone and adds
  it to the face list, for the stage, the poster and the notification card.
- **Ten backgrounds** — Liquid, Mesh, Glass, Lines, Light, Plasma, Ink, Satin, Art, Flat — coloured
  from the album art and kept dark enough that white words always read.
- **Fifteen ready looks** ship in the app: Black Box, Deep Water, Fire Escape, Karaoke Night,
  Lighthouse, Long Way Home, Mehfil, Midnight Desk, Monsoon, Neon Sign, Newsprint, Paper Boat,
  Strobe, Tape Delay and Two Voices.
- **Every song can remember its own look**, its own timing and its own tempo.

[Make a look](docs/MAKING_LOOKS.md) and send it in: it is one JSON file and needs no code.

## What else it does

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
  [Adding another](docs/TRANSLATING.md) is one text file.
- **Standby** for a phone on a stand: black, dim, always on.
- **Lyrics wrong?** Search, open a `.lrc` or `.ttml` file, or paste them. Late or early? Press the button
  as the line begins. No timing at all? Press once per line while the song plays, and it is timed.
- **Lyric sources**: LRCLIB, the AMLL TTML database, NetEase Cloud Music and Lyrics.ovh — asked in
  parallel, checked against the song's title, artist and length, and cached on the phone.

![The player, the full player, Looks and Tune](docs/controls.jpg)

![Paper and Night, in English, Hindi and Spanish](docs/styles.jpg)

## Privacy

To find lyrics, the app sends the song's title, artist, album and length to the lyric sources you leave
switched on: LRCLIB, the AMLL TTML database, NetEase Cloud Music and Lyrics.ovh. If your player
gives the cover as a web address, the app downloads it from there. Nothing else leaves the phone. Android calls the permission "notification access"; the app uses it only to see which
media session is playing and to take the cover from that player's notification. The microphone permission
is asked for only if you switch on *Listen to the music*, and is used only to follow the sound this phone
plays. Nothing is recorded.

## If something does not work

| What you see | What to do |
| --- | --- |
| Notification access is greyed out | *Settings › Apps › LyricMotion › ⋮ › Allow restricted settings*, then try again |
| The wrong app is followed | *App › Follow*, and pick the player |
| Words come before you hear them on Bluetooth | *App › Headphone delay* |
| One song is early or late | *Song › Timing* |
| The beat does nothing | Some phones and players do not let other apps hear the sound. Tap it under *Song › Beat* |

[Report a bug or a player that works](../../issues/new/choose).

## For developers

Plain Java on the Android framework, no libraries. `core/` has no Android in it and is tested on a
desktop JVM.

```bash
tools/test.sh                                      # every check, under a minute
ANDROID_HOME=~/Android/Sdk tools/build_apk.sh      # build/LyricMotion.apk, signed with a local key
./gradlew assembleDebug                            # or open the folder in Android Studio
```

| Where | What |
| --- | --- |
| `StageView` and `core/StageLayout`, `SingRun`, `InfiniteRun`, `GraphRun` | the stage and its layouts |
| `core/Performance`, `core/Breaks`, `core/Moments` | what words do while they are sung, and between |
| `core/BeatTracker`, `core/TapTempo`, `AudioPulse` | the beat |
| `core/LyricLookup`, `LyricMatch`, `LyricFormats`, `LyricsRepository` | finding and reading lyrics |
| `MediaWatcher`, `core/PlayClock` | which player, and exactly where in the song |
| `Deck`, `LooksPage`, `TunePage`, `SongPage`, `AppPage`, `ui/` | the controls |
| `core/Look` | what a look is, and its file format |

A new layout needs a case in `StageLayout`, a line in `Modes`, and to pass `LayoutTest`, which sets lines
on four screens and checks that words are spaced, inside the picture and never overlap.
Releases: [docs/RELEASING.md](docs/RELEASING.md). Changes: [CHANGELOG.md](CHANGELOG.md).

## How it was made

One person's idea and direction, with much of the code written by AI assistants. That is why there are
so many checks: every change has to pass them, and bug reports from real phones are worth a lot.

If LyricMotion made your listening better, a star helps other people find it.

## Credits and licence

- LyricMotion is MIT licensed, see [LICENSE](LICENSE).
- Layout, motion and palette ideas are ported from [LyricalStudio](https://github.com/arijit-debug/LyricalStudio)
  by Arijit Naskar (MIT); the first lyric parser, palette extractor, scene choosers, the vine and the 1.0 layouts
  follow its design.
- Fonts: Anton, Archivo Black, Instrument Serif, DM Serif Display, Rozha One, Khand, Mukta, Tiro Devanagari Hindi
  and Inter, all under the SIL Open Font License 1.1 (`app/src/main/assets/fonts/LICENSE.txt`).
- Lyrics come from the sources named above and belong to their writers and publishers.
- Not affiliated with any music service.
