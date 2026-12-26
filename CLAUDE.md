# CLI Keyboard

An English and Japanese Android keyboard in Kotlin, drawn by hand. The README says what it does.

## Rules
- **Privacy:** a keyboard sees everything typed. No permissions, so no internet. Learn nothing in password or private boxes. Learned words stay on the phone.
- **Never commit** `release.jks`, `signing.properties`, the `SIGNING_KEY` text or personal details. The repository is public.
- **Versions:** up 0.1 for features, 0.0.1 for fixes. `BUILD` goes up by one every time, and never down.
- **Pushing:** push finished, tested commits to `main` without asking.
- **Releasing:** only when the user says so, for example "push 0.1.3".
- **Look:** black and green, the Hack font, and every key separate. For a change in looks, show pictures of a few options first.

## Replies
- Tag claims by confidence: 🟢 **[Certain]** for hard evidence, 🟡 **[Likely]** for a strong inference, 🔴 **[Guessing]** for filling gaps.
- Use plain language and keep it short. Say if there is a better option. Cite sources in APA style.
- Say what was not tested. The user tests on a Galaxy Z Flip 7.

## Build and test
Needs the Android SDK (`ANDROID_HOME`) and Java 17 or newer.

    ./gradlew testDebugUnitTest assembleDebug

- If the Robolectric download is blocked, add `-ProbolectricRepo=https://maven-central.storage-download.googleapis.com/maven2`.
- `TypingTest` types on the real keyboard and saves pictures to `app/build/shots`. Look at them after changing how anything is drawn.
- The tests don't run Mozc itself, only the messages to it, so check kanji on a phone.
- `tools/phone_test.sh` types on a virtual phone. That needs `-Pabi=x86_64` and an x86_64 engine from `tools/build_mozc.sh`. Without hardware acceleration, Android 14 is slow and Android 17 never finishes starting.

## Release
1. Set `VERSION` and `BUILD`, and add a heading at the top of `CHANGELOG.md`. The text under it becomes the release notes.
2. Run the tests, then push `main`.
3. When the user says so, run the Release workflow on `main`. It tests, signs, checks and publishes.
4. Download the published APK and check its version, certificate and permissions. Obtainium gives it to the phone.

## Where things are
In `app/src/main/java/local/clikeyboard/`:
- `Keyboard.kt` is the service, `Face.kt` draws the keys and reads touches, and `Layout.kt` has the keys.
- `Words.kt` is English autocorrect. `Kana.kt` is Japanese without a dictionary, and `Mozc.kt` talks to the kanji engine.
- `Store.kt` holds everything remembered, and `Settings.kt` is the app's page.

`MozcJni.kt` must keep its package name, because the engine looks for it. Android draws its own buttons over the bottom 48 dp of every keyboard, so nothing can go there.
