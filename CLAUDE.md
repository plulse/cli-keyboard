# CLI Keyboard

An English and Japanese Android keyboard in Kotlin, drawn by hand, for the owner's Galaxy Z Flip7 (Android 17, One UI 9). The README says what it does. CLI Launcher (`plulse/cli-launcher`), CLI Desktop (`plulse/cli-desktop`), CLI Dictionary (`plulse/cli-dictionary`), CLI GIFs (`plulse/cli-gifs`) and CLI Touch (`plulse/cli-touch`) are its siblings, all built in one project, with separate threads for each app.

## The same in all six apps

CLI Launcher, CLI Desktop, CLI Keyboard, CLI Dictionary, CLI GIFs and CLI Touch carry this part word for word. Change it in `plulse/cli-launcher` first, then start a thread for each of the other five apps to copy it.

- **Pushing:** finished, tested commits go to `main` without asking. Push once per finished update, not after each step, and to one branch at a time, so that GitHub doesn't test the same code twice. Try things out on a separate branch. No pull requests unless asked, and never rewrite history or move a tag without asking.
- **Versions:** up 0.1 for features, 0.0.1 for fixes. Nothing else.
- **Testing:** GitHub tests every push that changes more than text. Each change is tested once: a release uses the pass that same code already has, on any branch, and only runs what is missing. Run the tests a change needs here before pushing, a new test alone before the rest, and look at pictures of any screen that changed. Slow tests that only matter to a release run before a release.
- **When a test fails on GitHub:** read the full log and any crash log before changing anything, and have the test print them if it doesn't. If the cause is still not clear, try several fixes at once on a separate branch, instead of one after another.
- **Virtual phone:** Android's emulator 37.3 crashes when an app is left, as Android saves a picture of it. It isn't the app's fault. So a phone test first makes a small helper app the phone's owner (`dpm set-device-owner`), which forbids those pictures with `setScreenCaptureDisabled`. `phone/pebble` and `install` in `phone/test.py` in `plulse/cli-launcher` show how. A phone test without that leaves the app last, after everything else is checked.
- **Releasing:** only when the owner says so, such as "release 1.15.0". Yes to a feature or a plan is not yes to a release. GitHub builds, signs, checks and publishes. Then download the published file, check its version, key and permissions, and only then say it can be installed.
- **After each release:** once it is checked, review it in the same reply: what was done, how it was done, how long each part took, what went wrong or was done twice, and what would make the next one quicker or better. Measure from the run times, commits and the thread's record, and say what is an estimate. Keep it to about a page, with at most three improvements, best first, and what each would save. Say so if there are none. Don't make them until the owner picks. If one would help the other apps, start a thread for each of them once it is picked.
- **Waiting:** wait to be told when a run is finished instead of checking again and again, because each check rereads the whole conversation. If nothing will tell you, set one check-in for just after the run should end. The usual times are under Building and testing, Tests or Releasing below.
- **Replies:** tag important claims 🟢 **[Certain]** with hard evidence, 🟡 **[Likely]** for a strong inference, 🔴 **[Guessing]** when filling a gap. Use APA references for outside sources. Point out better options. Any length is fine, but don't repeat things at the end. Say plainly what was not tested, and what the owner has to try.
- **Public repository:** never commit signing keys, real names, email addresses or real notes. Test data is made up.
- **Keys:** the signing key stays the same for good, or installed copies can't update.
- **Threads:** work happens in threads of the **CLI apps** project. Start a new thread for each app and batch of work, named after it, such as "Launcher 1.16: checklists on PC".
- **New app:** at the start, ask the owner for all of its setup in one list: the repository, the Claude app's access to it as a step of its own, the signing key as a secret, and any website the building needs. As soon as the repository exists, check that it can be pushed to, and say so straight away if it can't. Build what doesn't need them meanwhile.
- **Shared tables:** when numbers in `answers/` in `plulse/cli-launcher` are new or change, the owner checks them before the other apps start to copy them.
- **Shared notes file:** its rules are in `notes-format/` in `plulse/cli-launcher`. Change them there first.

## Always

