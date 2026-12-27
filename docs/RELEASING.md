# Releasing

Android installs an update only when it is signed with the same key as the version on the phone.
So there is one key, for ever, and it has to exist before the first public release.

**Once**

1. Make the key on your own computer, or keep using `keystore/lyricmotion.keystore` if you already
   have one and people already run builds signed with it:
   `keytool -genkeypair -keystore release.keystore -alias lyricmotion -keyalg RSA -keysize 4096 -validity 20000`
2. Store the file and its password in two places that are not this repository. Losing them means every
   user has to uninstall and start again.
3. In the repository settings, under Secrets and variables → Actions, add
   `RELEASE_KEYSTORE_B64` (`base64 -w0 release.keystore`; on a Mac `base64 -i release.keystore`) and `RELEASE_KEYSTORE_PASS`.
4. After the first release, commit the fingerprint it prints as `docs/signing-certificate.sha256`.
   The workflow then refuses to publish with any other key.

**Every time**

1. Raise both numbers in `version.properties` and write the changes under a new heading in `CHANGELOG.md`.
2. Copy the short version of those changes into `fastlane/metadata/android/en-US/changelogs/<VERSION_CODE>.txt`
   (500 characters at most, no markdown). F-Droid and IzzyOnDroid show that file as the release
   notes, and `MetadataTest` fails until it exists.
3. `tools/test.sh`, then install the build over the previous version on a real phone.
4. `git tag v12.0 && git push origin v12.0`
