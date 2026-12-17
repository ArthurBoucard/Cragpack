"""Seeds the store-screenshot demo into a fresh app database (tools/screenshots.md). Phone only, no account.

usage: python tools/demo-trip.py cragpack.db [en|fr]
The current trip runs from yesterday for five days, so Trips reads "Now · day 2/5" and the planner opens on today.
"""
import sqlite3
import sys
import time
import uuid
from datetime import date, timedelta

db = sqlite3.connect(sys.argv[1])
lang = sys.argv[2] if len(sys.argv) > 2 else "en"
fr = lang == "fr"
now = int(time.time() * 1000)
today = date.today()
new = lambda: str(uuid.uuid4())

me = db.execute("SELECT id FROM user WHERE is_me = 1").fetchone()[0]
db.execute("UPDATE user SET name = 'Sam', updated_at = ? WHERE id = ?", (now, me))
lea, tom, ines = new(), new(), new()
for uid, name in [(lea, "Léa"), (tom, "Tom"), (ines, "Inès")]:
    db.execute("INSERT INTO user (id, name, updated_at) VALUES (?, ?, ?)", (uid, name, now))


def trip(name, crag, start, days, crew):
    t = new()
    end = start + timedelta(days=days - 1)
    db.execute("INSERT INTO trip (id, name, crag, start_date, end_date, owner_id, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?)",
               (t, name, crag, start.isoformat(), end.isoformat(), me, now, now))
    for i, uid in enumerate(crew):
        db.execute("INSERT INTO trip_member (trip_id, user_id, role, color_index, joined_at, updated_at) VALUES (?,?,?,?,?,?)",
                   (t, uid, "organiser" if uid == me else "member", i + 1, now + i, now))
    return t, [start + timedelta(days=i) for i in range(days)]


def sector(t, name, approach=None):
    s = new()
    db.execute("INSERT INTO sector (id, trip_id, name, approach_note, created_at, updated_at) VALUES (?,?,?,?,?,?)", (s, t, name, approach, now, now))
    return s


def day(t, d, sector_id=None, rest=False, notes=""):
    i = new()
    db.execute("INSERT INTO day (id, trip_id, date, sector_id, is_rest, notes, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?)",
               (i, t, d.isoformat(), sector_id, 1 if rest else 0, notes, now, now))
    return i


def objective(t, name, grade, sector_id, by=None, style="boulder", scale="Font"):
    o = new()
    db.execute("INSERT INTO objective (id, trip_id, name, style, grade_scale, grade_value, sector_id, created_by, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?)",
               (o, t, name, style, scale, grade, sector_id, by or me, now, now))
    return o


def star(o, *who):
    for uid in who:
        db.execute("INSERT INTO interest (objective_id, user_id, updated_at) VALUES (?,?,?)", (o, uid, now))


def plan(o, day_id, key):
    db.execute("INSERT INTO plan_item (objective_id, day_id, order_key, updated_at) VALUES (?,?,?,?)", (o, day_id, key, now))


def note(o, text, by):
    db.execute("INSERT INTO beta_item (id, objective_id, type, text, created_by, created_at, updated_at) VALUES (?,?,?,?,?,?,?)",
               (new(), o, "note", text, by, now, now))


def log(t, o, name, grade, crag, d, style, uid=me, scale="Font"):
    db.execute("INSERT INTO log_entry (id, user_id, style, attempts, date, trip_id, objective_id, snapshot_name, snapshot_grade_scale, snapshot_grade_value, snapshot_crag, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?,?,?,?,?,?)",
               (new(), uid, style, None, d.isoformat(), t, o, name, scale, grade, crag, now, now))


def gear(t, name, kind, needed, claims):
    g = new()
    db.execute("INSERT INTO gear_item (id, trip_id, name, kind, quantity_needed, created_by, created_at, updated_at) VALUES (?,?,?,?,?,?,?,?)",
               (g, t, name, kind, needed, me, now, now))
    for uid, n in claims:
        db.execute("INSERT INTO gear_claim (gear_item_id, user_id, quantity, updated_at) VALUES (?,?,?,?)", (g, uid, n, now))