- **Privacy:** a keyboard sees everything typed. No permissions, so no internet. Learn nothing in password or private boxes. Learned words stay on the phone.
- Never commit `release.jks`, `signing.properties` or the `SIGNING_KEY` text.
- `BUILD` goes up by one for every version, and never down.
- **Look:** black and green, the Hack font, and every key separate. For a change in looks, show pictures of a few options first.

## Building and testing

Needs JDK 17 or newer and Android SDK 36, with `ANDROID_HOME` set.

- All tests: `./gradlew :app:testDebugUnitTest` (about a minute). One: add `--tests '*TypingTest'`. If the Robolectric download is blocked, add `-ProbolectricRepo=https://maven-central.storage-download.googleapis.com/maven2`.
- `TypingTest` types on the real keyboard and saves pictures to `app/build/shots`.
- For a change to Japanese, run `tools/engine.sh` once (about half a minute, 650 MB to download). After that `EngineTest` runs the real kanji engine here, and it is skipped where the script hasn't run. It uses `phone/lib`, so the phone's own copy is still only tested by use.
- Every push that changes more than text is tested on GitHub (`test.yml`, 3 to 5 minutes, so check in after 5), also on a virtual phone with Android 17 (`phone/test.py`). That one covers real touches, kanji, furigana, password suggestions and GIFs. The helper owns the phone and forbids pictures of apps, which keeps emulator 37.3 from crashing when one is left. Its pictures are kept with the run as `phone-pictures`, with small copies in the log: save the log and run `python3 phone/pictures.py read <log> <folder>`. It needs hardware acceleration, which GitHub's machines have and the cloud sessions don't.
- To retry only some parts of the phone test, commit with `[skip ci]` at the end of the first line so that the push isn't tested, push to a branch, then `gh api -X POST repos/plulse/cli-keyboard/actions/workflows/test.yml/dispatches -f ref=<branch> -f 'inputs[parts]=online folder'` (about 3.5 minutes, so check in after 4). The parts are in `PARTS` in `phone/test.py`: english, japanese, tabs, furigana, passwords, menu, online, folder, settings. Parts that another one needs are added. It never counts for a release. Put the finished work in a commit without `[skip ci]`, so that `main` gets the whole test.
- `phone/helper` is a login page and a pretend password manager, `phone/gifs` pretends to be CLI GIFs, and `phone/lib` is the Mozc engine for the virtual phone. None of them is in a release.
- What only the real phone shows: Samsung's own keyboard buttons, the fold, the front screen, how typing feels, and real password managers.

## Releasing

1. Set `VERSION` and `BUILD`, and add a heading at the top of `CHANGELOG.md`. The text under it becomes the release notes.
2. Push `main`. Its Test has to have passed or still be running (`tools/tested.sh` says which).
3. Run the Release workflow on `main`. It takes about 2.5 minutes if the code has already passed, so check in after 3. It builds while it waits for a test that is still running, or tests the code itself if nothing has, which takes up to 6, and publishes only if the tests pass. It signs with the `SIGNING_KEY` secret, checks the version, the key and that there are no permissions, and publishes.

## Where things are

In `app/src/main/java/local/clikeyboard/`:
- `Keyboard.kt` is the service, `Face.kt` draws the keys and reads touches, and `Layout.kt` has the keys.
- `Furigana.kt` shares a reading out over its kanji, and `Reader.kt` is `CLI furigana` in the text menu.
- `Sums.kt` and `Steel.kt` come from CLI Launcher. `answers/` is a copy too: what they must answer, tested by `AnswersTest`. Change those there first, copy them here, and name the commit in `answers/SOURCE.md`.
- `Words.kt` is English autocorrect. `Kana.kt` is Japanese without a dictionary, and `Mozc.kt` talks to the kanji engine.
- `Gifs.kt` reads the GIF folder and hands out copies, and `Fetch.kt` asks Android for the folder and CLI GIFs for a GIF. `gifs.md` is how the two apps talk: change it first.
- `Store.kt` holds everything remembered, and `Settings.kt` is the app's page.

`MozcJni.kt` must keep its package name, because the engine looks for it. Android draws its own buttons over the bottom 48 dp of every keyboard, so nothing can go there.
