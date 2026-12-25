import "jsr:@supabase/functions-js/edge-runtime.d.ts";

function corsHeaders(req: Request) {
  const origin = req.headers.get("Origin") || "";
  let allowedOrigin = "";
  try {
    const parsed = new URL(origin);
    if (
      parsed.origin === "https://localhost" ||
      parsed.protocol === "capacitor:" && parsed.hostname === "localhost" ||
      parsed.protocol === "https:" && (
        parsed.origin === "https://match.beyondthebinarymedia.online" ||
        parsed.hostname.endsWith(".the-match-a9g.pages.dev")
      )
    ) allowedOrigin = parsed.origin;
  } catch {
    // Requests without a valid browser origin are not granted CORS access.
  }
  return {
    ...(allowedOrigin ? { "Access-Control-Allow-Origin": allowedOrigin, "Vary": "Origin" } : {}),
    "Access-Control-Allow-Headers": "authorization, apikey, content-type",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
  };
}

function reply(req: Request, body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders(req), "Content-Type": "application/json" },
  });
}

function base64Url(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function pemBytes(pem: string): ArrayBuffer {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const bytes = Uint8Array.from(atob(body), (character) => character.charCodeAt(0));
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;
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
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders(req) });
  if (req.method !== "POST") return reply(req, { error: "Method not allowed." }, 405);

  try {
    const authorization = req.headers.get("Authorization") || "";
    if (!authorization.startsWith("Bearer ")) return reply(req, { error: "Sign-in required." }, 401);

    const supabaseUrl = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceAccountJson = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
    if (!supabaseUrl || !anonKey || !serviceAccountJson) {
      return reply(req, { error: "Push registration is not configured on the server." }, 503);
    }

    const userResponse = await fetch(supabaseUrl + "/auth/v1/user", {
      headers: { apikey: anonKey, Authorization: authorization },
    });
    if (!userResponse.ok) return reply(req, { error: "Invalid or expired sign-in." }, 401);
    const user = await userResponse.json();
    if (typeof user?.id !== "string") return reply(req, { error: "Could not identify signed-in member." }, 401);

    const payload = await req.json();
    const token = typeof payload?.token === "string" ? payload.token.trim() : "";
    const action = payload?.action === "remove" ? "remove" : "register";
    const platform = payload?.platform === "android" ? "android" : "web";
    const rawDeviceId = typeof payload?.device_id === "string" ? payload.device_id.trim() : "";
    const deviceId = /^[0-9a-f]{8}-[0-9a-f]{4}-[1-8][0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}$/i.test(rawDeviceId) ? rawDeviceId : "";
    const requestOrigin = req.headers.get("Origin") || "";
    const sourceOrigin = platform === "android"
      ? "capacitor://localhost"
      : (requestOrigin.startsWith("https://") ? requestOrigin : "");
    const rawOneSignalId = typeof payload?.onesignal_subscription_id === "string"
      ? payload.onesignal_subscription_id.trim()
      : "";
    const oneSignalSubscriptionId = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(rawOneSignalId)
      ? rawOneSignalId
      : "";
    if (!token || token.length > 8192 || token.length < 20) {
      return reply(req, { error: "A valid Firebase registration token is required." }, 400);
    }
    if (platform === "android" && !deviceId) {
      return reply(req, { error: "A valid Android installation ID is required." }, 400);
    }

    const serviceAccount = JSON.parse(serviceAccountJson);
    if (serviceAccount.project_id !== "the-match-c362c" || !serviceAccount.private_key || !serviceAccount.client_email) {
      return reply(req, { error: "Firebase server credentials do not match The Match project." }, 503);
    }
    const accessToken = await getGoogleAccessToken(serviceAccount);
    const documentId = await tokenDocumentId(token);
    const documentUrl = "https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents/pushTokens/" + documentId;

    if (action === "remove") {
      const existing = await fetch(documentUrl, {
        headers: { Authorization: "Bearer " + accessToken },
      });
      if (existing.status === 404) return reply(req, { success: true, removed: true });
      if (!existing.ok) throw new Error("Could not verify device ownership: " + existing.status);
      const existingDocument = await existing.json();
      const ownerId = existingDocument?.fields?.user_id?.stringValue;
      if (ownerId !== user.id) return reply(req, { error: "This device registration does not belong to the signed-in member." }, 403);
      const deleted = await fetch(documentUrl, {
        method: "DELETE",
        headers: { Authorization: "Bearer " + accessToken },
      });
      if (!deleted.ok && deleted.status !== 404) {
        throw new Error("Could not remove device registration: " + deleted.status);
      }
      return reply(req, { success: true, removed: true });
    }

    // Remove older tokens only for this signed-in member and this Android installation.
    if (platform === "android" && deviceId) {
      const queryResponse = await fetch("https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents:runQuery", {
        method: "POST",
        headers: { Authorization: "Bearer " + accessToken, "Content-Type": "application/json" },
        body: JSON.stringify({ structuredQuery: {
          from: [{ collectionId: "pushTokens" }],
          where: { compositeFilter: { op: "AND", filters: [
            { fieldFilter: { field: { fieldPath: "user_id" }, op: "EQUAL", value: { stringValue: user.id } } },
            { fieldFilter: { field: { fieldPath: "device_id" }, op: "EQUAL", value: { stringValue: deviceId } } }
          ] } }
        } })
      });
      if (!queryResponse.ok) throw new Error("Could not check this Android installation's existing token: " + queryResponse.status);
      const existingRows = await queryResponse.json();
      const oldDocuments = Array.isArray(existingRows) ? existingRows.map((row: any) => row?.document).filter(Boolean) : [];
      for (const oldDocument of oldDocuments) {
        if (oldDocument?.name && oldDocument.name !== documentUrl) {
          const removed = await fetch("https://firestore.googleapis.com/v1/" + oldDocument.name, {
            method: "DELETE", headers: { Authorization: "Bearer " + accessToken }
          });
          if (!removed.ok && removed.status !== 404) throw new Error("Could not replace an older token for this installation: " + removed.status);
        }
      }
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
          device_id: { stringValue: deviceId },
          origin: { stringValue: sourceOrigin },
          onesignal_subscription_id: { stringValue: oneSignalSubscriptionId },
          updated_at: { timestampValue: new Date().toISOString() },
        },
      }),
    });
    if (!stored.ok) {
      const detail = (await stored.text()).slice(0, 300);
      throw new Error("Firestore token registration failed: " + stored.status + " " + detail);
    }
    return reply(req, { success: true, registered: true, platform });
  } catch (error) {
    console.error("Push token registration failed:", error);
    return reply(req, { error: "Could not register this device for push notifications." }, 500);
  }
});
