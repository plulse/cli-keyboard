#!/usr/bin/env python3
"""Types on a virtual phone the way a person would:  python3 phone/test.py <keyboard apk> <helper apk> <gifs apk> [only these parts, such as: online folder]
It covers what the other tests can't, because it needs a real Android: real touches, the Mozc engine and
suggestions from a password manager, and GIFs handed from app to app. The helper app is a login page and a pretend password manager, and the third app pretends to be CLI GIFs.
Pictures go to phone/shots. Everything on the phone is made up."""
import os, re, subprocess, sys, time
import xml.etree.ElementTree as ET
from pathlib import Path

APP, HELPER = 'local.clikeyboard', 'local.clikeyboard.helper'
ADB = os.path.join(os.environ['ANDROID_HOME'], 'platform-tools', 'adb')
SHOTS = Path(__file__).parent / 'shots'
# Where things are, from the bottom up: Android's own buttons (48 dp), the tabs, a gap, four rows and the top line.
STRIP = 126; TOP = 2520 - STRIP - 96 - 8 - 4 * 135; LINE = TOP - 54

def adb(*a, ok=True):
    r = subprocess.run([ADB, *a], capture_output=True, text=True, timeout=120)
    if ok and r.returncode: raise AssertionError(f'{a}: {r.stdout}{r.stderr}')
    return r.stdout
def sh(c, ok=True): return adb('shell', c, ok=ok)

