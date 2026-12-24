"""Uses Octave on the phone that is connected. field.py <part>. Writes pictures, words and measurements to field-out/."""
import json, os, re, subprocess, sys, time, traceback
import xml.etree.ElementTree as ET
PART = sys.argv[1]; OUT = 'field-out'; os.makedirs(OUT, exist_ok=True)
APP = 'com.ev.octave'; T0 = time.time(); n = [0]
def say(*a): print(f'FIELD {time.time() - T0:6.0f}s', *a, flush=True)
def sh(c, t=60):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, timeout=t, errors='replace').stdout
    except subprocess.TimeoutExpired: return ''
class Node:
    def __init__(s, e, up):
        a = e.attrib; s.text = a.get('text', ''); s.desc = a.get('content-desc', ''); s.cls = a.get('class', '').split('.')[-1]; s.up = up
        s.box = tuple(map(int, re.findall(r'-?\d+', a.get('bounds', '0,0,0,0')))); s.click = a.get('clickable') == 'true'; s.pkg = a.get('package'); s.checked = a.get('checked')
    label = property(lambda s: s.text or s.desc)
def ui():
    for i in range(4):
        x = sh('uiautomator dump /sdcard/u.xml >/dev/null 2>&1; cat /sdcard/u.xml; rm -f /sdcard/u.xml')
        try:
            out = []
            def walk(e, up):
                for c in e:
                    k = Node(c, up); out.append(k); walk(c, k)
            walk(ET.fromstring(x[x.index('<?xml'):]), None); return out
        except Exception: time.sleep(1)
    return []
def words(nodes=None): return [k.label for k in (nodes if nodes is not None else ui()) if k.label and k.pkg == APP]
def shot(name):
    n[0] += 1; f = f'{OUT}/{n[0]:02d}-{name}'
    raw = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout; open('/tmp/s.png', 'wb').write(raw)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', '/tmp/s.png', '-vf', 'scale=540:-2', '-q:v', '6', f + '.jpg'])
    k = ui(); open(f + '.txt', 'w').write('\n'.join(f'{x.box} {x.cls} {x.label}' for x in k if x.label)); w = words(k); say(f'[{name}]', ' | '.join(w)[:900]); return w
def find(p, nodes=None, nth=0):
    r = re.compile(p); hit = [k for k in (nodes if nodes is not None else ui()) if r.search(k.text) or r.search(k.desc)]
    return hit[nth] if len(hit) > nth else None
def at(k): return (k.box[0] + k.box[2]) // 2, (k.box[1] + k.box[3]) // 2
def tap(p, nth=0, scroll=8, wait=1.2, hold=False):
    for i in range(scroll + 1):
        k = find(p, nth=nth)
        if k and k.box[3] > k.box[1]:
            x, y = at(k); sh(f'input swipe {x} {y} {x} {y} 900' if hold else f'input tap {x} {y}'); time.sleep(wait); return True
        if i < scroll: sh('input swipe 360 1150 360 500 250'); time.sleep(.7)
    say('NOT FOUND', p, '|', ' | '.join(words())[:300]); return False
def back(k=1):
    for _ in range(k): sh('input keyevent 4'); time.sleep(.8)
def type_(s): sh("input text '" + s.replace(' ', '%s') + "'"); time.sleep(1.5)
def start(): sh(f'am start -W -n {APP}/.MainActivity'); time.sleep(2)
def home(): sh(f'am force-stop {APP}'); time.sleep(1); start()
def media():
    d = sh('dumpsys media_session'); i = d.find('package=' + APP)
    if i < 0: return {'state': None}
    d = d[i:i + 4000]; g = lambda p: (re.search(p, d) or [None, None])[1]
    return {'state': g(r'state=PlaybackState \{state=(\w+)'), 'at': int(g(r'position=(-?\d+)') or -1), 'song': g(r'description=([^\n]*)'), 'queue': g(r'queueTitle=[^\n]*size=(\d+)'), 'error': g(r'error=([^,\n}]*)')}
def key(k): sh('cmd media_session dispatch ' + k); time.sleep(1.5)
def mem(): m = re.search(r'TOTAL PSS:\s+(\d+)', sh('dumpsys meminfo ' + APP)); return int(m[1]) // 1024 if m else None
def jank(name, f):
    sh(f'dumpsys gfxinfo {APP} reset'); f(); d = sh(f'dumpsys gfxinfo {APP}')
    say(f'SMOOTH {name}:', ', '.join(re.findall(r'(?:Total frames rendered|Janky frames|90th percentile|99th percentile): [^\n]*', d)[:4]))
def fling(k=6, up=True):
    for _ in range(k): sh('input swipe 360 1200 360 300 90' if up else 'input swipe 360 300 360 1200 90'); time.sleep(.5)
