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
// Deploy with:  supabase functions deploy paystack-webhook --no-verify-jwt
// Paystack calls this URL; authenticity is proven by the HMAC-SHA512 signature, not by a JWT.

async function hmacSha512Hex(secret: string, message: string): Promise<string> {
  const key = await crypto.subtle.importKey("raw", new TextEncoder().encode(secret),
    { name: "HMAC", hash: "SHA-512" }, false, ["sign"]);
  const sig = await crypto.subtle.sign("HMAC", key, new TextEncoder().encode(message));
  return Array.from(new Uint8Array(sig)).map((b) => b.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req) => {
  if (req.method !== "POST") return json({ error: "method_not_allowed" }, 405);
  const raw = await req.text();
  const expected = await hmacSha512Hex(Deno.env.get("PAYSTACK_SECRET_KEY")!, raw);
  if (expected !== req.headers.get("x-paystack-signature")) return json({ error: "bad_signature" }, 401);

  const event = JSON.parse(raw);
  if (event.event === "charge.success" && event.data?.reference) {
    // Never trust the webhook body for amounts: re-verify with Paystack and compare to our own record.
    await verifyAndActivate(adminClient(), event.data.reference);
  }
  return json({ received: true });
});
