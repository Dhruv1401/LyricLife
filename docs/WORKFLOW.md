# How LyricLife is released

One feature at a time. Each feature is a branch, a pull request, a phone test, a merge, a tag and a
release. Nothing is pushed straight to `main`.

## Versions

`MAJOR.MINOR` in `version.properties`, which is the only place a version is written.

| Part | When it goes up | Example |
| --- | --- | --- |
| `MAJOR` | a redesign or a file format that older versions cannot read | 12 → 13 |
| `MINOR` | one user-visible feature, however small | 12.0 → 12.1 |
| `VERSION_CODE` | every release, by one | 15 → 16 |

A fix that is not a feature goes in with the next feature. Test builds carry the same version and are
never published: they are named `LyricLife-<version>-dev.apk` and live in the branch.

## One feature, start to finish

1. **Branch.** `feat/<short-name>`, for example `feat/second-line`. One idea per branch; if it needs
   two, it is two features.
2. **Build it.** The smallest change that does the whole job, in the existing style: plain Java, no
   libraries, `core/` free of Android.
3. **Checks.** `tools/test.sh` must pass, and the feature gets its own checks in `tools/test/`: the
   normal case, the empty case, the too-long case, the wrong-time case. A check counts only if it
   fails when the feature is broken.
4. **The entry.** One `## <version> — <name>` block in `CHANGELOG.md`, written for a person: what
   changed and why it matters, not a list of files.
5. **The version.** `version.properties`: `MINOR` + 1, `VERSION_CODE` + 1. Tag and version are
   checked against each other by the Release workflow, so they cannot drift.
6. **The phone.** Build `build_apk.sh release`, send the APK, and the owner installs it on the Note 9
   and tries it on a real song. A feature that has not been seen on a phone is not done.
7. **The pull request.** Title `12.1 — Translation under the line`. Body: what it does, why, how it
   was checked, what to try on the phone. Squash-merge into `main`.
8. **The tag and the release.** `git tag -a v12.1 -m "LyricLife 12.1"` on `main`, push the tag.
   The Release workflow checks the tag against `version.properties`, runs the checks, signs with the
   permanent key, and publishes the APK with the `CHANGELOG.md` section for that version as its notes.
   Until the signing key is in the repository secrets, the release is made by hand:

   ```bash
   git tag -a v12.1 -m "LyricLife 12.1" && git push origin v12.1
   gh release create v12.1 build/LyricLife.apk --title "LyricLife 12.1" --notes-file notes.md
   ```

## The signing key

One key, forever: Android only updates an app whose new APK is signed with the same key as the old one.
`docs/RELEASING.md` has the commands. The key file is never committed (`.gitignore` has `keystore/`),
the password goes in the repository secrets as `RELEASE_KEYSTORE_PASS` and the key itself as
`RELEASE_KEYSTORE_B64` (base64, one line). `docs/signing-certificate.sha256` holds the fingerprint so
every later release can be checked against it.

## The queue

Everything below 12.7 is merged and released. Add the next one to the bottom of this table.

| Version | Feature | State |
| --- | --- | --- |
| 12.1 | Translation under the line | released |
| 12.2 | Sleep timer | released |
| 12.3 | A line in the notification | released |
| 12.4 | In-app update check, a drawn notification card | released |
| 12.5 | Lyrics in Latin letters for more scripts | released |
| 12.6 | Bring your own font | released |
| 12.7 | Accent marks and capitals in the Latin readings, the Updates row opening the release | released |
| 12.8 | The name: LyricLife, package com.dhruv.lyriclife | released |
| 12.9 | Editorial layout and the Margin Notes look | built |
| 12.10 | Editorial turns, five more editions | built |
| 12.10.1 | Release key alias, flaky store test, README | built |

## The rules that keep it human

- Small commits with messages that say what and why. No "update files".
- No feature ships without a check and a phone test.
- No secrets, no build output, no personal files in the repository.
- A release note is written for someone deciding whether to install it.