def tab(name): tap(f'^{name}$', scroll=0)
def lib(kind): tab('Library'); tap(f'^{kind}$', scroll=0)
def search(q):
    tab('Search'); c = find('^Clear the search$')
    if c: sh('input tap %d %d' % at(c)); time.sleep(.6)
    k = [x for x in ui() if x.cls == 'EditText']
    if k: sh('input tap %d %d' % at(k[0])); time.sleep(.8)
    type_(q); w = shot('search-' + re.sub(r'\W', '_', q)); return w
def install():
    apk = [f for f in os.listdir('apk') if f.endswith('.apk')][0]; say('app', apk)
    subprocess.run(['adb', 'install', '-r', '-g', 'apk/' + apk], check=True, capture_output=True)
    sh(f'pm grant {APP} android.permission.POST_NOTIFICATIONS')
def music(kind):
    d = '/tmp/lib/' + kind; t = time.time(); say(subprocess.run([sys.executable, 'tools/field/gen.py', kind, d], capture_output=True, text=True).stdout.strip())
    for x in os.listdir(d): subprocess.run(['adb', 'push', '-q', f'{d}/{x}', '/sdcard/'], capture_output=True)
    sh('content call --uri content://media --method scan_volume --arg external_primary', 900); say(f'copied and scanned in {time.time() - t:.0f}s')
    say('Android knows', sh("content query --uri content://media/external/audio/media --projection _id --where 'is_music!=0'").count('Row:'), 'music files,', sh('content query --uri content://media/external/audio/media --projection _id').count('Row:'), 'sound files')

def messy():
    music('big'); install(); sh('logcat -c')
    r = sh(f'am start -W -n {APP}/.MainActivity'); say('FIRST OPEN', re.findall(r'(?:Total|Wait)Time: \d+', r)); t = time.time()
    while time.time() - t < 60 and not find('songs on this phone'): time.sleep(.3)
    say(f'songs on Home after {time.time() - t:.1f}s'); shot('home')
    for i in range(3):
        sh(f'am force-stop {APP}'); time.sleep(2); t = time.time(); r = sh(f'am start -W -n {APP}/.MainActivity')
        while time.time() - t < 60 and not find('songs on this phone'): pass
        say('COLD OPEN', re.findall(r'TotalTime: \d+', r), f'songs seen after {time.time() - t:.1f}s (looking takes 2 to 3 s)', 'memory', mem(), 'MB')
    lib('Songs'); shot('songs'); jank('songs list', fling); shot('songs-after-6-flings'); fling(60); shot('songs-after-66-flings')
    lib('Albums'); shot('albums'); jank('albums', fling); shot('albums-later')
    lib('Artists'); shot('artists'); jank('artists', fling)
    lib('Folders'); shot('folders')
    for q in ('drayke', 'beetles', 'paper boats', 'chapter', 'pier', 'overture', 'dune', 'episode', 'ripped', 'night fery', 'art', 'song.mp3', 'untitled'): search(q)
    search('view'); lib('Folders'); tap('^HQ$'); shot('folder-hq'); tap('^Paper Boats$', scroll=20); w = shot('folder-paper-boats'); back(2)
    search('paper boats'); tap('Paper Boats.*Album|^Paper Boats \\(Deluxe'); shot('album-paper-boats'); tap('^Play$', scroll=0); say('plays', media()); back()
    search('the long road'); tap('The Long Road.*Album'); shot('album-long-road'); back()
    search('views from'); tap('Views from Six.*Album'); shot('album-views'); back()
    search('live at the pier'); shot('two-cds')
    search('summer mix'); shot('compilation'); search('drayke'); tap('^View 1, Drayke'); shot('row'); say(media())
    lib('Songs'); tap('^By title$'); shot('order'); back(); lib('Songs'); tap('^Shuffle all$', wait=3); say('shuffle all', media()); t = time.time(); key('next'); say(f'next took {time.time() - t:.1f}s', media()); say('memory', mem(), 'MB')
    tap('Open the player$', scroll=0); shot('player'); tap('^Up next$', scroll=0); shot('up-next'); back(2)
    tap('^Library$', scroll=0); lib('Songs'); tap('^Select songs$', scroll=0); shot('select'); back()
    for i in range(4): search('x' * 1); say('letter')
    say('CRASHES', sh('logcat -d -b crash')[-1500:]); say('SLOW', re.findall(r'(Skipped \d+ frames|Davey![^\n]{0,60})', sh('logcat -d'))[-15:])

