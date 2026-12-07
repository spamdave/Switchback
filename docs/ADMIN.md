# Admin: reviewing usage and research hikes

Server data lives in Supabase (`supabase/migrations` holds the schema). There's no sign-in in the app: each
phone gets an anonymous account the first time it uploads. You review everything from the Supabase dashboard
(Table Editor, or SQL Editor for the queries below), which has full access. The app itself can only add,
change or delete its own phone's uploads, and read the community map.

Who sends what:

| Data | From whom | Contains |
| --- | --- | --- |
| `shared_hikes` | People who share hikes | Routes, marks, stubs, start time. Shown on the community map without who shared them. |
| `research_hikes` | Only people who opted into development research | Full hikes: name, note, stats, routes, app version, phone model. |
| `usage_daily` | Everyone, unless they turn it off | Per-install daily counts: hikes, miles, features used. No locations, no account. |

Turning research off in the app deletes that phone's research uploads. "Delete my online data" in Settings
deletes the phone's anonymous account and everything it uploaded, and turns sharing and research off.

## Useful queries (SQL editor)

```sql
-- Research participants and their totals
select user_id, count(*) hikes, round(sum((stats->>'dist')::numeric) / 1609.344, 1) miles,
       max(started_at) last_hike
from research_hikes group by user_id order by last_hike desc;

-- Where research hikes happen (start point of each)
select name, started_at, points->0->>0 as lat, points->0->>1 as lon, (stats->>'dist')::numeric / 1609.344 as miles
from research_hikes order by started_at desc limit 100;

-- Daily active installs and miles from anonymous counts
select day, count(*) installs, round(sum((counts->>'distance_m')::numeric) / 1609.344, 1) miles,
       sum((counts->>'hikes')::int) hikes
from usage_daily group by day order by day desc;

-- Feature use over the last 30 days
select key, sum(value::int) uses
from usage_daily, jsonb_each_text(counts)
where day > current_date - 30 group by key order by uses desc;
```
