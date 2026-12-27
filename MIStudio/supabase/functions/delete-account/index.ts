// Deploy WITH JWT verification. The app calls this when the signed-in user taps "Delete my account".
// Google Play requires that people who create an account in the app can delete it again.
import { createClient } from "https://esm.sh/@supabase/supabase-js@2.45.4";
import { adminClient, json } from "../_shared/paystack.ts";

Deno.serve(async (req) => {
  const userClient = createClient(Deno.env.get("SUPABASE_URL")!, Deno.env.get("SUPABASE_ANON_KEY")!, {
    global: { headers: { Authorization: req.headers.get("Authorization") ?? "" } },
  });
  const { data: u } = await userClient.auth.getUser();
  if (!u?.user) return json({ error: "unauthorized" }, 401);

  // Only ever deletes the account that belongs to the signed-in token.
  const admin = adminClient();
  const { error } = await admin.auth.admin.deleteUser(u.user.id);
  if (error) return json({ error: "delete_failed", detail: error.message }, 500);
  return json({ ok: true });
});
