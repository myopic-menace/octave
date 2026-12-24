"""Uses Octave on the phone that is connected. field.py <part>. Writes pictures, words and measurements to field-out/."""
import json, os, re, socket, subprocess, sys, time, traceback
PART = sys.argv[1]; OUT = 'field-out'; os.makedirs(OUT, exist_ok=True)
APP = 'com.ev.octave'; T0 = time.time(); n = [0]
def say(*a): print(f'FIELD {time.time() - T0:6.0f}s', *(re.sub(r'\n+', ' / ', str(x)) for x in a), flush=True)
def sh(c, t=60):
    try: return subprocess.run(['adb', 'shell', c], capture_output=True, text=True, timeout=t, errors='replace').stdout
    except subprocess.TimeoutExpired: return ''
class Node:
    def __init__(s, a): s.text, s.desc, c, s.pkg = a[:4]; s.cls = c.split('.')[-1]; s.box = tuple(a[4:8])
    label = property(lambda s: s.text or s.desc)
def ui():
    for i in range(5):
        try:
            with socket.create_connection(('127.0.0.1', 7007), 15) as c:
                b = b''
                while True:
                    x = c.recv(1 << 16)
                    if not x: break
                    b += x
            k = [Node(a) for a in json.loads(b)]
            if k: return k
        except Exception: pass
        time.sleep(1.5)
        if i == 2: eyes()
    say('CAN NOT SEE'); return []
def eyes():
    subprocess.Popen('adb shell am instrument -w field.eyes/.Eyes >/dev/null 2>&1', shell=True); time.sleep(3); subprocess.run(['adb', 'forward', 'tcp:7007', 'localabstract:eyes'], capture_output=True)
def words(nodes=None): return [k.label for k in (nodes if nodes is not None else ui()) if k.label and k.pkg == APP]
def shot(name):
    n[0] += 1; f = f'{OUT}/{n[0]:02d}-{name}'
    raw = subprocess.run(['adb', 'exec-out', 'screencap', '-p'], capture_output=True, timeout=60).stdout; open('/tmp/s.png', 'wb').write(raw)
    subprocess.run(['ffmpeg', '-v', 'error', '-y', '-i', '/tmp/s.png', '-vf', 'scale=540:-2', '-q:v', '6', f + '.jpg'])
    k = ui(); open(f + '.txt', 'w').write('\n'.join(f'{x.box} {x.cls} {x.label}' for x in k if x.label)); w = words(k); say(f'[{name}]', ' | '.join(w)[:900]); return w
def find(p, nodes=None, nth=0):
    r = re.compile(p, re.I); hit = [k for k in (nodes if nodes is not None else ui()) if r.search(k.text) or r.search(k.desc)]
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
def tab(name):
    # the bar at the bottom comes last; a heading can have the same word
    k = [x for x in ui() if re.search(f'^({name})$', x.label) and x.pkg == APP]
    if k: sh('input tap %d %d' % at(k[-1])); time.sleep(1.2)
    else: say('NO TAB', name)
def lib(kind):
    tab('Library')
    for i in range(20):  # it glides back to the top
        if find(f'^{kind}$'): break
        time.sleep(.5)
    if i: say(f'the kinds were back after {i / 2:.1f}s or more')
    tap(f'^{kind}$', scroll=0)
def keys():
    # the keyboard hides the tabs; Back only puts it away while it is up
    if 'mInputShown=true' in sh('dumpsys input_method'): back()
def search(q):
    keys(); tab('Search'); c = find('^Clear the search$')
    if c: sh('input tap %d %d' % at(c)); time.sleep(.6)
    k = [x for x in ui() if x.cls == 'EditText']
    if k: sh('input tap %d %d' % at(k[0])); time.sleep(.8)
    type_(q); keys(); return shot('search-' + re.sub(r'\W', '_', q))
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
        say('COLD OPEN', re.findall(r'TotalTime: \d+', r), f'songs seen after {time.time() - t:.1f}s', 'memory', mem(), 'MB')
    lib('Songs'); shot('songs'); jank('songs list', fling); shot('songs-after-6-flings'); fling(60); shot('songs-after-66-flings')
    lib('Albums'); shot('albums'); jank('albums', fling); shot('albums-later')
    lib('Artists'); shot('artists'); jank('artists', fling)
    lib('Folders'); shot('folders')
    for q in ('drayke', 'beetles', 'paper boats', 'chapter', 'pier', 'overture', 'dune', 'episode', 'ripped', 'night fery', 'art', 'song.mp3', 'untitled'): search(q)
    search('view'); lib('Folders'); tap('^HQ$', scroll=60); shot('folder-hq'); tap('^Paper Boats$', scroll=60); shot('folder-paper-boats'); start(); home()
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
        if any(re.match(r'Save |Nothing to change|Try again|Done|\\d+ songs? gets? better', x, re.I) for x in k): break
        time.sleep(4)
    say(f'searching took {time.time() - t:.0f}s'); shot('found')
    for i in range(9): sh('input swipe 360 1250 360 420 400'); time.sleep(1); shot(f'found-{i}')
    tap('^Save ', scroll=0, wait=15); shot('saved'); time.sleep(20); shot('saved-later'); start(); lib('Songs'); shot('songs-after'); lib('Albums'); shot('albums-after')
    say(sh('ls -R /sdcard/Music')); say('LOG', sh("logcat -d | grep ' Octave ' | cut -c1-260 | tail -80")); say('CRASHES', sh('logcat -d -b crash')[-1500:])

