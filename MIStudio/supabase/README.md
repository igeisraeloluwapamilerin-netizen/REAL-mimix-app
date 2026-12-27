# MI MIX backend setup (Supabase + Paystack)

## 1. Create the Supabase project
1. supabase.com -> New project. Note the **Project URL** and **anon public key** (Settings -> API). The anon key is public; the **service_role key must never go in the app or on GitHub**.
2. SQL Editor -> paste `migrations/001_mimix_business_system.sql` -> Run.
3. Authentication -> Providers: keep Email enabled.

## 2. Make yourself the first owner (only way to add an admin)
Sign up once with your email (through the app or Authentication -> Users -> Add user), then in the SQL Editor:

    insert into public.admin_users (user_id, role)
    select id, 'owner' from auth.users where email = 'YOUR_EMAIL_HERE';

Nobody can add themselves: the table has no insert policy for app users.

## 3. Change prices without touching phones (until the dashboard exists)
Table Editor -> subscription_plans -> row `pro` -> edit `price_ngn_kobo` (N5,000 = 500000) or `price_usd_cents` ($2.00 = 200, the default). The config version bumps automatically.

## 4. Paystack
1. Create a Paystack account (Nigerian business). Dashboard -> Settings -> API Keys: copy the **secret key** (test key first: `sk_test_...`).
2. Confirm **USD** is enabled for your account (Settings -> Preferences / Payment channels, or ask Paystack support). Without it, USD checkout returns a gateway error.
3. Settings -> API Keys & Webhooks -> Webhook URL: `https://<PROJECT_REF>.supabase.co/functions/v1/paystack-webhook`

## 5. Deploy the Edge Functions (Supabase CLI)
    supabase login
    supabase link --project-ref <PROJECT_REF>
    supabase secrets set PAYSTACK_SECRET_KEY=sk_test_xxx PAYMENT_CALLBACK_URL=https://your-site/payment-done
    supabase functions deploy create-checkout
    supabase functions deploy verify-payment
    supabase functions deploy paystack-webhook --no-verify-jwt
(SUPABASE_URL, SUPABASE_ANON_KEY and SUPABASE_SERVICE_ROLE_KEY are provided to functions automatically.)

## 6. Connect the app
Open `app/src/main/java/com/mediaisrael/mistudio/Business.kt` and fill `SUPABASE_URL` and `SUPABASE_ANON_KEY` (public values only), then build. While they are empty the app behaves exactly as before (nothing locked).
In Supabase -> Authentication -> Sign In / Providers -> Email, turn OFF "Confirm email" so new users can sign in immediately.

## Free-plan rules (table `feature_flags`, column `value`)
- `free_streaming_enabled` / `recording_enabled`: `{"max_minutes": 10, "period": "daily"}` (use "session" to give 10 minutes per run instead).
- `free_graphics_limit`: `{"max_graphics": 1}`.
- `advanced_streaming_enabled` with `pro_only = true`: free users are capped at 720p.
- `maintenance_mode_enabled`: set `enabled = true` to block the studio with a notice.

## Status
Test everything with Paystack test keys before switching to live keys.

## 7. Account deletion (required by Google Play)
1. SQL Editor -> paste `migrations/006_account_deletion.sql` -> Run (once).
2. Deploy the new function (keep JWT verification ON):
       supabase functions deploy delete-account
   Or in the dashboard: Edge Functions -> New function -> name `delete-account` -> paste `functions-single/delete-account.ts` -> Deploy.
3. In the app: sign in, open the account screen, tap DELETE MY ACCOUNT and confirm.
