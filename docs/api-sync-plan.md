# uhabits → Private API Background Sync — Feasibility & Plan

**Verdict: very feasible.** uhabits is architecturally friendly to this: every mutation flows
through a single `CommandRunner`, habits already carry UUIDs, and the codebase contains prior
art for both sync (removed, recoverable from git) and merge-by-UUID import. The main work is
bridging the data-model mismatch between uhabits and the API, and that's easiest to fix on the
API side (which you own).

---

## 1. What each side looks like

### uhabits (app)
| Concern | Reality |
|---|---|
| Modules | `uhabits-core` (Kotlin Multiplatform, pure logic) + `uhabits-android` (classic Views, no Compose) |
| Habit identity | Local `Long` row id **plus `uuid: String`** auto-generated per habit (`core/models/Habit.kt`) |
| Entries | Per-day, **mutable**: value encodes YES/NO/SKIP/UNKNOWN or numeric×1000. Un-checking a day is an edit, not a new event |
| Change hook | `CommandRunner.notifyListeners(command)` fires after every mutating command (`CreateHabitCommand`, `EditHabitCommand`, `CreateRepetitionCommand`, `DeleteHabitsCommand`, archive/unarchive, color) — **the sync engine hooks here** |
| Persistence | SQLite, migrations in `uhabits-core/assets/main/migrations/` (currently `25.sql`; `DATABASE_VERSION = 25` in `core/Constants.kt`) |
| Background work | No WorkManager yet (only AlarmManager reminders). WorkManager is the right tool to add |
| Network | **No INTERNET permission today.** Stale, unused ktor 1.6.8 client deps left over from the removed sync feature |
| Old sync feature | Fully removed in commit `da018fc6` (2021). Recoverable via `git show` for reference: `core/sync/SyncManager.kt`, `AbstractSyncServer`, `RemoteSyncServer`, `SyncActivity`, prefs/DI wiring. Useful as a map of every touchpoint a sync feature needs |
| Import prior art | `LoopDBImporter` merges by UUID: `habitList.getByUUID()` → update-in-place or create. Exactly the dedup pattern we need |
| Settings | Add props to `core/preferences/Preferences.kt`; UI in `SettingsFragment` / `res/xml/preferences.xml` |
| Indicator spot | Toolbar menu item in `ListHabitsActivity` (global); `HabitCardView` for per-row (later, if ever) |

### Your API (`my_api/app/modules/habits`)
| Concern | Reality |
|---|---|
| Model | **Append-only event log**: `habit(id, name, timestamp, status)`. Habits identified by *name only* — no UUIDs |
| Metadata | `habit_definitions(name, color, icon, target_frequency, category)` — name-keyed upsert |
| Dedup | **None.** `POST /api/bulk-log` inserts blindly; re-sending = duplicate rows |
| Skips | `bulk-log` silently **drops** `status: skipped` entries (services.py:227) |
| Numeric habits | No value column — API can't represent "ran 5.2 km" |
| Mutation | `PATCH/DELETE /api/entries/<int:id>` by server row id only |
| Read-back | `GET /api/detailed-history?days=N` (max 365), no `since`-cursor, no per-entry ids in a sync-friendly shape |
| Auth | Static API key header (`require_api_key` → device_id) — fine for this |

## 2. The core mismatch and how to resolve it

uhabits entries are **mutable per-day state**; the API stores **immutable events**. If we sync
naively (POST on check), then un-checking a day, editing yesterday, or retrying a failed request
all create wrong/duplicate server data.

Two options:

**Option A — small API change (recommended, chosen).** Add idempotent upsert semantics.
Only two new columns; the existing `timestamp` column covers the day (the app sends each
uhabits day as local-midnight ISO), and a **partial expression index** enforces uniqueness
for synced rows only:

```sql
ALTER TABLE habit ADD COLUMN habit_uuid TEXT;
ALTER TABLE habit ADD COLUMN value REAL;  -- numeric habits

CREATE UNIQUE INDEX IF NOT EXISTS idx_habit_uuid_day
  ON habit (habit_uuid, DATE("timestamp"))
  WHERE habit_uuid IS NOT NULL;
```

- New endpoint `PUT /api/entries/sync` accepting a batch of
  `{habit_uuid, habit_name, date, status, value?, deleted?}` →
  `INSERT ... ON CONFLICT DO UPDATE` against that index. `name` stays populated on synced
  rows so all existing name-based analytics keep working unchanged.
- Legacy rows keep NULL uuid and may still have multiple events per name per day — untouched.
- Optionally add `uuid` to `habit_definitions`, and later
  `GET /api/entries/changes?since=<iso>` for pull/two-way (not needed for v1).

This makes sync **structurally duplicate-proof**: retries, reinstalls, and re-imports are all
no-ops. ~1–2 hours of Flask work, fully backward compatible.

**Option B — no API change.** Client keeps a local mapping table `(habit_uuid, date) → server_entry_id`,
uses `POST /log` + `PATCH`/`DELETE /api/entries/<id>`. Works, but: mapping is lost on app
reinstall (→ duplicates), skipped entries can't be created via bulk-log, numeric values can't be
represented at all, and every edge case lands in the Android client. Not worth it when you own
the server. **Go with A.**

## 3. Client architecture (local-first, outbox pattern)