def names():
    music('names'); install(); sh(f'appops set {APP} MANAGE_EXTERNAL_STORAGE allow'); start(); shot('home'); lib('Albums'); shot('albums-before'); say(sh('find /sdcard/Music -type f'))
    tab('Home|Listen'); tap('^Settings$', scroll=0); tap('^Optimize library', scroll=6); shot('optimize')
    for x in ('Artwork', 'Details', 'Lyrics'): tap(f'^{x}', scroll=0, wait=.6)
    shot('only-names'); tap('^Start$', wait=8); shot('found')
    for i in range(6): sh('input swipe 360 1250 360 420 400'); time.sleep(1); shot(f'found-{i}')
    tap('^Save ', scroll=0, wait=6); shot('asked'); time.sleep(8); shot('saved'); say(sh('find /sdcard/Music -type f'))
    start(); lib('Albums'); shot('albums-after'); tap('^Greatest Hits', wait=2); shot('greatest-hits'); start(); lib('Folders'); shot('folders-after'); lib('Songs'); shot('songs-after')

def people():
    """Someone new who says no first, an empty phone, music that arrives while the app is open, then a busy evening."""
    apk = [f for f in os.listdir('apk') if f.endswith('.apk')][0]; subprocess.run(['adb', 'install', '-r', 'apk/' + apk], check=True, capture_output=True); sh('logcat -c'); start(); shot('first-sight')
    say([(k.label, k.pkg) for k in ui() if k.label]); no = lambda: next((k for k in ui() if re.match("Don.t allow", k.text)), None)
    for i in range(4):
        k = no()
        if k: sh('input tap %d %d' % at(k)); time.sleep(2); shot('said-no'); continue
        k = find('^(Allow|Let Octave|Give|Continue|Choose|Find my music|Open settings)')
        if k: say('taps', k.label); sh('input tap %d %d' % at(k)); time.sleep(2); shot('asked-again'); say([(k.label, k.pkg) for k in ui() if k.label][:12])
    sh(f'pm grant {APP} android.permission.READ_MEDIA_AUDIO; pm grant {APP} android.permission.POST_NOTIFICATIONS'); start(); shot('empty-phone')
    for t in ('Search', 'Library'): tab(t); shot('empty-' + t)
    music('small'); time.sleep(5); say('music arrived while open'); shot('library-now'); tab('Home|Listen'); shot('home-now')
    say('--- a playlist for the evening'); search('hour'); tap('^More for|^More options|^Options', scroll=0); shot('song-menu'); tap('playlist', scroll=3); shot('to-playlist'); tap('New playlist', scroll=2); shot('new-playlist'); type_('Evening'); shot('named'); tap('^(Save|Create|Add|Done|OK)', scroll=0); shot('made'); back()
    start(); lib('Playlists'); shot('playlists'); tap('^Evening'); shot('evening')
    say('--- one tap mistakes'); start(); search('zero'); tap('^Zero Hour, Marlow', wait=3); say(media()); search('morning'); tap('^Morning Bell, Marlow', wait=3); say('a tap while a song plays', media()); key('previous'); say('previous', media())
    say('--- on its side, large words'); tap('Open the player$', scroll=0); sh('settings put system accelerometer_rotation 0; settings put system user_rotation 1'); time.sleep(3); shot('player-sideways'); tap('^Lyrics$', scroll=0); shot('lyrics-sideways'); back(); sh('settings put system user_rotation 0; settings put system font_scale 2.0'); time.sleep(3); shot('player-huge-words'); back(); shot('home-huge-words'); sh('settings put system font_scale 1.0'); time.sleep(2)
    say('--- sleep timer'); tap('Open the player$', scroll=0); tap('Sleep', scroll=0); shot('sleep'); back(2)
    say('--- two weeks later'); say('before', media()); sh(f'am force-stop {APP}'); sh('settings put global auto_time 0'); subprocess.run(['adb', 'root'], capture_output=True); time.sleep(4); sh('date $(date -d @$(( $(date +%s) + 1209600 )) +%m%d%H%M%Y.%S)'); say(sh('date').strip()); start(); shot('two-weeks-later'); key('play'); say('play', media())
    say('CRASHES', sh('logcat -d -b crash')[-1500:])

