"""How quickly MusicBrainz answers: one song at a time, several at once, exact words and near ones. Seconds and codes only."""
import json, time, urllib.parse, urllib.request
S = [('Queen', 'Bohemian Rhapsody'), ('Nirvana', 'Smells Like Teen Spirit'), ('Fleetwood Mac', 'Dreams'), ('a-ha', 'Take On Me'), ('Toto', 'Africa'), ('Eagles', 'Hotel California'), ('Daft Punk', 'Get Lucky'), ('Adele', 'Hello'), ('Radiohead', 'Creep'), ('Michael Jackson', 'Billie Jean'), ('The Beatles', 'Here Comes the Sun'), ('Oasis', 'Wonderwall'), ('Björk', 'Jóga'), ('Gorillaz', 'Feel Good Inc.'), ('Rush', 'Tom Sawyer'), ('Coldplay', 'Yellow')]
def ask(what, q, limit=100):
    t = time.time(); n = ''
    try:
        r = urllib.request.urlopen(urllib.request.Request('https://musicbrainz.org/ws/2/recording?fmt=json&limit=%d&query=%s' % (limit, urllib.parse.quote(q)), headers={'User-Agent': 'MusicFieldTest/1.0'}), timeout=60)
        b = r.read(); c = r.status; j = json.loads(b); n = f'{j["count"]} there, {len(j["recordings"])} came, {len(b) // 1024} KB'
    except urllib.error.HTTPError as e: c = e.code; n = str({k: v for k, v in e.headers.items() if k.lower().startswith(('x-rate', 'retry'))})
    except Exception as e: c = repr(e)
    print(f'ASK {what}: {c} in {time.time() - t:.1f}s {n}', flush=True); time.sleep(1.3)
one = lambda w, s: f'(recording:"{s}" AND artist:"{w}")'
for k in range(2):
    for w, s in S[:5]: ask('one song, 100', one(w, s))
    for w, s in S[:5]: ask('one song, 25', one(w, s), 25)
    for m in (2, 4, 8, 16): ask(f'{m} songs', ' OR '.join(one(*x) for x in S[:m]))
    ask('16 songs, limit 25', ' OR '.join(one(*x) for x in S), 25)
    ask('16 songs, official albums', '(' + ' OR '.join(one(*x) for x in S) + ') AND status:official AND primarytype:album')
