import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const corsHeaders = {
  "Access-Control-Allow-Origin": "https://match.beyondthebinarymedia.online",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function reply(body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

function base64Url(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function pemBytes(pem: string): Uint8Array {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  return Uint8Array.from(atob(body), (character) => character.charCodeAt(0));
}

async function getGoogleAccessToken(serviceAccount: Record<string, string>): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/datastore",
    aud: serviceAccount.token_uri || "https://oauth2.googleapis.com/token",
    iat: now,
    exp: now + 3600,
  }));
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    pemBytes(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5",
    key,
    new TextEncoder().encode(unsigned),
  ));
  const assertion = unsigned + "." + base64Url(signature);
  const response = await fetch(serviceAccount.token_uri || "https://oauth2.googleapis.com/token", {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion,
    }),
  });
  if (!response.ok) throw new Error("Google service authentication failed: " + response.status);
  const result = await response.json();
  return result.access_token;
}

async function tokenDocumentId(token: string): Promise<string> {
  const digest = await crypto.subtle.digest("SHA-256", new TextEncoder().encode(token));
  return Array.from(new Uint8Array(digest), (byte) => byte.toString(16).padStart(2, "0")).join("");
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return reply({ error: "Method not allowed." }, 405);

  try {
    const authorization = req.headers.get("Authorization") || "";
    if (!authorization.startsWith("Bearer ")) return reply({ error: "Sign-in required." }, 401);

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceAccountJson = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
    if (!supabaseUrl || !anonKey || !serviceAccountJson) {
      return reply({ error: "Push registration is not configured on the server." }, 503);
    }

    const userResponse = await fetch(supabaseUrl + "/auth/v1/user", {
      headers: { apikey: anonKey, Authorization: authorization },
    });
    if (!userResponse.ok) return reply({ error: "Invalid or expired sign-in." }, 401);
    const user = await userResponse.json();
    if (typeof user?.id !== "string") return reply({ error: "Could not identify signed-in member." }, 401);

    const payload = await req.json();
    const token = typeof payload?.token === "string" ? payload.token.trim() : "";
    const action = payload?.action === "remove" ? "remove" : "register";
    const platform = payload?.platform === "android" ? "android" : "web";
    if (!token || token.length > 8192 || token.length < 20) {
      return reply({ error: "A valid Firebase registration token is required." }, 400);
    }

    const serviceAccount = JSON.parse(serviceAccountJson);
    if (serviceAccount.project_id !== "the-match-c362c" || !serviceAccount.private_key || !serviceAccount.client_email) {
      return reply({ error: "Firebase server credentials do not match The Match project." }, 503);
    }
    const accessToken = await getGoogleAccessToken(serviceAccount);
    const documentId = await tokenDocumentId(token);
    const documentUrl = "https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents/pushTokens/" + documentId;

    if (action === "remove") {
      const deleted = await fetch(documentUrl, {
        method: "DELETE",
        headers: { Authorization: "Bearer " + accessToken },
      });
      if (!deleted.ok && deleted.status !== 404) {
        throw new Error("Could not remove device registration: " + deleted.status);
      }
      return reply({ success: true, removed: true });
    }

    const stored = await fetch(documentUrl, {
      method: "PATCH",
      headers: {
        Authorization: "Bearer " + accessToken,
        "Content-Type": "application/json",
      },
      body: JSON.stringify({
        fields: {
          user_id: { stringValue: user.id },
          token: { stringValue: token },
          platform: { stringValue: platform },
          updated_at: { timestampValue: new Date().toISOString() },
        },
      }),
    });
    if (!stored.ok) {
      const detail = (await stored.text()).slice(0, 300);
      throw new Error("Firestore token registration failed: " + stored.status + " " + detail);
    }
    return reply({ success: true, registered: true, platform });
  } catch (error) {
    console.error("Push token registration failed:", error);
    return reply({ error: "Could not register this device for push notifications." }, 500);
  }
});
