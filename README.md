# Subtext

An Android keyboard that reads the open chat and writes three replies in your own style. Works with Claude, Gemini or Grok, using your own API key. No server of its own.

- **Replies:** modes from Rizz to Work, a heat setting, Decode, Improve, conversation starters.
- **Typing:** autocorrect from finger position and context, slide typing, next-word guesses, Hinglish. All on the phone.
- **Strip:** one-tap codes, latest screenshot, clipboard, emoji, GIFs, snippets.

## Folders

    app/        the Android app (Kotlin, no UI libraries)
    landing/    the marketing site (static, Three.js and Skia through CanvasKit)

## Build the app

You need JDK 17 and the Android SDK (platform 35).

    ./gradlew testReleaseUnitTest
    ./gradlew assembleRelease

The APK lands in `app/build/outputs/apk/release/`. Release signing reads `keystore.properties` in the project root (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). That file and the key are not in this repo. Without them the build uses your debug key, and such an APK cannot update an official one.

## Run the site

    python3 -m http.server -d landing

Vercel serves `landing/` as a static site.

## CI, releases and updates over the air

- Every push and pull request runs the tests and lint.
- A push to `main` with `apk` in the commit message also builds a signed APK and publishes a GitHub release with `subtext.apk` and `update.json`. You can start the same build by hand: Actions, CI, Run workflow.
- Phones look at the latest release twice a day at most and offer the update in the app. The website links to the latest release too (set in `landing/download.js`). Until there is one, it serves its own copy, `landing/subtext.apk`.
- A push that touches `landing/` redeploys the site through Vercel.

The release job needs four repository secrets: `KEYSTORE_BASE64`, `KEYSTORE_PASSWORD`, `KEY_ALIAS`, `KEY_PASSWORD`. Bump `versionName` in `app/build.gradle.kts` for each release. The version code comes from the CI run number.

## Permissions

- **Accessibility:** reads the visible chat when you ask for a reply. Off in password fields and recognised banking apps.
- **SMS and notifications (optional):** one-tap codes, kept in memory only.
- **Photos (optional):** offers your latest screenshot.

## Credits

Word list: [wordfreq](https://github.com/rspeer/wordfreq), CC BY-SA 4.0. Emoji list: Unicode. GIFs: GIPHY. Site: Three.js (MIT), CanvasKit (BSD), Host Grotesk (OFL).