def screen():
    """Everything in the app on the screen, as (text, x, y). The keyboard draws itself, so it isn't in here."""
    for _ in range(5):
        x = adb('exec-out', 'uiautomator dump /dev/tty', ok=False)
        if '</hierarchy>' in x: break
        time.sleep(1)
    else: return []
    out = []
    for n in ET.fromstring(x[x.index('<?xml'):x.index('</hierarchy>') + 12]).iter('node'):
        a, b, c, d = map(int, re.findall(r'-?\d+', n.get('bounds')))
        for t in {n.get('text'), n.get('hint')}:
            if t: out.append((t, (a + c) // 2, (b + d) // 2))
    return out
def see(t, seconds=20, whole=False):
    end = time.time() + seconds
    while True:
        now = screen()
        for n in now:
            if t.lower() == n[0].lower() if whole else t.lower() in n[0].lower(): return n
        if time.time() > end: raise AssertionError(f'"{t}" was not shown. On the screen: {[n[0] for n in now]}')
        time.sleep(1)
def tap(x, y): sh(f'input tap {x} {y}'); time.sleep(.3)
def shot(name):
    SHOTS.mkdir(exist_ok=True)
    # From outside the phone, because its own screencap crashes on emulator 37.3.
    adb('emu', 'screenrecord', 'screenshot', str((SHOTS / f'{name}.png').absolute()), ok=False)
def shown():
    """Waits for the keyboard, and checks that it is where this test expects it."""
    end = time.time() + 30; want = f'[0,{LINE - 54}]'
    while True:
        at = re.findall(r'type=ime\b.*?frame=(\[\d+,\d+\])\[\d+,\d+\] visible=true', sh('dumpsys window', ok=False))
        if want in at: break
        if time.time() > end: raise AssertionError(f'the keyboard should start at {want}, but is at {sorted(set(at))}. ' + sh('dumpsys window | grep -E "type=ime|type=navigationBars" | sort | uniq -c | head -8; dumpsys input_method | grep -E "mInputShown|mCurMethodId|mShowRequested" | head', ok=False))
        time.sleep(1)
    time.sleep(2)

def row(n): return TOP + n * 135 + 67
def letters(s):
    for c in s:
        if c == ' ': tap(480, row(3)); continue
        n, r = next((i, r) for i, r in enumerate(['qwertyuiop', "asdfghjkl'", ' zxcvbnm']) if c in r)
        tap(54 + 108 * r.index(c), row(n))
def kana(column, line, dx=0, dy=0):
    x, y = 108 + 216 * column, row(line)
    sh(f'input swipe {x} {y} {x + dx} {y + dy} 120' if dx or dy else f'input tap {x} {y}'); time.sleep(.3)
def language(): sh(f'input swipe 350 {row(3)} 620 {row(3)} 150'); time.sleep(1)

def install(*apks):
    """install it and choose it"""
    for a in apks: adb('install', '-r', a)
    # Emulator 37.3 crashes when an app is left, as Android saves a picture of it. The helper, as the phone's owner, forbids that.
    sh(f'dpm set-device-owner {HELPER}/.Owner'); time.sleep(3); assert HELPER in sh('dpm list-owners')
    # Android hides on-screen keyboards while a real one is connected, and a virtual phone has one.
    sh('settings put secure show_ime_with_hard_keyboard 1; settings put system screen_off_timeout 600000; settings put secure immersive_mode_confirmations confirmed')
    sh(f'ime enable {APP}/.Keyboard; ime set {APP}/.Keyboard; settings put secure autofill_service {HELPER}/.Fill')
    assert APP in sh('settings get secure default_input_method'); assert HELPER in sh('settings get secure autofill_service')
    sh(f'am start -n {HELPER}/.Login'); see('plain box')

def english():
    """a typing mistake is fixed"""
    _, x, y = see('plain box'); tap(x, y); shown(); letters('helko '); shot('english'); see('Hello ')

def japanese():
    """kana becomes kanji"""
    # The engine unpacks its dictionary the first time.
    time.sleep(10); language(); kana(2, 0, dx=-90); kana(2, 2, dy=90); kana(1, 3); kana(1, 0, dy=-90); shot('kana'); see('きょう')
    tap(972, row(2)); see('今日'); shot('kanji'); tap(972, row(3)); see('Hello 今日'); shot('japanese'); language()

def tabs():
    """the tabs can be tapped above Android's own buttons"""
    y = 2520 - STRIP - 48
    tap(1080 * 3.5 // 7, y); time.sleep(1); shot('emoji'); tap(140, row(0) + 60); time.sleep(1)
    now = see('Hello 今日')[0]; assert now.strip() != 'Hello 今日', f'no emoji went in: {now}'
    # The "art" button, the first picture, and del to take all of it out again.
    before = now; tap(270, row(3)); time.sleep(1); shot('art'); tap(135, row(0) + 60); time.sleep(1); shot('picture')
    now = see('Hello 今日')[0]; assert 'THANKS' in now and now.startswith(before), f'no picture went in: {now}'
    tap(756, row(3)); time.sleep(1); now = see('Hello 今日')[0]; assert now == before, f'del left some of the picture: {now}'
    tap(77, y)

def furigana():
    """selected kanji shows its reading, and a tap copies it"""
    _, x, y = see('Hello 今日'); tap(x, y); shown(); sh('input keycombination 113 29'); time.sleep(3); shot('furigana')
    tap(900, LINE); time.sleep(1); sh('input keyevent 279'); see('Hello きょう')
    # Android's own note about what was copied has to go before the next test.
    time.sleep(7)

def menu():
    """CLI furigana in the text menu"""
    sh(f"am start -a android.intent.action.PROCESS_TEXT -t text/plain -n {APP}/.Reader --es android.intent.extra.PROCESS_TEXT '取り扱い説明書'")
    see('とりあつかいせつめいしょ'); shot('menu'); _, x, y = see('[ close ]'); tap(x, y); see('plain box')

def passwords():
    """a password manager's suggestion can be seen and tapped"""
    _, x, y = see('user box'); tap(x, y); shown(); time.sleep(3); shot('passwords')
    asked = sh('logcat -d -s KeyboardTest', ok=False); assert 'the keyboard asked' in asked, f'the password manager says: {asked}'
    tap(110, LINE); see('got: test-user / test-pass', 10); shot('filled')

GIF = (1080 * 9 // 14, 2520 - STRIP - 48)
def gif_page(box):
    """Opens the gif tab for a box."""
    _, x, y = see(box); tap(x, y); shown(); tap(*GIF); time.sleep(1)

def online():
    """a GIF from CLI GIFs goes into a box that takes GIFs, and to the share menu from one that doesn't"""
    gif_page('gif box'); shot('gif-no-folder')
    tap(135, row(3)); _, x, y = see(f'pick for {APP}'); tap(x, y); see('gif 1: image/gif 43'); shown(); shot('gif-online')
    gif_page('plain box'); tap(135, row(3)); _, x, y = see(f'pick for {APP}'); tap(x, y); time.sleep(4); shot('gif-share-menu')
    now = sh('dumpsys activity activities | grep -i resumed', ok=False); assert 'Chooser' in now, f'the share menu did not open: {now}'
    sh('input keyevent 4'); see('gif 1')

def many(rounds=22):
    """many GIFs, one after another"""
    bad = 0
    for i in range(rounds):
        sh('logcat -c', ok=False)
        try: gif_page('gif '); tap(135, row(3)); _, x, y = see(f'pick for {APP}'); time.sleep(1); tap(x, y); time.sleep(6)
        except Exception as e: print('round', i, 'broke', str(e)[:300])
        log = sh('logcat -d -v time -s TRY:I', ok=False); n = log.count('box given')
        ok = n == 1 and 'Chooser' not in sh('dumpsys activity activities | grep -i resumed', ok=False)
        print('round', i, 'ok' if ok else f'BAD given {n}', re.findall(r'attempt.*?ms', log), flush=True)
        if not ok or i == 0:
            bad += not ok; print(log, flush=True)
            print(sh("logcat -d -v time | grep -E 'RemoteInputConnection|InputConnection|InputMethodManager|Skipped|START u0|ANR' | cut -c1-260 | tail -30", ok=False), flush=True)
    print(bad, 'bad of', rounds, flush=True)
def busy():
    """many GIFs on a busy phone"""
    sh('for i in 1 2 3 4 5 6 7 8 9 10; do (yes > /dev/null 2>&1 &) ; done', ok=False); many(14)

def folder():
    """a folder is chosen, and a GIF from it is sent"""
    one = Path(__file__).parent.parent / 'app/src/test/resources/gifs/happy ball.gif'
    sh('mkdir -p /sdcard/Pictures/GIFs'); adb('push', str(one), '/sdcard/Pictures/GIFs/happy ball.gif')
    # The box is called "gif box", or "gif 1" and so on once it was given one.
    gif_page('gif ')
    # Android's own folder picker, which opens in Pictures.
    tap(400, row(0)); _, x, y = see('GIFs', whole=True); tap(x, y); time.sleep(2); shot('gif-choosing')
    _, x, y = see('use this folder'); tap(x, y); _, x, y = see('allow', whole=True); tap(x, y)
    see('gif '); shown(); time.sleep(2); shot('gifs')
    tap(180, row(0) + 60); see(f'image/gif {one.stat().st_size}'); shot('gif-sent')

def settings():
    """the app's own page opens"""
    sh(f'am start -n {APP}/.Settings'); see('CLI Keyboard is on'); shot('settings')

PARTS = [english, japanese, tabs, furigana, passwords, menu, online, many, busy, folder, settings]
# These start from the text that another part typed.
NEEDS = {japanese: [english], tabs: [english, japanese], furigana: [english, japanese]}

def main(*args):
    apks, names = args[:3], args[3:]
    wrong = set(names) - {f.__name__ for f in PARTS}
    if wrong: sys.exit(f'There is no part called {", ".join(sorted(wrong))}. The parts are: {" ".join(f.__name__ for f in PARTS)}')
    chosen = [f for f in PARTS if not names or f.__name__ in names]
    parts = [f for f in PARTS if f in chosen or any(f in NEEDS.get(c, []) for c in chosen)]
    if names: print('Only', *(f.__name__ for f in parts), flush=True)
    failed = []
    for f in [lambda: install(*apks), *parts]:
        name = f.__doc__ or install.__doc__; start = time.time()
        try: f(); print(f'[x] {name}, {time.time() - start:.0f} s', flush=True)
        except Exception as e:
            failed.append(name); shot(f'failed-{len(failed)}'); print(f'[ ] {name}\n    {str(e)[:1500]}', flush=True)
            if f.__doc__ is None: break
    crash = sh(f'logcat -b crash -d | grep -A12 {APP}', ok=False)
    if crash: failed.append('no crashes'); print(crash[:4000])
    if failed:
        print('--- native crashes'); print(sh('logcat -b crash -d | grep -E " F (DEBUG|libc) " | head -60; logcat -b main,system -d | grep -iE "TaskSnapshot|has terminated|surfaceflinger.*(died|exit|killed)" | tail -25', ok=False)[:14000])
        print('--- crashes'); print(sh('logcat -b crash -d | tail -45', ok=False)[-12000:])
        print('--- system'); print(sh('logcat -b system,main -d | grep -E "FATAL EXCEPTION IN SYSTEM|WATCHDOG|GOODBYE|Fatal signal|Exit zygote|KeyboardTest|CLIKeyboard|InlineSugg|AutofillInline" | grep -v adbd | tail -60', ok=False)[-12000:])
        sys.exit(f'{len(failed)} did not work.')
    print('Those parts work.' if names else 'All of it works.', 'Pictures:', *(f'{f.name} {f.stat().st_size // 1024} KB' for f in sorted(SHOTS.glob('*.png'))))

if __name__ == '__main__': main(*sys.argv[1:])
