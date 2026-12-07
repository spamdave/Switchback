-- Newer Supabase projects don't expose new tables to the app's roles automatically. These grants let the
-- app reach the tables at all; the row-level security policies in 0001 still decide which rows each phone
-- can see or change (its own uploads only; usage counts are write-only, with no read policy).

grant select, insert, update, delete on public.shared_hikes to authenticated;
grant select, insert, update, delete on public.research_hikes to authenticated;
-- SELECT is needed for the duplicate check on insert; with no read policy, no rows are ever returned.
grant select, insert on public.usage_daily to anon, authenticated;