```
user taps checkmark
  → Command executes → SQLite write (exactly as today, zero behavior change)
  → CommandRunner.Listener (new SyncEngine) translates command → outbox row
  → enqueue WorkManager one-shot (network constraint, expedited, exp. backoff)
      SyncWorker drains outbox in batches → PUT /api/entries/sync
      on success: delete outbox rows, update lastSyncTimestamp
  → periodic WorkManager job (e.g. every 6h) as a sweeper for anything missed
```

Pieces:

1. **Outbox table** (new migration `26.sql`): `SyncQueue(id, habit_uuid, entry_date, payload, op_type, created_at)`.
   Local write + outbox insert happen before any network; the app never blocks on the API.
2. **SyncEngine** in `uhabits-core` (platform-free logic: command → outbox translation, batch
   building, dedup-by-latest per `(uuid, date)` within the queue). Registered as a
   `CommandRunner.Listener` in the DI graph (`HabitsApplicationComponent`).
3. **HTTP layer** in `uhabits-android`: add INTERNET permission; drop the stale ktor 1.6.8
   declarations and use plain OkHttp (one dependency, boring, fine for a private JSON API).
4. **SyncWorker** (WorkManager, new dep): unique work per drain, `RETRY` on IOException with
   backoff. Battery/Doze-friendly out of the box.
5. **Settings**: `Preferences` gains `syncEnabled`, `syncBaseUrl`, `syncApiKey`,
   `lastSyncTimestamp`; new "Sync" category in `preferences.xml` (same place the old sync
   feature's section lived).
6. **Indicator**: toolbar icon in `ListHabitsActivity` with three states — synced (outbox empty
   + recent success), pending (outbox non-empty), error (last drain failed). Driven by observing
   the outbox count + prefs. Per-habit-row indicators are possible via `HabitCardView` but add
   noise; skip for v1.

Scope decisions to keep v1 small:
- **Push-only** (uhabits → API). Your API is the aggregate/LED/dashboard consumer; uhabits stays
  the source of truth. Two-way pull is a later phase and needs the `changes?since=` endpoint.
- **Sync entries + habit definitions** (name/color/target on habit create/edit → `POST /api/definitions`).
  Don't sync scores/streaks — they're derived; the API computes its own.
- Habit **rename** maps cleanly only if the API keys by uuid (Option A adds that).

## 4. Old data: phone import + API backfill

Two separate concerns, both already solved or nearly:

1. **Phone → new build**: uhabits' built-in "Export full backup" on your phone produces a DB
   file; `LoopDBImporter` on the new build merges it **by UUID** (update-or-create, no dupes).
   This already works today, no code needed. Do this first so the dev build has your real history.
2. **Adopt existing API rows (run BEFORE first backfill)**: legacy rows and the app backfill
   describe the same days, and `get_daily_habit_counts` counts rows — so without adoption,
   "meditate on July 1" exists as both a legacy event and a synced row → count of 2. One-off
   server-side script: for each habit name present in both systems, collapse each
   `(name, day)` group of legacy rows to a single row and stamp it with the uhabits
   `habit_uuid`. Names that exist only in the API keep NULL uuid and are untouched.
3. **App → API backfill**: with the idempotent upsert, backfill is just "enqueue every
   historical entry into the outbox" — a one-tap "Sync all history" action in settings. Its
   upserts hit the unique index and *update* the adopted rows in place. Safe to run repeatedly.
4. **API → app** import: possible later via `changes?since=` + a `GenericImporter`-style adapter,
   but given the API's data is coarser (name+timestamp, no per-day semantics), I'd treat the app
   as canonical and not pull unless you find data that exists only server-side.

## 5. Phased implementation

| Phase | Work | Est. |
|---|---|---|
| 0 | API: uuid/date/value columns, `PUT /api/entries/sync` upsert, tests | small (~1–2h) |
| 1 | App plumbing: INTERNET perm, OkHttp, Preferences fields, Sync settings UI | small |
| 2 | Outbox migration + SyncEngine (CommandRunner.Listener → queue) + unit tests in core | medium |
| 3 | WorkManager SyncWorker + retry/backoff + periodic sweeper | small-medium |
| 4 | Toolbar sync indicator (3 states) | small |
| 5 | Backfill action + definitions sync | small |
| 6 (later) | `changes?since=` pull, two-way, per-row indicators | optional |

Phases 0–5 are a comfortable weekend-scale project; nothing fights the existing architecture.

## 6. Decisions (locked in)

1. **Dedup**: Option A — API gains idempotent upsert (`UNIQUE(habit_uuid, entry_date)`).
2. **v1 scope**: boolean entries, numeric entries (value column), and habit definitions.
   Skipped days are **out** — the API keeps dropping them; the sync engine simply doesn't
   enqueue SKIP values.
3. **Old data**: phone full backup → import into dev build via built-in `LoopDBImporter`
   (merge-by-UUID) → one-tap backfill push to API.

Still open: fork maintenance posture (permanent `dev` fork vs. staying rebase-able on
upstream) — the plan touches upstream files lightly either way (one migration, one listener
registration, prefs, settings XML, manifest).

## Reference: recovering the old sync code

```bash
git show da018fc6~1:uhabits-core/src/jvmMain/java/org/isoron/uhabits/core/sync/SyncManager.kt
git show da018fc6 --stat   # full list of every file the old sync feature touched
```