def new():
    """What 0.20 brings."""
    music('small'); install(); sh('logcat -c'); start(); shot('home')
    say('--- a queue by hand, then a slip')
    search('hour'); tap('^Zero Hour, Marlow', wait=3); say('from search', media())
    for q in ('anchor', 'undertow'): search(q); tap('^More for ', scroll=0); tap('^Add to the queue$'); say(media())
    search('drayke'); tap('^View 1, Drayke', wait=1); shot('slip'); say('slip', media()); tap('^Undo$', scroll=0, wait=2); shot('undone'); say('undone', media()); tap('Open the player$', scroll=0); tap('^Up next$', scroll=0); shot('up-next'); home()
    say('--- a long mix'); search('two hour'); tap('^Two Hour Mix, DJ', wait=3); tap('Open the player$', scroll=0); k = [x for x in ui() if x.cls == 'SeekBar'][0]; sh(f'input tap {(k.box[0] + k.box[2]) // 2} {at(k)[1]}'); time.sleep(20); say('at the middle', media())
    back(); search('anchor'); tap('^Anchor, Marlow', wait=4); say(media()); search('two hour'); tap('Two Hour Mix, DJ', wait=4); say('back in the mix', media()); shot('mix-again')
    for x in ('fast-forward', 'rewind'): key(x); say(x, media())
    say('--- held icon')
    for x in ('search', 'favorites', 'shuffle'): sh(f'am force-stop {APP}'); time.sleep(1); sh(f'am start -W -n {APP}/.MainActivity -a com.ev.octave.open.{x}'); time.sleep(4); shot('icon-' + x); say(x, media())
    say('--- skipping fast'); home(); lib('Songs'); tap('^Shuffle all$', wait=3); say(media())
    for i in range(25): sh('cmd media_session dispatch next')
    time.sleep(3); say('after 25 skips', media()); shot('after-skips')
    say('--- behind the clock'); fling(2); time.sleep(1); shot('songs-scrolled'); lib('Albums'); fling(1); time.sleep(1); shot('albums-scrolled'); lib('Folders'); shot('folders'); tap('^HQ$'); shot('hq'); tap('^Paper Boats$'); shot('folder-paper-boats'); tap('^Play$', scroll=0, wait=3); say('folder plays', media()); home()
    lib('Albums'); shot('albums'); search('the long road'); tap('The Long Road.*Album'); shot('chapters'); home(); search('live at the pier'); tap('Live at the Pier.*Album'); shot('two-cds'); home()
    say('--- a whole album to a playlist, all at once'); search('paper boats'); tap('Paper Boats.*Album'); tap('^Select', scroll=0); shot('select'); tap('^All', scroll=0); shot('all'); home()
    say('--- notification'); search('anchor'); tap('^Anchor, Marlow', wait=3); sh('cmd statusbar expand-notifications'); time.sleep(3); shot('notification'); say([k.label for k in ui() if k.label][:40]); sh('cmd statusbar collapse')
    say('--- the end, then play'); sh('cmd media_session volume --stream 3 --set 1'); home(); search('concept'); tap('Concept.*Album'); say(words()[:30])
    say('--- a playlist, one song out, undo'); home(); search('paper boats'); tap('Paper Boats.*Album'); tap('^Select', scroll=0); tap('^All', scroll=0); tap('^Playlist$', scroll=0); tap('New playlist', scroll=1); type_('Road'); tap('^(Save|Create)$', scroll=0); shot('made'); home(); lib('Playlists'); tap('^Road'); shot('road')
    tap('^More for Yellow', scroll=0); shot('row-menu'); tap('(Take|Remove).*(playlist|out)', scroll=2); shot('taken-out'); tap('^Undo$', scroll=0); shot('back-in')
    say('CRASHES', sh('logcat -d -b crash')[-1500:])

subprocess.run(['adb', 'wait-for-device']); eyes(); sh('settings put global animator_duration_scale 0; settings put global transition_animation_scale 0; settings put global window_animation_scale 0')
try: globals()[PART]()
except Exception: say('STOPPED', traceback.format_exc()); shot('stopped')
