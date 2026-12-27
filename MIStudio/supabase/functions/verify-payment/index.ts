// Deploy WITH JWT verification. The app calls this when the user returns from the payment page.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.45.4";
import { adminClient, json, verifyAndActivate } from "../_shared/paystack.ts";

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
