-- Run once in Supabase SQL Editor. Saves each new user's full name in the profiles table.
alter table public.profiles add column if not exists full_name text;

create or replace function public.handle_new_user() returns trigger
language plpgsql security definer set search_path = public as $$
begin
  insert into public.profiles (user_id, email, full_name)
  values (new.id, new.email, nullif(new.raw_user_meta_data->>'full_name', ''))
  on conflict do nothing;
  return new;
end $$;

-- Fill in names for accounts that already exist.
update public.profiles p set full_name = nullif(u.raw_user_meta_data->>'full_name', '')
from auth.users u where u.id = p.user_id and p.full_name is null;
