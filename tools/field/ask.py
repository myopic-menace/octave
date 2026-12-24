"""How quickly MusicBrainz answers: one song at a time, several at once, exact words and near ones. Seconds and codes only."""
import json, time, urllib.parse, urllib.request
S = [('Queen', 'Bohemian Rhapsody'), ('Nirvana', 'Smells Like Teen Spirit'), ('Fleetwood Mac', 'Dreams'), ('a-ha', 'Take On Me'), ('Toto', 'Africa'), ('Eagles', 'Hotel California'), ('Daft Punk', 'Get Lucky'), ('Adele', 'Hello'), ('Radiohead', 'Creep'), ('Michael Jackson', 'Billie Jean'), ('The Beatles', 'Here Comes the Sun'), ('Oasis', 'Wonderwall'), ('Björk', 'Jóga'), ('Gorillaz', 'Feel Good Inc.'), ('Rush', 'Tom Sawyer'), ('Coldplay', 'Yellow')]
def once(q, limit):
    t = time.time()
    try:
        r = urllib.request.urlopen(urllib.request.Request('https://musicbrainz.org/ws/2/recording?fmt=json&limit=%d&query=%s' % (limit, urllib.parse.quote(q)), headers={'User-Agent': 'MusicFieldTest/1.0'}), timeout=60)
        b = r.read(); return r.status, time.time() - t, json.loads(b), len(b), ''
    except urllib.error.HTTPError as e: return e.code, time.time() - t, None, 0, str({k: v for k, v in e.headers.items() if k.lower().startswith(('x-rate', 'retry', 'server'))}) + ' ' + repr(e.read()[:160])
    except Exception as e: return repr(e), time.time() - t, None, 0, ''
def ask(what, q, limit=100, album=None):
    """A refusal is asked again after 1, 2, 4 and 8 seconds."""
    for wait in (1, 2, 4, 8, None):
        c, sec, j, size, more = once(q, limit)
        if j:
            more = f'{j["count"]} there, {len(j["recordings"])} came, {size // 1024} KB'
            if album:
                at = [i for i, r in enumerate(j['recordings']) if any(x['title'] == album for x in r.get('releases', []))]
                more += f', {album}: {"first at " + str(at[0]) + ", in " + str(len(at)) if at else "missing"}, first-release-date {sum("first-release-date" in r for r in j["recordings"])}'
        print(f'ASK {what}: {c} in {sec:.1f}s {more}', flush=True)
        if j or wait is None: break
        print(f'ASK   again after {wait}s', flush=True); time.sleep(wait)
    time.sleep(1.2)
one = lambda w, s: f'(recording:"{s}" AND artist:"{w}")'
L = [('Queen', 'Bohemian Rhapsody', 354, 'A Night at the Opera'), ('Nirvana', 'Smells Like Teen Spirit', 301, 'Nevermind'), ('Metallica', 'Enter Sandman', 331, 'Metallica'), ('Dire Straits', 'Sultans of Swing', 348, 'Dire Straits'), ('Rush', 'Tom Sawyer', 276, 'Moving Pictures'), ('Toto', 'Africa', 295, 'Toto IV')]
near = lambda w, s, sec: f'(recording:"{s}" AND artist:"{w}" AND dur:[{sec - 10}000 TO {sec + 10}000])'
for k in range(2):
    for w, s, sec, al in L:
        ask(f'{s}', one(w, s), 100, al)
        ask(f'{s} with length', near(w, s, sec), 100, al)
    ask('6 songs', ' OR '.join(one(w, s) for w, s, _, _ in L)); ask('6 songs with length', ' OR '.join(near(w, s, x) for w, s, x, _ in L))
    for m in (2, 8, 16): ask(f'{m} songs', ' OR '.join(one(*x) for x in S[:m]))
    ask('16 songs, limit 25', ' OR '.join(one(*x) for x in S), 25)
