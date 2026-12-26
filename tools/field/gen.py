"""Makes an untidy music collection. gen.py <big|small|online|names|beats> <folder>"""
import os, random, subprocess, sys, shutil
from mutagen.id3 import ID3, TIT2, TPE1, TPE2, TALB, TRCK, TPOS, TDRC, APIC
from mutagen.flac import FLAC
from mutagen.mp4 import MP4
from mutagen.oggopus import OggOpus
kind, out = sys.argv[1:3]
R = random.Random(7)
T = '/tmp/base'; os.makedirs(T, exist_ok=True)
def ff(*a): subprocess.run(['ffmpeg', '-v', 'error', '-y', *map(str, a)], check=True)
def tone(name, sec, hz, *codec):
    p = f'{T}/{name}'
    if not os.path.exists(p): ff('-f', 'lavfi', '-i', f'sine=frequency={hz}:sample_rate=16000:duration={sec}', '-map_metadata', -1, *codec, p)
    return p
MP3 = ('-ac', 1, '-c:a', 'libmp3lame', '-b:a', '16k')
base = [tone(f'b{i}.mp3', 42 + 7 * i, 200 + 40 * i, *MP3) for i in range(6)]
flac = tone('f.flac', 50, 300, '-ac', 1); m4a = tone('m.m4a', 55, 350, '-ac', 1, '-c:a', 'aac', '-b:a', '16k'); opus = tone('o.opus', 48, 400, '-ac', 1, '-ar', 48000, '-c:a', 'libopus', '-b:a', '8k')
def pic(i):
    p = f'{T}/c{i}.jpg'
    if not os.path.exists(p): ff('-f', 'lavfi', '-i', f'color=c=0x{R.randrange(1 << 24):06x}:s=300x300', '-frames:v', 1, p)
    return open(p, 'rb').read()
pics = [pic(i) for i in range(40)]
n = 0
def put(path, title=None, artist=None, album=None, aa=None, no=None, disc=None, year=None, art=None, src=None):
    global n
    p = os.path.join(out, path); os.makedirs(os.path.dirname(p), exist_ok=True)
    e = p.rsplit('.', 1)[-1].lower()
    shutil.copyfile(src or {'flac': flac, 'm4a': m4a, 'opus': opus}.get(e) or base[n % 6], p); n += 1
    if e == 'mp3':
        t = ID3()
        for c, v in ((TIT2, title), (TPE1, artist), (TPE2, aa), (TALB, album), (TRCK, no), (TPOS, disc), (TDRC, year)):
            if v is not None: t.add(c(encoding=3, text=str(v)))
        if art is not None: t.add(APIC(encoding=3, mime='image/jpeg', type=3, desc='', data=pics[art % 40]))
        if len(t): t.save(p)
    elif e in ('flac', 'opus'):
        f = FLAC(p) if e == 'flac' else OggOpus(p)
        for k, v in (('title', title), ('artist', artist), ('albumartist', aa), ('album', album), ('tracknumber', no), ('discnumber', disc), ('date', year)):
            if v is not None: f[k] = str(v)
        f.save()
    elif e == 'm4a':
        f = MP4(p)
        for k, v in (('\xa9nam', title), ('\xa9ART', artist), ('aART', aa), ('\xa9alb', album), ('\xa9day', year)):
            if v is not None: f[k] = str(v)
        if no is not None: f['trkn'] = [(int(str(no).split('/')[0]), 0)]
        f.save()
