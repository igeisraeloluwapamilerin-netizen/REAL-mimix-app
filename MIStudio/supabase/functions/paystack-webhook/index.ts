// Deploy with:  supabase functions deploy paystack-webhook --no-verify-jwt
// Paystack calls this URL; authenticity is proven by the HMAC-SHA512 signature, not by a JWT.
import { adminClient, json, verifyAndActivate } from "../_shared/paystack.ts";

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
