-- Run once in Supabase SQL Editor. Lets a user delete their account while the payment records are kept
-- for your accounting (the records stay, but are no longer linked to a person).
alter table public.payment_transactions alter column user_id drop not null;
alter table public.payment_transactions drop constraint if exists payment_transactions_user_id_fkey;
alter table public.payment_transactions
  add constraint payment_transactions_user_id_fkey
  foreign key (user_id) references auth.users(id) on delete set null;
