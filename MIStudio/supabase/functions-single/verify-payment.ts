import { createClient, SupabaseClient } from "https://esm.sh/@supabase/supabase-js@2.45.4";

// ---- shared helpers ----

export function adminClient(): SupabaseClient {
  return createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!, {
    auth: { persistSession: false },
  });
}

export function json(body: unknown, status = 200): Response {
  return new Response(JSON.stringify(body), { status, headers: { "Content-Type": "application/json" } });
}

/**
 * Asks Paystack directly (server to server) whether the reference was paid, then checks that the
 * currency and exact amount match the transaction we created. Only then is Pro activated.
 * Safe to call many times (webhook + app return): activation is idempotent in the database.
 */
export async function verifyAndActivate(admin: SupabaseClient, reference: string) {
  const { data: tx } = await admin.from("payment_transactions").select("*")
    .eq("gateway", "paystack").eq("reference", reference).maybeSingle();
  if (!tx) return { ok: false, reason: "unknown_reference" };
  if (tx.status === "success") return { ok: true, already: true };

  const res = await fetch(`https://api.paystack.co/transaction/verify/${encodeURIComponent(reference)}`, {
    headers: { Authorization: `Bearer ${Deno.env.get("PAYSTACK_SECRET_KEY")}` },
  });
  const body = await res.json().catch(() => null);
  if (!res.ok || !body?.status || !body.data) return { ok: false, reason: "gateway_error" };
  const d = body.data;

  if (d.status !== "success") {
    if (d.status === "failed" || d.status === "abandoned") {
      await admin.from("payment_transactions").update({ status: d.status, gateway_response: d })
        .eq("id", tx.id).eq("status", "pending");
    }
    return { ok: false, reason: d.status };
  }
  if (String(d.currency).toUpperCase() !== tx.currency || Number(d.amount) !== Number(tx.amount_minor)) {
    await admin.from("payment_transactions").update({ status: "failed", gateway_response: { mismatch: true, gateway: d } })
      .eq("id", tx.id).eq("status", "pending");
    return { ok: false, reason: "amount_or_currency_mismatch" };
  }
  await admin.from("payment_transactions").update({ gateway_response: d }).eq("id", tx.id);
  const { data, error } = await admin.rpc("activate_paid_transaction", { p_reference: reference });
  if (error) return { ok: false, reason: "activation_error" };
  return { ok: true, ...data };
}

// ---- function ----
// Deploy WITH JWT verification. The app calls this when the user returns from the payment page.

Deno.serve(async (req) => {
  const userClient = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: req.headers.get("Authorization") ?? "" } },
  });
  const { data: u } = await userClient.auth.getUser();
  if (!u?.user) return json({ error: "unauthorized" }, 401);
  const { reference } = await req.json().catch(() => ({}));
  if (!reference) return json({ error: "bad_request" }, 400);

  const admin = adminClient();
  const { data: tx } = await admin.from("payment_transactions").select("user_id").eq("reference", reference).maybeSingle();
  if (!tx || tx.user_id !== u.user.id) return json({ error: "not_found" }, 404); // users can only verify their own payments
  return json(await verifyAndActivate(admin, reference));
});
