# CLI Keyboard

An English and Japanese keyboard for Android that looks like a terminal. It has no permissions, so it can't use the internet.

- **Prompt line:** shows the word you are typing and the rest of it in dim green. `tab` takes it, and space puts in a spelling fix. Backspace straight after a fix puts your word back.
- **Swipe down** on a key for its small symbol. **Hold** a letter for accents.
- **Swipe along space** to change between English and Japanese. The keyboard remembers the language of each app.
- **Hold space and slide** to move the cursor. **Slide left from del** to delete whole words.
- **Japanese:** 12 flick keys, or repeated taps, with kanji from Google's open-source Mozc engine. `▼` opens every choice. Space goes through them, and enter takes one.
- **Tabs:** clipboard, shortcuts, units and sums, emoji and kaomoji, notes for CLI Launcher, and a small command line (type `help`).
- **Terminal apps** get a row with esc, ctrl and arrows, and words are never changed there or in code apps.
- **Password managers** show their suggestions in the prompt line.

New words are learned on the phone only, never in password or private boxes. Open the app to see them, forget them, or save a backup.

## Building
Needs the Android SDK and Java 17 or newer.

    ./gradlew :app:testDebugUnitTest :app:assembleDebug

The tests type on the real keyboard at the Flip 7's size, and save pictures to `app/build/shots`.
`tools/` has the scripts that build the word lists and the Mozc engine. `phone/test.py` types on a virtual phone, on GitHub.

## Releasing
Change `VERSION`, add one to `BUILD`, add a heading to `CHANGELOG.md`, then run the Release workflow. It needs the `SIGNING_KEY` secret, which is `tar cz release.jks signing.properties | base64 -w0`. Keep a copy of that key safe, and never commit it: updates only install if they are signed with it.

## Licences
The word list `en.txt` is under CC BY-SA 4.0. Every source is listed in `app/src/main/assets/licences.txt`, which the app shows too.
