-- Run once in the Supabase SQL Editor. Message box used to pair the iPhone camera page with the studio.
create table if not exists public.cam_signals (
  id bigserial primary key,
  code text not null,
  role text not null check (role in ('phone','studio')),
  kind text not null check (kind in ('offer','answer','ice')),
  payload jsonb not null,
  created_at timestamptz not null default now()
);
create index if not exists cam_signals_code_idx on public.cam_signals (code, role, id);
alter table public.cam_signals enable row level security;
drop policy if exists cam_signals_insert on public.cam_signals;
drop policy if exists cam_signals_select on public.cam_signals;
create policy cam_signals_insert on public.cam_signals for insert to anon, authenticated with check (char_length(code) between 4 and 12);
create policy cam_signals_select on public.cam_signals for select to anon, authenticated using (created_at > now() - interval '1 hour');
grant insert, select on public.cam_signals to anon, authenticated;
grant usage, select on sequence public.cam_signals_id_seq to anon, authenticated;

create or replace function public.cam_cleanup() returns void
language sql security definer set search_path = public as $$
  delete from public.cam_signals where created_at < now() - interval '30 minutes'
$$;
grant execute on function public.cam_cleanup() to anon, authenticated;