A = 'Harbour Night Glass Paper Silver Copper Winter Summer Hollow Velvet Broken Little Electric Quiet Golden Crooked Northern Distant Marble Neon'.split()
B = 'Lights Rivers Foxes Letters Engines Gardens Radio Mountains Windows Horses Signals Harbors Ghosts Kites Lanterns Ferries Roads Oceans Birds Machines'.split()
def name(): return f'{R.choice(A)} {R.choice(B)}'
def core():
    """The special cases that every person with an old collection has."""
    alb = 'Paper Boats'  # an album whose order is not the alphabet
    for i, s in enumerate(['Zero Hour', 'Yellow Door', 'Morning Bell', 'Anchor', 'Undertow', 'Blue Hour', 'The End of It'], 1): put(f'Music/HQ/{alb}/{i:02d} {s}.mp3', s, 'Marlow Quay', alb + ' (Deluxe Edition)', 'Marlow Quay', i, 1, 2011, 3)
    for c in (1, 2):
        for i in range(1, 6): put(f'Music/HQ/Live at the Pier/CD{c}/{i:02d}.mp3', f'Pier {c}-{i}', 'Marlow Quay', 'Live at the Pier', None, i, None, 2014, 5)
    for i in range(1, 15): put(f'Music/Books/The Long Road/Chapter {i}.mp3')
    for i in range(1, 13): put(f'Music/Summer Mix 2009/{i:02d} - song.mp3', f'Hit {i}', f'{name()}', 'Summer Mix 2009', None, i, None, 2009, 8)
    for i, w in enumerate(['Drayke', '21 Sabres & Drayke', 'DJ Kolade feat. Drayke', 'A.P. Rocco feat. Drayke & 2 Chairs', 'Futura; Drayke', 'Drayke feat. Rihonna', 'Drayke ft. Lil Wane', 'Drayke, WizKit & Kyla'], 1): put(f'Music/Drayke/{i:02d}.mp3', f'View {i}', w, 'Views from Six', None, i, 1, 2016, 9)
    for i, w in enumerate(['The Beetles', 'Beetles', 'the beetles', 'The Beetles ', 'Beetles, The'], 1): put(f'Music/old/b{i}.mp3', f'Yesterday {i}', w, 'Help Me', None, i, None, 1965)
    for i, s in enumerate(['夜に駆ける', 'Привет', 'مرحبا بالعالم', '🎉 Party 🎉', '...Baby', '(I Can) Wait', '"Quoted"', 'ÀÉÎ', 'x' * 180, ' leading space', '99 Balloons', '7'], 1): put(f'Music/odd/{i:02d}.mp3', s, 'Someone Else', 'Odd Ones', 'Someone Else', i, 1, 2001)
    for i in range(1, 6): put(f'Music/untitled/Track {i:02d}.mp3')
    for i in range(1, 4): put(f'Music/WhatsApp Audio/AUD-2024010{i}-WA000{i}.mp3')
    put('Music/HQ/Concept/01 Intro.mp3', 'Overture (short)', 'Concept Band', 'Concept', 'Concept Band', 1, 1, 2005, 11, src=tone('s.mp3', 14, 500, *MP3))
    for i in range(2, 6): put(f'Music/HQ/Concept/{i:02d}.mp3', f'Part {i}', 'Concept Band', 'Concept', 'Concept Band', i, 1, 2005, 11)
    put('Audiobooks/Dune/Part 1.mp3', 'Dune part one', 'A Reader', 'Dune'); put('Podcasts/Show/Episode 12.mp3', 'Episode 12', 'A Show', 'The Show'); put('Download/ripped song.mp3')
    mix = tone('mix.mp3', 7200, 220, *MP3); put('Music/Mixes/Two Hour Mix.mp3', 'Two Hour Mix', 'DJ Night', 'Mixes', src=mix)
    for i, d in enumerate([b'', b'<html>404</html>' * 50, open(base[0], 'rb').read()[:3000]]):
        os.makedirs(f'{out}/Music/broken', exist_ok=True); open(f'{out}/Music/broken/bad{i}.mp3', 'wb').write(d)
    for i in (1, 2): put(f'Music/copies/{i}/Night Ferry.mp3', 'Night Ferry', 'Marlow Quay', 'Night Ferry', None, 1, None, 2010, 12, src=base[1])
if kind in ('big', 'small'): core()
if kind == 'big':
    while n < 8000:
        w = name() if R.random() < .7 else R.choice(A) + ' ' + str(n % 97); al = name(); year = R.randrange(1965, 2025); many = R.randrange(6, 16); e = R.choice(['mp3'] * 6 + ['flac', 'm4a', 'm4a', 'opus']); art = R.choice([None, n])
        d = R.choice([f'Music/HQ/{w}/{al}', f'Music/{w} - {al} ({year})', f'Music/iTunes/iTunes Media/Music/{w}/{al}', f'Music/{w}'])
        for i in range(1, many): put(f'{d}/{i:02d} {name()} {n}.{e}', f'{name()}' + R.choice([''] * 6 + [' (Live)', ' (Remastered 2011)', ' [Official Audio]']), w + (f' feat. {name()}' if R.random() < .12 else ''), al, w if R.random() < .5 else None, i, 1 if R.random() < .5 else None, year, art)
