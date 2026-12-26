import "jsr:@supabase/functions-js/edge-runtime.d.ts";

// Authenticated, account-scoped Firebase smoke test. This endpoint never reads
// another member's tokens and does not alter the production notification sender.
function base64Url(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}
function pemBytes(pem: string): ArrayBuffer {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const bytes = Uint8Array.from(atob(body), c => c.charCodeAt(0));
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;
}
const ALLOWED_ORIGINS = new Set([
  "https://match.beyondthebinarymedia.online",
  "https://the-match-a9g.pages.dev",
  "https://localhost",
  "capacitor://localhost",
]);
function corsHeaders(req: Request): HeadersInit {
  const origin = req.headers.get("Origin") || "";
  const allowed = ALLOWED_ORIGINS.has(origin) ||
    /^https:\/\/[a-z0-9-]+\.the-match-a9g\.pages\.dev$/.test(origin);
  return {
    ...(allowed ? { "Access-Control-Allow-Origin": origin, "Vary": "Origin" } : {}),
    "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Access-Control-Max-Age": "86400",
  };
}
function json(req: Request, body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status, headers: { ...corsHeaders(req), "Content-Type": "application/json", "Cache-Control": "no-store" },
  });
}
async function googleToken(sa: Record<string, string>) {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: sa.client_email,
    scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
    aud: sa.token_uri || "https://oauth2.googleapis.com/token",
    iat: now, exp: now + 3600,
  }));
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey("pkcs8", pemBytes(sa.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" }, false, ["sign"]);
  const sig = new Uint8Array(await crypto.subtle.sign("RSASSA-PKCS1-v1_5", key,
    new TextEncoder().encode(unsigned)));
  const response = await fetch(sa.token_uri || "https://oauth2.googleapis.com/token", {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: unsigned + "." + base64Url(sig),
    }),
  });
  if (!response.ok) throw new Error("Google auth failed (" + response.status + ").");
  return (await response.json()).access_token as string;
}
Deno.serve(async req => {
  if (req.method === "OPTIONS") return new Response(null, { status: 204, headers: corsHeaders(req) });
  if (req.method !== "POST") return json(req, { error: "POST required." }, 405);
  try {
    const auth = req.headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return json(req, { error: "Sign in required." }, 401);
    const url = Deno.env.get("SUPABASE_URL")!;
    const anon = Deno.env.get("SUPABASE_ANON_KEY")!;
    const raw = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
    if (!raw) return json(req, { error: "Firebase test credentials are missing." }, 503);
    const who = await fetch(url + "/auth/v1/user", { headers: { apikey: anon, Authorization: auth } });
    if (!who.ok) return json(req, { error: "Your sign-in session has expired." }, 401);
    const user = await who.json();
    if (typeof user.id !== "string") return json(req, { error: "Could not identify your account." }, 401);
    const payload = await req.json().catch(() => ({}));
    const requestedToken = typeof payload?.token === "string" ? payload.token.trim() : "";
    const sa = JSON.parse(raw);
    if (sa.project_id !== "the-match-c362c") return json(req, { error: "Wrong Firebase project." }, 503);
    const bearer = await googleToken(sa);
    let tokens: string[] = [];
    if (requestedToken) {
      const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(requestedToken));
      const documentId = Array.from(new Uint8Array(digest), byte => byte.toString(16).padStart(2, "0")).join("");
      const documentUrl = "https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents/pushTokens/" + documentId;
      const owned = await fetch(documentUrl, { headers: { Authorization: "Bearer " + bearer } });
      if (owned.status === 404) return json(req, { error: "This device token is not registered to your account." }, 404);
      if (!owned.ok) throw new Error("Could not verify the requested device token (" + owned.status + ").");
      const record = await owned.json();
      if (record?.fields?.user_id?.stringValue !== user.id) return json(req, { error: "This device token does not belong to the signed-in account." }, 403);
      tokens = [requestedToken];
    } else {
      const query = await fetch(
        "https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents:runQuery",
        {
          method: "POST",
          headers: { Authorization: "Bearer " + bearer, "Content-Type": "application/json" },
          body: JSON.stringify({ structuredQuery: {
            from: [{ collectionId: "pushTokens" }],
            where: { fieldFilter: {
              field: { fieldPath: "user_id" }, op: "EQUAL", value: { stringValue: user.id },
            } },
            limit: 5,
          } }),
        },
      );
      if (!query.ok) throw new Error("Could not look up your registered device (" + query.status + ").");
      const rows = await query.json();
      tokens = (Array.isArray(rows) ? rows : [])
        .map((row: any) => row?.document?.fields?.token?.stringValue)
        .filter((token: unknown): token is string => typeof token === "string" && token.length > 20);
    }
    if (!tokens.length) return json(req, { error: "No Firebase device is registered for this account. Enable notifications first." }, 404);
    let accepted = 0;
    for (const token of tokens) {
      const sent = await fetch("https://fcm.googleapis.com/v1/projects/the-match-c362c/messages:send", {
        method: "POST",
        headers: { Authorization: "Bearer " + bearer, "Content-Type": "application/json" },
        body: JSON.stringify({ message: {
          token,
          notification: {
            title: "The Match — Firebase test",
            body: "Your Android device received one test push.",
          },
          android: {
            priority: "HIGH",
            notification: {
              channel_id: "general",
              icon: "ic_stat_notification",
              color: "#C9A24B",
            },
          },
          data: {
            action_url: "/",
            type: "firebase_test",
            title: "The Match — Firebase test",
            body: "Your Android device received one test push.",
          },
          webpush: {
            fcm_options: { link: "https://match.beyondthebinarymedia.online/" },
            notification: {
              icon: "https://match.beyondthebinarymedia.online/icons/notification-icon-192.png",
              badge: "https://match.beyondthebinarymedia.online/icons/notification-badge-96.png",
            },
          },
        } }),
      });
      if (sent.ok) accepted++;
      else console.error("FCM rejected this account's token:", sent.status, (await sent.text()).slice(0, 300));
    }
    if (!accepted) return json(req, { error: "Firebase did not accept the test for this account's registered device." }, 502);
    return json(req, { success: true, accepted, message: "Firebase accepted a test push for this account only." });
  } catch (error) {
    console.error("Account-only Firebase test failed:", error);
    return json(req, { error: "The account-only Firebase test could not be completed." }, 500);
  }
});