def away():
    music('small'); install(); sh('logcat -c'); start(); shot('home')
    say('--- a two hour mix'); search('two hour'); tap('^Two Hour Mix, DJ', wait=3); say(media()); tap('Open the player$', scroll=0); shot('mix-player'); k = [x for x in ui() if x.cls == 'SeekBar'][0]; sh(f'input tap {(k.box[0] + k.box[2]) // 2} {at(k)[1]}'); time.sleep(3); say('tapped the middle of the bar', media()); shot('mix-middle')
    key('play-pause'); say('paused', media()); key('play-pause'); say('again', media()); key('fast-forward'); say('fast forward key', media()); key('rewind'); say('rewind key', media())
    back(); search('anchor'); tap('^Anchor, Marlow', wait=3); say('another song', media()); search('two hour'); tap('Two Hour Mix, DJ', wait=3); say('back to the mix: place kept?', media())
    k = None; tap('Open the player$', scroll=0); k = [x for x in ui() if x.cls == 'SeekBar'][0]; sh(f'input tap {(k.box[0] + k.box[2]) // 2} {at(k)[1]}'); time.sleep(40); say('before the kill', media()); sh('am kill ' + APP); pid = sh('pidof ' + APP).strip(); sh(f'run-as {APP} true'); subprocess.run(['adb', 'root'], capture_output=True); time.sleep(4); sh(f'kill -9 {pid}'); time.sleep(4); say('killed', media()); key('play'); time.sleep(5); say('play on the headphones after that', media()); start(); say('opened again', media()); shot('after-kill')
    say('--- a call'); search('anchor'); tap('Anchor, Marlow', wait=3); say(media()); subprocess.run(['adb', 'emu', 'gsm', 'call', '5551234']); time.sleep(8); say('ringing', media()); subprocess.run(['adb', 'emu', 'gsm', 'accept', '5551234']); time.sleep(8); say('talking', media()); subprocess.run(['adb', 'emu', 'gsm', 'cancel', '5551234']); time.sleep(8); say('hung up', media())
    say('--- an album to its end, screen off'); start(); search('paper boats'); tap('Paper Boats.*Album'); tap('^Play$', scroll=0, wait=2); sh('input keyevent 223'); sh('dumpsys deviceidle force-idle'); seen = []; t = time.time()
    while time.time() - t < 560:
        m = media(); s = (m['song'], m['state'])
        if not seen or seen[-1] != s: seen.append(s); say(m)
        if m['state'] in ('PAUSED', '2') or m['state'] is None: break
        time.sleep(5)
    key('play'); time.sleep(3); say('play after the end', media()); sh('dumpsys deviceidle unforce; input keyevent 224; wm dismiss-keyguard'); shot('after-the-end')
    say('--- broken files'); start(); search('bad'); lib('Folders'); say(words()[:40]); tap('^broken$'); shot('broken')
    say('--- skipping fast'); start(); lib('Songs'); tap('^Shuffle all$', wait=2)
    for i in range(25): sh('cmd media_session dispatch next')
    time.sleep(3); say('after 25 skips', media(), 'memory', mem())
    say('--- widget and notification'); sh('cmd statusbar expand-notifications'); time.sleep(2); shot('notification'); sh('cmd statusbar collapse')
    say('--- a phone that restarts'); say('before', media()); subprocess.run(['adb', 'reboot']); subprocess.run(['adb', 'wait-for-device']); time.sleep(20)
    for i in range(60):
        if sh('getprop sys.boot_completed').strip() == '1': break
        time.sleep(3)
    time.sleep(25); sh('wm dismiss-keyguard; input keyevent 82'); say('after', media()); start(); time.sleep(3); shot('after-restart'); key('play'); say('play', media())
    say('CRASHES', sh('logcat -d -b crash')[-1500:])

def online():
    music('online'); install(); sh(f'appops set {APP} MANAGE_EXTERNAL_STORAGE allow'); sh('logcat -c'); start(); shot('home')
    search('hotel'); tap('^(Hotel California|Eagles).*', nth=1, wait=3); tap('Open the player$', scroll=0); tap('^Lyrics$', scroll=0, wait=12); shot('lyrics-found'); time.sleep(15); shot('lyrics-later'); back(1)
    start(); back(); tab('Home|Listen'); tap('^Settings$', scroll=0); shot('settings'); tap('^Optimize library', scroll=6); shot('optimize'); t = time.time(); tap('^Start$'); last = ''
    while time.time() - t < 900:
        k = words(); s = ' | '.join(k)
        if s != last: say(s[:400]); last = s
        if any(re.match(r'Save |Nothing to change|Try again|Done', x) for x in k): break
        time.sleep(4)
    say(f'searching took {time.time() - t:.0f}s'); shot('found')
    for i in range(9): sh('input swipe 360 1250 360 420 400'); time.sleep(1); shot(f'found-{i}')
    tap('^Save ', scroll=0, wait=15); shot('saved'); time.sleep(20); shot('saved-later'); start(); lib('Songs'); shot('songs-after'); lib('Albums'); shot('albums-after')
    say(sh('ls -R /sdcard/Music')); say('LOG', sh("logcat -d | grep -i octave | grep -v -i 'media_session\\|ActivityTaskManager' | tail -40")); say('CRASHES', sh('logcat -d -b crash')[-1500:])

subprocess.run(['adb', 'wait-for-device']); sh('settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0')
try: globals()[PART]()
except Exception: say('STOPPED', traceback.format_exc()); shot('stopped')