# ── The current trip: Fontainebleau, day 2 of 5 ──
font, days = trip("Font winter" if not fr else "Font en hiver", "Fontainebleau", today - timedelta(days=1), 5, [me, lea, tom, ines])
cuvier = sector(font, "Bas Cuvier", "2 min" if not fr else "2 min")
apremont = sector(font, "Apremont", "10 min approach · dry from 11:00" if not fr else "10 min d’approche · sec dès 11:00")
chien = sector(font, "Cul de Chien")
isatis = sector(font, "Franchard Isatis")
d1 = day(font, days[0], cuvier)
d2 = day(font, days[1], apremont, notes="Warm up on the circuit first." if not fr else "S’échauffer d’abord sur le circuit.")
day(font, days[2], rest=True)
d4 = day(font, days[3], chien)
d5 = day(font, days[4], isatis)

marie = objective(font, "La Marie-Rose", "6A", cuvier)
dalle = objective(font, "La Dalle Grise", "5+", cuvier, lea)
toit = objective(font, "Le Toit Bleu", "7A", apremont, tom)
arete = objective(font, "L’Arête Vive", "6C", apremont, lea)
bombe = objective(font, "Le Bombé", "7B", apremont, ines)
fissure = objective(font, "La Fissure", "6A+", chien)
rond = objective(font, "Le Rocher Rond", "6B+", chien, tom)
traverse = objective(font, "La Traversée", "7A+", isatis, ines)
sable = objective(font, "Le Mur de Sable", "6B", None, lea)

star(marie, me, lea, ines)
star(toit, me, tom)
star(arete, me, lea)
star(bombe, ines, tom)
star(fissure, lea)
star(traverse, me, ines)
star(rond, tom)
plan(marie, d1, "h")
plan(dalle, d1, "p")
plan(arete, d2, "h")
plan(toit, d2, "p")
plan(bombe, d2, "t")
plan(fissure, d4, "h")
plan(rond, d4, "p")
note(toit, "Left heel on the lip, then cross to the sloper." if not fr else "Talon gauche sur la lèvre, puis croise vers la plat.", tom)
note(arete, "Feet stay low on the arête." if not fr else "Les pieds restent bas sur l’arête.", lea)
log(font, marie, "La Marie-Rose", "6A", "Fontainebleau", days[0], "sent")
log(font, dalle, "La Dalle Grise", "5+", "Fontainebleau", days[0], "flash")
log(font, marie, "La Marie-Rose", "6A", "Fontainebleau", days[0], "flash", lea)
log(font, dalle, "La Dalle Grise", "5+", "Fontainebleau", days[0], "sent", ines)

pads, brushes, chalk = ("Crash pads", "Brushes", "Chalk") if not fr else ("Crash pads", "Brosses", "Magnésie")
gear(font, pads, "CrashPad", 4, [(me, 1), (lea, 2), (tom, 1)])
gear(font, brushes, "Brush", 3, [(ines, 2)])
gear(font, chalk, "Chalk", 2, [(tom, 1), (me, 1)])
gear(font, "Strap", "Tape", 1, [])
gear(font, "First aid kit" if not fr else "Trousse de secours", "FirstAid", 1, [(lea, 1)])
gear(font, "Topo", "Guidebook", 1, [(me, 1)])

# ── An upcoming and a past trip, for the Trips list ──
trip("Rocklands", "Rocklands", date(today.year + 1, 7, 3), 14, [me, lea, tom])
past, pdays = trip("Albarracín", "Albarracín", today - timedelta(days=64), 5, [me, lea])
for name, grade, i in [("Techo de los Cuervos", "7A", 1), ("El Ranking", "6B+", 1), ("La Fuente", "6C", 2), ("Zarzamora", "7A+", 3)]:
    o = objective(past, name, grade, None)
    log(past, o, name, grade, "Albarracín", pdays[i], "sent")

db.execute("INSERT OR REPLACE INTO setting (name, data) VALUES ('theme', 'Sunlight')")
db.execute("INSERT OR REPLACE INTO setting (name, data) VALUES ('language', ?)", ("French" if fr else "English",))
db.commit()
print(f"seeded the demo ({lang})")
