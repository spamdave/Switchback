-- Switchback server schema: community trail map, development research, anonymous usage counts.
-- Row-level security does the access control; the app only holds the public anon key.

-- Each phone signs in anonymously (no email or password), so auth.uid() identifies its uploads.
-- You review data in the Supabase dashboard, which bypasses these rules; the app never reads others' data
-- except through community_hikes().

-- Community trail map ----------------------------------------------------------------------------
-- Points are [[lat, lon, seconds, elevation_m, bushwhack 0/1], ...]; marks [[lat, lon, accuracy_m]];
-- stubs [[lat, lon, bearing_deg]]. The bounding box lets the map fetch only what's in view.

create table public.shared_hikes (
  id uuid primary key,
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  started_at timestamptz not null,
  has_alt boolean not null,
  points jsonb not null,
  marks jsonb not null default '[]',
  stubs jsonb not null default '[]',
  min_lat double precision not null,
  max_lat double precision not null,
  min_lon double precision not null,
  max_lon double precision not null,
  updated_at timestamptz not null default now()
);
create index shared_hikes_bbox on public.shared_hikes (min_lat, max_lat, min_lon, max_lon);
alter table public.shared_hikes enable row level security;

create policy "owners manage their shared hikes" on public.shared_hikes
  for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- The public read path: hikes overlapping a box, without who shared them.
create function public.community_hikes(min_lat double precision, max_lat double precision, min_lon double precision, max_lon double precision)
returns table (id uuid, started_at timestamptz, has_alt boolean, points jsonb, marks jsonb, stubs jsonb)
language sql stable security definer set search_path = '' as $$
  select h.id, h.started_at, h.has_alt, h.points, h.marks, h.stubs
  from public.shared_hikes h
  where h.max_lat >= community_hikes.min_lat and h.min_lat <= community_hikes.max_lat
    and h.max_lon >= community_hikes.min_lon and h.min_lon <= community_hikes.max_lon
  limit 500
$$;
grant execute on function public.community_hikes to anon, authenticated;

-- Development research (opt-in) --------------------------------------------------------------------

create table public.research_hikes (
  user_id uuid not null default auth.uid() references auth.users (id) on delete cascade,
  local_id bigint not null,
  name text not null,
  note text not null default '',
  started_at timestamptz not null,
  has_alt boolean not null,
  stats jsonb not null,
  points jsonb not null,
  marks jsonb not null default '[]',
  stubs jsonb not null default '[]',
  app_version text not null,
  device text not null,
  updated_at timestamptz not null default now(),
  primary key (user_id, local_id)
);
alter table public.research_hikes enable row level security;

create policy "owners manage their research uploads" on public.research_hikes
  for all to authenticated using (user_id = auth.uid()) with check (user_id = auth.uid());

-- Anonymous usage counts ---------------------------------------------------------------------------
-- One row per install per day. No account, no locations. Write-only for the app.

create table public.usage_daily (
  install_id uuid not null,
  day date not null,
  app_version text not null,
  counts jsonb not null,
  created_at timestamptz not null default now(),
  primary key (install_id, day)
);
alter table public.usage_daily enable row level security;

create policy "anyone adds usage counts" on public.usage_daily
  for insert to anon, authenticated with check (true);

-- Deleting your data -------------------------------------------------------------------------------

-- Removes the caller's account; shared and research hikes go with it (on delete cascade).
create function public.delete_my_account() returns void
language sql security definer set search_path = '' as $$
  delete from auth.users where id = auth.uid()
$$;
revoke execute on function public.delete_my_account from public, anon;
grant execute on function public.delete_my_account to authenticated;
