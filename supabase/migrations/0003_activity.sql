-- Hikes and paddles. Both go on the community map; the app filters them (All / Hikes / Paddles).

alter table public.shared_hikes add column if not exists activity text not null default 'hike';

-- The return columns change, so the function is replaced rather than redefined.
drop function if exists public.community_hikes(double precision, double precision, double precision, double precision);

create function public.community_hikes(min_lat double precision, max_lat double precision, min_lon double precision, max_lon double precision)
returns table (id uuid, started_at timestamptz, has_alt boolean, points jsonb, marks jsonb, stubs jsonb, activity text)
language sql stable security definer set search_path = '' as $$
  select h.id, h.started_at, h.has_alt, h.points, h.marks, h.stubs, h.activity
  from public.shared_hikes h
  where h.max_lat >= community_hikes.min_lat and h.min_lat <= community_hikes.max_lat
    and h.max_lon >= community_hikes.min_lon and h.min_lon <= community_hikes.max_lon
  limit 500
$$;
grant execute on function public.community_hikes to anon, authenticated;
