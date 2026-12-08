"""How many Top 2000 songs have lyrics on LRCLIB, checked against a local LRCLIB database dump.

Runs the same FTS query as LRCLIB's /api/search (artist + title, top 20), so it should find what
the app finds. Songs from the 2025 edition come first. Needs only the Python standard library;
shows a progress bar if tqdm is installed.

    python3 -I tools/lrc_cover.py <lrclib db.sqlite3> app/src/main/assets/seed/seed.json.gz out.csv [max songs]

Columns of the CSV:
  status            synced / plain / instrumental / none for the title as NPO gives it
  stripped_status   the same, for the title without "(Albumversie)" and other brackets (the app's fallback)
  synced_durations  lengths in seconds of the synced versions found (the app wants one within 3 s of the play)
  exact_hits/_synced  tracks whose normalized name and artist match exactly, as /api/get without a duration

Expect about 1 s per song on a cold 77 GB dump: the time goes to disk reads, not CPU.
"""
import gzip, json, re, sqlite3, sys, time, unicodedata, csv
try:
    from tqdm import tqdm
except ImportError:  # optional: without it, a line every 250 songs
    tqdm = None
DB, SEED, OUT = sys.argv[1], sys.argv[2], sys.argv[3]
LIMIT = int(sys.argv[4]) if len(sys.argv) > 4 else None

TO_SPACE = set("`~!@#$%^&*()_|+-=?;:\",.<>{}[]\\/\x00\n")
def prep(s):
    # approximation of lrclib prepare_input (secular::lower_lay_string + punctuation rules)
    s = unicodedata.normalize("NFKD", s.lower())
    s = "".join(c for c in s if not unicodedata.combining(c))
    s = "".join(" " if c in TO_SPACE else c for c in s)
    s = s.replace("'", "").replace("’", "").lower()
    return re.sub(r"\s+", " ", s).strip()

seed = json.load(gzip.open(SEED))
tracks = seed["tracks"]
years = {}
for ed in seed["editions"]:
    for i in ed["tracks"]:
        years.setdefault(i, []).append(ed["year"])
idx = sorted(range(len(tracks)), key=lambda i: (2025 not in years.get(i, []), i))[:LIMIT]

con = sqlite3.connect(f"file:{DB}?mode=ro&immutable=1", uri=True)
SQL = """SELECT tracks.name, tracks.artist_name, tracks.duration, lyrics.instrumental,
  lyrics.synced_lyrics IS NOT NULL AND trim(lyrics.synced_lyrics) <> '',
  lyrics.plain_lyrics IS NOT NULL AND trim(lyrics.plain_lyrics) <> ''
FROM (SELECT rowid FROM tracks_fts WHERE tracks_fts MATCH ? ORDER BY rank LIMIT 20) r
LEFT JOIN tracks ON r.rowid = tracks.id LEFT JOIN lyrics ON tracks.last_lyrics_id = lyrics.id"""
EXACT = """SELECT count(*), max(lyrics.synced_lyrics IS NOT NULL) FROM tracks LEFT JOIN lyrics ON tracks.last_lyrics_id = lyrics.id
WHERE tracks.name_lower = ? AND tracks.artist_name_lower = ?"""

def classify(rows):
    synced = [r for r in rows if r[4] and not r[3]]
    if synced: return "synced", synced
    if any(r[5] for r in rows): return "plain", synced
    if any(r[3] for r in rows): return "instrumental", synced
    return "none", synced

w = csv.writer(open(OUT, "w", newline=""))
w.writerow(["idx", "artist", "title", "editions", "in2025", "status", "n_results", "synced_durations", "exact_hits", "exact_synced", "stripped_title", "stripped_status", "error"])
t0 = time.time()
bar = tqdm(idx, unit="song", smoothing=0.05) if tqdm else idx
counts = {}
for n, i in enumerate(bar):
    t = tracks[i]; a, ti = prep(t["artist"]), prep(t["title"])
    status, err, rows, ex = "none", "", [], (0, 0)
    try:
        if ti:
            q = f'(name_lower : "{ti}")' + (f"AND (artist_name_lower : {a})" if a else "")
            rows = con.execute(SQL, (q,)).fetchall()
        ex = con.execute(EXACT, (ti, a)).fetchone()
    except sqlite3.Error as e:
        err = str(e)
    status, synced = classify(rows)
    st, sst = "", ""
    if status != "synced":
        st = prep(re.sub(r"\s*[\(\[].*?[\)\]]|\s+-\s+.*$", "", t["title"]))
        if st and st != ti:
            try:
                q = f'(name_lower : "{st}")' + (f"AND (artist_name_lower : {a})" if a else "")
                sst, _ = classify(con.execute(SQL, (q,)).fetchall())
            except sqlite3.Error as e:
                err += str(e)
        else: st = ""
    w.writerow([i, t["artist"], t["title"], len(years.get(i, [])), 2025 in years.get(i, []), status, len(rows),
                " ".join(str(round(r[2])) for r in synced if r[2]), ex[0], ex[1] or 0, st, sst, err])
    found = "synced" if "synced" in (status, sst) else status
    counts[found] = counts.get(found, 0) + 1
    if tqdm:
        bar.set_postfix(counts, refresh=False)
    elif n % 250 == 0:
        print(n, "/", len(idx), round(time.time() - t0, 1), "s", counts, flush=True)
print("done", round(time.time() - t0, 1), "s", counts)
