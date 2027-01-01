# CLI Keyboard

An English and Japanese keyboard for Android that looks like a terminal. It has no permissions, so it can't use the internet.

- **Prompt line:** shows the word you are typing and the rest of it in dim green. `tab` takes it, and space puts in a spelling fix. Backspace straight after a fix puts your word back.
- **Swipe down** on a key for its small symbol. **Hold** a letter for accents.
- **Swipe along space** to change between English and Japanese. The keyboard remembers the language of each app.
- **Hold space and slide** to move the cursor. **Slide left from del** to delete whole words.
- **Japanese:** 12 flick keys, or repeated taps, with kanji from Google's open-source Mozc engine. `▼` opens every choice. Space goes through them, and enter takes one.
- **Furigana:** select or copy text with kanji, and its reading shows in the prompt line. Tap it to copy it. `CLI furigana` in the menu of selected text does the same without the keyboard, with the reading over each kanji. It is a best guess, and names are often wrong.
- **Tabs:** clipboard, shortcuts, units and sums, emoji and kaomoji, notes for CLI Launcher, and a small command line (type `help`).
- **Pictures:** `art` in the emoji tab has pictures made of text and emoji, such as a rabbit holding a sign, a cat or a big OK. A tap types the whole picture, and del straight after takes all of it out. They are in `app/src/main/assets/pictures.txt`: a name, the rows, and a blank line after each.
- **GIFs:** `gif` in the emoji tab shows the GIFs in a folder you choose. A tap sends one, and the top line finds them by file name. Apps that take no GIFs from a keyboard get Android's share menu instead. With CLI GIFs installed, `online` searches for more ([how they talk](gifs.md)).
- **Steel:** in the units or command tab, `310ub40.4 6m` gives the weight, `tap m12` the drill, and `bolt m12` the spanner and hole. Inch threads work too: `tap 1/2 unc`, `tap 10-32`, `bolt 1/2`.
- **Tasks:** in the note tab, `task order plate fri 2pm` makes a task in CLI Launcher.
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
The code of this app is under the [MIT licence](LICENSE.md). Other people's parts keep their own licences, and MIT does not cover them:
- the English word list, `en.txt`, is under CC BY-SA 4.0, and so is any changed version of it that you share
- most of the pictures in `pictures.txt` are well-known ones that people copy and change, mostly with no known maker or licence
- the word pairs, the Australian spelling, the emoji names, the Hack font, the Mozc engine and its dictionary, and Gradle's `gradlew` files

Their licences are in `app/src/main/assets/licences.txt`, which the app shows too, and `gradlew` has its own at the top.