if kind == 'online':
    S = '''Queen|Bohemian Rhapsody|A Night at the Opera|355;Nirvana|Smells Like Teen Spirit|Nevermind|301;Fleetwood Mac|Dreams|Rumours|257;a-ha|Take On Me|Hunting High and Low|225;Toto|Africa|Toto IV|295;Eagles|Hotel California|Hotel California|391;Daft Punk|Get Lucky|Random Access Memories|369;Adele|Hello|25|295;Radiohead|Creep|Pablo Honey|238;Michael Jackson|Billie Jean|Thriller|294;The Beatles|Here Comes the Sun|Abbey Road|185;Oasis|Wonderwall|(What's the Story) Morning Glory?|258;Björk|Jóga|Homogenic|305;AC/DC|Back in Black|Back in Black|255;Gorillaz|Feel Good Inc.|Demon Days|222;The Killers|Mr. Brightside|Hot Fuss|222;Pink Floyd|Time|The Dark Side of the Moon|413;Journey|Don't Stop Believin'|Escape|251;Tracy Chapman|Fast Car|Tracy Chapman|296;Metallica|Enter Sandman|Metallica|331;Linkin Park|In the End|Hybrid Theory|216;Tame Impala|Let It Happen|Currents|467;Coldplay|Yellow|Parachutes|269;Bon Iver|Holocene|Bon Iver, Bon Iver|337;Portishead|Glory Box|Dummy|306;Rush|Tom Sawyer|Moving Pictures|276;Dire Straits|Sultans of Swing|Dire Straits|348;Simon & Garfunkel|The Boxer|Bridge Over Troubled Water|308'''
    for i, s in enumerate(S.split(';')):
        w, t, al, sec = s.split('|'); src = tone(f'r{i}.mp3', int(sec), 220 + i, *MP3); f = t.replace('/', '-').replace('?', '')
        how = i % 4
        if how == 0: put(f'Music/{w.replace("/", "")} - {f}.mp3', t, w, al, src=src)
        if how == 1: put(f'Music/{w.replace("/", "")} - {f} (Official Video).mp3', src=src)
        if how == 2: put(f'Music/Rips/{i:02d} {f}.mp3', t.lower(), w.lower(), None, src=src)
        if how == 3: put(f'Music/{w.replace("/", "")}/{al.replace("/", "").replace("?", "")}/{f}.mp3', t + ' (Remastered)', w, al, src=src)
if kind == 'names':
    # What the folders know and the tags don't: "Names and folders" moves these files.
    for w in ('Red Harbour', 'Blue Harbour'):
        for i, t in enumerate(['Zebra', 'Yonder', 'Apple'], 1): put(f'Music/{w}/Greatest Hits/{i:02d} {t} {w.split()[0]}.mp3', f'{t} {w.split()[0]}', w, 'Greatest Hits', None, i)
    for c in (1, 2):
        for i, t in enumerate(['Zulu', 'Alpha'], 1): put(f'Music/Stone Pier/Live/CD{c}/{i:02d} {t} {c}.mp3', f'{t} {c}', 'Stone Pier', 'Live', None, i)
    for i, t in enumerate(['Zinc', 'Moss', 'Amber'], 1): put(f'Music/Cold Lake/Winter ({i + 2000})/{i:02d} - {t}.mp3', t, 'Cold Lake')
    for i in range(1, 5): put(f'Music/Books/The Long Road/Chapter {i}.mp3')
    put('Music/Loud/HUMBLED.mp3', 'HUMBLED.', 'k.d. lane', 'Loud'); put('Music/Loud/yes, and.mp3', 'yes, and?', 'ariana', 'Loud')
if kind == 'beats':
    # Two bands that sound different, each at eight speeds, two without a beat, and words to find.
    from mutagen.id3 import TCON
    def beat(name, bpm, kick, chord, hat, sec=64):
        p, b = f'{T}/{name}.wav', 60 / bpm
        if not os.path.exists(p): ff('-f', 'lavfi', '-i', f"aevalsrc='0.6*sin(2*PI*{kick}*t)*exp(-14*mod(t,{b}))+{hat}*(random(0)-0.5)*exp(-40*mod(t+{b / 2},{b}))+{chord}':s=44100:d={sec}", '-c:a', 'pcm_s16le', p)
        m = f'{T}/{name}.mp3'
        if not os.path.exists(m): ff('-i', p, '-c:a', 'libmp3lame', '-b:a', '96k', m)
        return m
    low = '0.12*sin(2*PI*110*t)+0.1*sin(2*PI*165*t)'; high = '0.1*sin(2*PI*880*t)+0.1*sin(2*PI*1320*t)+0.08*sin(2*PI*2640*t)'
    for band, genre, kick, chord, hat in (('Low Tide', 'Dub', 50, low, .1), ('Glass Choir', 'Pop', 90, high, .5)):
        for i, b in enumerate((82, 97, 104, 115, 121, 130, 142, 165), 1):
            p = f'Music/{band}/{i:02d} {band.split()[0]} {b}.mp3'; put(p, f'{band.split()[0]} {b}', band, f'{band} Sings', band, i, 1, 2015, i, src=beat(f'{band[0]}{b}', b, kick, chord, hat))
            t = ID3(f'{out}/{p}'); t.add(TCON(encoding=3, text=genre)); t.save()
    for i, h in enumerate((196, 247), 1): put(f'Music/Drone/{i:02d} Fog {i}.mp3', f'Fog {i}', 'Drone Hall', 'Fog', None, i, src=tone(f'd{i}.mp3', 64, h, *MP3))
    open(f'{out}/Music/Low Tide/04 Low 115.lrc', 'w').write('[00:08.00]The harbour keeps its lanterns low\n[00:20.50]I left my coat on the ferry rail\n[00:33.00]and nobody rowed it home\n[00:45.00]The harbour keeps its lanterns low\n')
    open(f'{out}/Music/Glass Choir/02 Glass 97.lrc', 'w').write("[00:05.00]Don't you know it's a paper moon\n[00:30.00]夜に駆ける\n")
print(n, 'files in', out)
