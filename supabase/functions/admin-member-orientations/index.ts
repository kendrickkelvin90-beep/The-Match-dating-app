import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

function corsFor(req: Request) {
  const origin = req.headers.get("Origin");
  const configured = (Deno.env.get("APP_ALLOWED_ORIGINS") || "https://match.beyondthebinarymedia.online")
    .split(",").map(value => value.trim()).filter(Boolean);
  const allowedOrigin = origin && configured.includes(origin) ? origin : "";
  return {
    "Access-Control-Allow-Origin": allowedOrigin,
    "Access-Control-Allow-Headers": "authorization, x-client-info, apikey, content-type",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Vary": "Origin",
  };
}

function json(body: unknown, status = 200, cors: Record<string, string> = {}) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...cors, "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}

function isAdvertiserSession(token: string): boolean {
  try {
    const segment = token.split(".")[1];
    if (!segment) return false;
    const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
    const payload = JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
    return payload.role === "anon" && payload.user_role === "advertiser";
  } catch {
    return false;
  }
}

Deno.serve(async (req: Request) => {
  const cors = corsFor(req);
  const origin = req.headers.get("Origin");
  if (origin && !cors["Access-Control-Allow-Origin"]) {
    return json({ error: "Origin not allowed" }, 403, { "Vary": "Origin" });
  }
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405, cors);

  try {
    const url = Deno.env.get("SUPABASE_URL");
    const anon = Deno.env.get("SUPABASE_ANON_KEY");
    const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    const authHeader = req.headers.get("Authorization") || "";
    const token = authHeader.replace(/^Bearer\\s+/i, "");
    if (!url || !anon || !service || !token || token === authHeader) {
      return json({ error: "Authentication or server configuration is missing." }, 401, cors);
    }

    const caller = createClient(url, anon, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { headers: { Authorization: `Bearer ${token}` } },
    });
    const { data: userData, error: userError } = await caller.auth.getUser(token);
    if (userError || !userData.user) return json({ error: "Your session is invalid. Please sign in again." }, 401, cors);
    if (isAdvertiserSession(token)) return json({ error: "Advertiser accounts cannot view Match member identity details." }, 403, cors);

    const { data: isAdmin, error: adminCheckError } = await caller.rpc("is_match_admin");
    if (adminCheckError || isAdmin !== true) return json({ error: "Admin access denied." }, 403, cors);

    const body = await req.json().catch(() => null) as { user_ids?: unknown } | null;
    if (!body || !Array.isArray(body.user_ids) || body.user_ids.length > 50) {
      return json({ error: "Provide up to 50 member IDs." }, 400, cors);
    }
    const ids = [...new Set(body.user_ids.filter((id): id is string =>
      typeof id === "string" && /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(id)
    ))];
    if (ids.length !== body.user_ids.length) return json({ error: "One or more member IDs are invalid." }, 400, cors);
    if (!ids.length) return json({ orientations: [] }, 200, cors);

    const admin = createClient(url, service, {
      auth: { autoRefreshToken: false, persistSession: false },
    });
    // Select only the orientation answer from the private onboarding JSON.
    // Never return the rest of the onboarding answers (phone, recovery email, etc.).
    const { data, error } = await admin.from("member_onboarding")
      .select("user_id,sexual_orientation:answers->>sexual_orientation")
      .in("user_id", ids);
    if (error) {
      console.error("Admin orientation lookup failed:", error.message);
      return json({ error: "Could not load member orientation details." }, 500, cors);
    }

    const orientations = (data || []).map(row => ({
      user_id: row.user_id,
      sexual_orientation: typeof row.sexual_orientation === "string" ? row.sexual_orientation : "",
    }));
    return json({ orientations }, 200, cors);
  } catch (error) {
    console.error("Admin orientation endpoint failed:", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Could not load member orientation details." }, 500, cors);
  }
});
