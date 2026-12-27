// Deploy WITH JWT verification (default). Called by the app when a logged-in user taps SUBSCRIBE.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.45.4";
import { adminClient, json } from "../_shared/paystack.ts";

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);

  const userClient = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: req.headers.get("Authorization") ?? "" } },
  });
  const { data: u } = await userClient.auth.getUser();
  const user = u?.user;
  if (!user?.email) return json({ error: "unauthorized" }, 401);

  const { plan_code, currency, accepted_amount_minor } = await req.json().catch(() => ({}));
  const cur = String(currency ?? "").toUpperCase();
  if (!plan_code || !["NGN", "USD"].includes(cur) || !Number.isInteger(accepted_amount_minor)) {
    return json({ error: "bad_request" }, 400);
  }

  const admin = adminClient();
  const { data: profile } = await admin.from("profiles").select("suspended").eq("user_id", user.id).maybeSingle();
  if (profile?.suspended) return json({ error: "account_suspended" }, 403);

  const { data: flag } = await admin.from("feature_flags").select("enabled").eq("key", "pro_subscription_enabled").maybeSingle();
  if (flag && !flag.enabled) return json({ error: "subscriptions_unavailable" }, 403);

  const { data: plan } = await admin.from("subscription_plans").select("*").eq("code", plan_code).eq("is_active", true).maybeSingle();
  if (!plan) return json({ error: "plan_unavailable" }, 404);

  const { data: price } = await admin.rpc("plan_price_minor", { p_plan_id: plan.id, p_currency: cur });
  if (!price) return json({ error: "currency_unavailable" }, 400);

  // The user must have seen and accepted the CURRENT price. If it changed, tell the app to show it again.
  if (Number(price) !== accepted_amount_minor) {
    return json({ error: "price_changed", currency: cur, current_amount_minor: Number(price) }, 409);
  }

  const reference = `MIMIX-${crypto.randomUUID().replaceAll("-", "").slice(0, 20).toUpperCase()}`;
  const { error: insErr } = await admin.from("payment_transactions").insert({
    user_id: user.id, plan_id: plan.id, gateway: "paystack", reference, currency: cur,
    amount_minor: price, duration_days: plan.duration_days,
    terms_snapshot: { plan_code: plan.code, plan_name: plan.name, benefits: plan.benefits,
      duration_days: plan.duration_days, amount_minor: price, currency: cur, accepted_by_user: true },
  });
  if (insErr) return json({ error: "could_not_create_transaction" }, 500);

  const res = await fetch("https://api.paystack.co/transaction/initialize", {
    method: "POST",
    headers: { Authorization: `Bearer ${Deno.env.get("PAYSTACK_SECRET_KEY")}`, "Content-Type": "application/json" },
    body: JSON.stringify({
      email: user.email, amount: Number(price), currency: cur, reference,
      callback_url: Deno.env.get("PAYMENT_CALLBACK_URL") || undefined,
      metadata: { user_id: user.id, plan_code: plan.code },
    }),
  });
  const body = await res.json().catch(() => null);
  if (!res.ok || !body?.status) {
    await admin.from("payment_transactions").update({ status: "failed", gateway_response: body }).eq("reference", reference);
    return json({ error: "gateway_error", detail: body?.message ?? null }, 502);
  }
  return json({ reference, authorization_url: body.data.authorization_url, currency: cur, amount_minor: Number(price) });
});
