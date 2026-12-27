-- MI MIX business system: remote config, pricing, subscriptions, payments, admin, audit.
-- Run once in Supabase Dashboard > SQL Editor. All money is stored in MINOR units
-- (NGN kobo, USD cents): N2,999 = 299900 kobo, $1.50 = 150 cents.

create extension if not exists pgcrypto;

create or replace function public.set_updated_at() returns trigger language plpgsql as $$
begin new.updated_at = now(); return new; end $$;

-- ---------- Admins ----------
create table public.admin_users (
  user_id uuid primary key references auth.users(id) on delete cascade,
  role text not null default 'admin' check (role in ('owner','admin')),
  created_at timestamptz not null default now()
);
alter table public.admin_users enable row level security;

create or replace function public.is_admin() returns boolean
language sql stable security definer set search_path = public as $$
  select exists (select 1 from public.admin_users where user_id = auth.uid())
$$;

create policy admin_users_read on public.admin_users for select to authenticated using (public.is_admin());
-- No insert/update/delete policies: admins are added ONLY from the SQL Editor (see supabase/README.md).

-- ---------- Profiles ----------
create table public.profiles (
  user_id uuid primary key references auth.users(id) on delete cascade,
  email text,
  country text check (country is null or char_length(country) = 2),
  suspended boolean not null default false,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger profiles_updated before update on public.profiles for each row execute function public.set_updated_at();
alter table public.profiles enable row level security;
create policy profiles_self_read on public.profiles for select to authenticated using (user_id = auth.uid());
create policy profiles_admin_read on public.profiles for select to authenticated using (public.is_admin());
create policy profiles_admin_update on public.profiles for update to authenticated using (public.is_admin()) with check (public.is_admin());

create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (user_id, email) values (new.id, new.email) on conflict do nothing;
  return new;
end $$;
create trigger on_auth_user_created after insert on auth.users for each row execute function public.handle_new_user();

-- ---------- Config version counter ----------
create table public.config_meta (
  id int primary key default 1 check (id = 1),
  version bigint not null default 1,
  updated_at timestamptz not null default now()
);
insert into public.config_meta (id) values (1);
alter table public.config_meta enable row level security;
create policy config_meta_read on public.config_meta for select to anon, authenticated using (true);

create or replace function public.bump_config_version() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  update public.config_meta set version = version + 1, updated_at = now() where id = 1;
  return null;
end $$;

-- ---------- App config (key/value) ----------
create table public.app_config (
  key text primary key,
  value jsonb not null,
  description text,
  updated_at timestamptz not null default now(),
  updated_by uuid references auth.users(id)
);
create trigger app_config_updated before update on public.app_config for each row execute function public.set_updated_at();
alter table public.app_config enable row level security;
create policy app_config_admin_all on public.app_config for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- ---------- Subscription plans (NGN and USD fully independent) ----------
create table public.subscription_plans (
  id uuid primary key default gen_random_uuid(),
  code text not null unique,
  name text not null,
  description text not null default '',
  benefits jsonb not null default '[]'::jsonb,
  duration_days int not null default 30 check (duration_days > 0),
  price_ngn_kobo bigint check (price_ngn_kobo is null or price_ngn_kobo > 0),
  price_usd_cents bigint check (price_usd_cents is null or price_usd_cents > 0),
  promo_ngn_kobo bigint check (promo_ngn_kobo is null or promo_ngn_kobo > 0),
  promo_usd_cents bigint check (promo_usd_cents is null or promo_usd_cents > 0),
  promo_starts_at timestamptz,
  promo_ends_at timestamptz,
  is_active boolean not null default true,
  sort_order int not null default 0,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger plans_updated before update on public.subscription_plans for each row execute function public.set_updated_at();
alter table public.subscription_plans enable row level security;
create policy plans_admin_all on public.subscription_plans for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- The ONLY place a payable price is decided (used by checkout on the server).
create or replace function public.plan_price_minor(p_plan_id uuid, p_currency text) returns bigint
language sql stable security definer set search_path = public as $$
  select case upper(p_currency)
    when 'NGN' then case when promo_ngn_kobo is not null
        and (promo_starts_at is null or promo_starts_at <= now())
        and (promo_ends_at is null or promo_ends_at > now()) then promo_ngn_kobo else price_ngn_kobo end
    when 'USD' then case when promo_usd_cents is not null
        and (promo_starts_at is null or promo_starts_at <= now())
        and (promo_ends_at is null or promo_ends_at > now()) then promo_usd_cents else price_usd_cents end
  end
  from public.subscription_plans where id = p_plan_id and is_active
$$;
revoke all on function public.plan_price_minor(uuid, text) from public, anon, authenticated;
grant execute on function public.plan_price_minor(uuid, text) to service_role;

-- ---------- Feature flags ----------
create table public.feature_flags (
  key text primary key,
  enabled boolean not null default true,
  pro_only boolean not null default false,
  value jsonb not null default '{}'::jsonb,
  description text not null default '',
  updated_at timestamptz not null default now()
);
create trigger flags_updated before update on public.feature_flags for each row execute function public.set_updated_at();
alter table public.feature_flags enable row level security;
create policy flags_admin_all on public.feature_flags for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- ---------- Announcements ----------
create table public.feature_announcements (
  id uuid primary key default gen_random_uuid(),
  kind text not null default 'info' check (kind in ('info','promo','maintenance','feature')),
  title text not null,
  body text not null default '',
  starts_at timestamptz,
  ends_at timestamptz,
  is_active boolean not null default true,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger announcements_updated before update on public.feature_announcements for each row execute function public.set_updated_at();
alter table public.feature_announcements enable row level security;
create policy announcements_admin_all on public.feature_announcements for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- ---------- App versions ----------
create table public.app_versions (
  id uuid primary key default gen_random_uuid(),
  version_code int not null unique,
  version_name text not null,
  notes text not null default '',
  download_url text,
  is_recommended boolean not null default false,
  min_supported_code int,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger versions_updated before update on public.app_versions for each row execute function public.set_updated_at();
alter table public.app_versions enable row level security;
create policy versions_admin_all on public.app_versions for all to authenticated using (public.is_admin()) with check (public.is_admin());

-- ---------- Subscriptions & payments ----------
create table public.user_subscriptions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null unique references auth.users(id) on delete cascade,
  plan_id uuid references public.subscription_plans(id),
  status text not null default 'active' check (status in ('active','revoked')),
  started_at timestamptz not null default now(),
  expires_at timestamptz not null,
  source text not null default 'payment' check (source in ('payment','admin')),
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now()
);
create trigger subs_updated before update on public.user_subscriptions for each row execute function public.set_updated_at();
create index user_subscriptions_expires_idx on public.user_subscriptions (expires_at);
alter table public.user_subscriptions enable row level security;
create policy subs_self_read on public.user_subscriptions for select to authenticated using (user_id = auth.uid());
create policy subs_admin_read on public.user_subscriptions for select to authenticated using (public.is_admin());

create table public.payment_transactions (
  id uuid primary key default gen_random_uuid(),
  user_id uuid not null references auth.users(id),
  plan_id uuid not null references public.subscription_plans(id),
  gateway text not null default 'paystack',
  reference text not null,
  currency text not null check (currency in ('NGN','USD')),
  amount_minor bigint not null check (amount_minor > 0),
  duration_days int not null,
  terms_snapshot jsonb not null default '{}'::jsonb,   -- plan name/benefits/price as shown at purchase
  status text not null default 'pending' check (status in ('pending','success','failed','abandoned')),
  gateway_response jsonb,
  verified_at timestamptz,
  created_at timestamptz not null default now(),
  updated_at timestamptz not null default now(),
  unique (gateway, reference)
);
create trigger tx_updated before update on public.payment_transactions for each row execute function public.set_updated_at();
create index payment_transactions_user_idx on public.payment_transactions (user_id, created_at desc);
create index payment_transactions_status_idx on public.payment_transactions (status, created_at desc);
alter table public.payment_transactions enable row level security;
create policy tx_self_read on public.payment_transactions for select to authenticated using (user_id = auth.uid());
create policy tx_admin_read on public.payment_transactions for select to authenticated using (public.is_admin());
-- No insert/update policies: only server-side (service role) code writes transactions.

-- Historical purchase terms can never be rewritten, even by the service role.
create or replace function public.protect_tx_history() returns trigger language plpgsql as $$
begin
  if tg_op = 'DELETE' then raise exception 'payment_transactions rows cannot be deleted'; end if;
  if new.user_id <> old.user_id or new.plan_id <> old.plan_id or new.currency <> old.currency
     or new.amount_minor <> old.amount_minor or new.duration_days <> old.duration_days
     or new.reference <> old.reference or new.terms_snapshot <> old.terms_snapshot then
    raise exception 'purchase terms are immutable';
  end if;
  return new;
end $$;
create trigger tx_protect before update or delete on public.payment_transactions for each row execute function public.protect_tx_history();

-- ---------- Audit history (append-only) ----------
create table public.configuration_history (
  id uuid primary key default gen_random_uuid(),
  admin_id uuid,
  action text not null,
  entity text not null,
  entity_key text,
  previous_value jsonb,
  new_value jsonb,
  created_at timestamptz not null default now()
);
create index configuration_history_created_idx on public.configuration_history (created_at desc);
alter table public.configuration_history enable row level security;
create policy history_admin_read on public.configuration_history for select to authenticated using (public.is_admin());

create or replace function public.audit_change() returns trigger
language plpgsql security definer set search_path = public as $$
declare v jsonb;
begin
  if tg_op = 'DELETE' then v := to_jsonb(old); else v := to_jsonb(new); end if;
  insert into public.configuration_history (admin_id, action, entity, entity_key, previous_value, new_value)
  values (auth.uid(), tg_op, tg_table_name,
          coalesce(v->>'code', v->>'key', v->>'version_code', v->>'user_id', v->>'id'),
          case when tg_op in ('UPDATE','DELETE') then to_jsonb(old) end,
          case when tg_op in ('INSERT','UPDATE') then to_jsonb(new) end);
  return null;
end $$;

create or replace function public.block_history_changes() returns trigger language plpgsql as $$
begin raise exception 'configuration_history is append-only'; end $$;
create trigger history_no_change before update or delete on public.configuration_history for each row execute function public.block_history_changes();

do $$
declare t text;
begin
  foreach t in array array['subscription_plans','feature_flags','feature_announcements','app_versions','app_config','user_subscriptions','admin_users']
  loop
    execute format('create trigger %I_audit after insert or update or delete on public.%I for each row execute function public.audit_change()', t, t);
  end loop;
  foreach t in array array['subscription_plans','feature_flags','feature_announcements','app_versions','app_config']
  loop
    execute format('create trigger %I_bump after insert or update or delete on public.%I for each statement execute function public.bump_config_version()', t, t);
  end loop;
end $$;

-- ---------- Public config for installed apps (one cheap call, version-aware) ----------
create or replace function public.get_public_config(p_known_version bigint default null) returns jsonb
language plpgsql stable security definer set search_path = public as $$
declare v bigint;
begin
  select version into v from public.config_meta where id = 1;
  if p_known_version is not null and p_known_version = v then
    return jsonb_build_object('version', v, 'unchanged', true);
  end if;
  return jsonb_build_object(
    'version', v,
    'server_time', now(),
    'plans', coalesce((
      select jsonb_agg(jsonb_build_object(
        'id', sp.id, 'code', sp.code, 'name', sp.name, 'description', sp.description,
        'benefits', sp.benefits, 'duration_days', sp.duration_days,
        'prices', jsonb_build_object(
          'NGN', case when sp.price_ngn_kobo is null then null else jsonb_build_object(
                   'amount_minor', public.plan_price_minor(sp.id,'NGN'), 'regular_minor', sp.price_ngn_kobo) end,
          'USD', case when sp.price_usd_cents is null then null else jsonb_build_object(
                   'amount_minor', public.plan_price_minor(sp.id,'USD'), 'regular_minor', sp.price_usd_cents) end))
        order by sp.sort_order)
      from public.subscription_plans sp where sp.is_active), '[]'::jsonb),
    'flags', coalesce((select jsonb_object_agg(key, jsonb_build_object('enabled', enabled, 'pro_only', pro_only, 'value', value)) from public.feature_flags), '{}'::jsonb),
    'announcements', coalesce((
      select jsonb_agg(jsonb_build_object('id', id, 'kind', kind, 'title', title, 'body', body) order by created_at desc)
      from public.feature_announcements
      where is_active and (starts_at is null or starts_at <= now()) and (ends_at is null or ends_at > now())), '[]'::jsonb),
    'app_version', (select jsonb_build_object('recommended_code', max(version_code) filter (where is_recommended),
                      'min_supported_code', max(min_supported_code),
                      'version_name', (select version_name from public.app_versions where is_recommended order by version_code desc limit 1),
                      'notes', (select notes from public.app_versions where is_recommended order by version_code desc limit 1),
                      'download_url', (select download_url from public.app_versions where is_recommended order by version_code desc limit 1))
                    from public.app_versions),
    'config', coalesce((select jsonb_object_agg(key, value) from public.app_config), '{}'::jsonb)
  );
end $$;
grant execute on function public.get_public_config(bigint) to anon, authenticated;

-- ---------- Entitlement: the backend decides who is Pro ----------
create or replace function public.my_entitlement() returns jsonb
language sql stable security definer set search_path = public as $$
  select jsonb_build_object(
    'is_pro', coalesce(s.status = 'active' and s.expires_at > now(), false),
    'plan_code', p.code, 'expires_at', s.expires_at,
    'suspended', coalesce((select suspended from public.profiles where user_id = auth.uid()), false),
    'server_time', now())
  from (select auth.uid() as uid) u
  left join public.user_subscriptions s on s.user_id = u.uid
  left join public.subscription_plans p on p.id = s.plan_id
$$;
grant execute on function public.my_entitlement() to authenticated;

-- ---------- Activation after a VERIFIED payment (idempotent; service role only) ----------
create or replace function public.activate_paid_transaction(p_reference text) returns jsonb
language plpgsql security definer set search_path = public as $$
declare t public.payment_transactions; cur_exp timestamptz; new_exp timestamptz;
begin
  update public.payment_transactions set status = 'success', verified_at = now()
   where reference = p_reference and gateway = 'paystack' and status = 'pending' returning * into t;
  if not found then return jsonb_build_object('activated', false, 'reason', 'already_processed_or_missing'); end if;
  select expires_at into cur_exp from public.user_subscriptions where user_id = t.user_id;
  new_exp := greatest(coalesce(cur_exp, now()), now()) + make_interval(days => t.duration_days);
  insert into public.user_subscriptions (user_id, plan_id, status, started_at, expires_at, source)
  values (t.user_id, t.plan_id, 'active', now(), new_exp, 'payment')
  on conflict (user_id) do update set plan_id = excluded.plan_id, status = 'active', expires_at = new_exp, source = 'payment';
  return jsonb_build_object('activated', true, 'expires_at', new_exp);
end $$;
revoke all on function public.activate_paid_transaction(text) from public, anon, authenticated;
grant execute on function public.activate_paid_transaction(text) to service_role;

-- ---------- Admin actions ----------
create or replace function public.admin_grant_pro(p_user uuid, p_plan_code text, p_days int) returns void
language plpgsql security definer set search_path = public as $$
declare pid uuid; cur_exp timestamptz;
begin
  if not public.is_admin() then raise exception 'not authorized'; end if;
  if p_days is null or p_days <= 0 then raise exception 'days must be positive'; end if;
  select id into pid from public.subscription_plans where code = p_plan_code;
  if pid is null then raise exception 'unknown plan'; end if;
  select expires_at into cur_exp from public.user_subscriptions where user_id = p_user;
  insert into public.user_subscriptions (user_id, plan_id, status, started_at, expires_at, source)
  values (p_user, pid, 'active', now(), greatest(coalesce(cur_exp, now()), now()) + make_interval(days => p_days), 'admin')
  on conflict (user_id) do update set plan_id = pid, status = 'active', source = 'admin',
    expires_at = greatest(coalesce(public.user_subscriptions.expires_at, now()), now()) + make_interval(days => p_days);
end $$;
grant execute on function public.admin_grant_pro(uuid, text, int) to authenticated;

create or replace function public.admin_revoke_pro(p_user uuid) returns void
language plpgsql security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'not authorized'; end if;
  update public.user_subscriptions set status = 'revoked', expires_at = now() where user_id = p_user;
end $$;
grant execute on function public.admin_revoke_pro(uuid) to authenticated;

create or replace function public.admin_dashboard_stats() returns jsonb
language plpgsql stable security definer set search_path = public as $$
begin
  if not public.is_admin() then raise exception 'not authorized'; end if;
  return jsonb_build_object(
    'total_users', (select count(*) from public.profiles),
    'active_pro', (select count(*) from public.user_subscriptions where status = 'active' and expires_at > now()),
    'expired', (select count(*) from public.user_subscriptions where expires_at <= now() or status = 'revoked'),
    'free_users', (select count(*) from public.profiles p where not exists (
        select 1 from public.user_subscriptions s where s.user_id = p.user_id and s.status = 'active' and s.expires_at > now())),
    'revenue_minor_by_currency', coalesce((select jsonb_object_agg(currency, total) from (
        select currency, sum(amount_minor) total from public.payment_transactions where status = 'success' group by currency) r), '{}'::jsonb),
    'payments_by_status', coalesce((select jsonb_object_agg(status, n) from (
        select status, count(*) n from public.payment_transactions group by status) r), '{}'::jsonb));
end $$;
grant execute on function public.admin_dashboard_stats() to authenticated;

-- ---------- Grants hardening ----------
revoke insert, update, delete on public.configuration_history, public.payment_transactions, public.user_subscriptions, public.admin_users from anon, authenticated;
revoke all on public.configuration_history, public.payment_transactions, public.user_subscriptions, public.admin_users, public.profiles, public.app_config,
  public.subscription_plans, public.feature_flags, public.feature_announcements, public.app_versions from anon;
grant select on public.configuration_history, public.payment_transactions, public.user_subscriptions, public.admin_users, public.profiles to authenticated;
grant select, insert, update, delete on public.app_config, public.subscription_plans, public.feature_flags, public.feature_announcements, public.app_versions to authenticated; -- RLS limits these to admins
grant update on public.profiles to authenticated; -- RLS limits to admins

-- ---------- Realtime: apps listen to the tiny version counter only ----------
alter publication supabase_realtime add table public.config_meta;

-- ---------- Seed (initial official prices) ----------
insert into public.subscription_plans (code, name, description, benefits, duration_days, price_ngn_kobo, price_usd_cents, sort_order)
values ('pro', 'MI MIX PRO', 'Full MI MIX production suite for 30 days.',
        '["Unlimited live streaming and recording","Unlimited titles, lower thirds and tickers","1080p and higher streaming","All inputs and features"]'::jsonb, 30, 299900, 200, 1);

-- FREE-PLAN RULES (10 minutes per session: it cuts at 10 minutes, then they can start another 10) (editable any time from the dashboard / Table Editor; apps update automatically).
--  max_minutes  : free allowance (null = unlimited)      period: 'daily' (resets each day) or 'session' (each run)
--  pro_only     : feature needs Pro            enabled=false : feature off for free users (or everyone for maintenance)
insert into public.feature_flags (key, enabled, pro_only, value, description) values
 ('free_streaming_enabled', true, false, '{"max_minutes": 10, "period": "session"}', 'Free users: live streaming allowance'),
 ('recording_enabled', true, false, '{"max_minutes": 10, "period": "session"}', 'Free users: recording allowance'),
 ('free_graphics_limit', true, false, '{"max_graphics": 1}', 'Free users: how many titles/lower thirds/tickers they can add'),
 ('advanced_streaming_enabled', true, true, '{}', 'Streaming above 720p needs Pro'),
 ('require_login_enabled', true, false, '{}', 'Users must create an account or sign in when they open the app'),
 ('pro_subscription_enabled', true, false, '{}', 'Allow Pro purchases'),
 ('multi_platform_streaming_enabled', true, false, '{}', 'Not wired in the app yet'),
 ('watermark_enabled', false, false, '{}', 'Not wired in the app yet'),
 ('promotional_banner_enabled', true, false, '{}', 'Not wired in the app yet'),
 ('maintenance_mode_enabled', false, false, '{}', 'Blocks the studio with a maintenance notice');

insert into public.app_versions (version_code, version_name, notes, is_recommended, min_supported_code)
values (4, '1.2', 'Initial registered version', true, 1);
