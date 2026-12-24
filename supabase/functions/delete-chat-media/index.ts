import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { S3Client, DeleteObjectCommand } from "npm:@aws-sdk/client-s3";

const allowedOrigins = new Set([
  "https://match.beyondthebinarymedia.online",
  "https://chat-media.the-match-a9g.pages.dev",
]);

function corsHeaders(req: Request) {
  const origin = req.headers.get("Origin") || "";
  const allowed = !origin || allowedOrigins.has(origin);
  return {
    allowed,
    headers: {
      ...(origin && allowed ? { "Access-Control-Allow-Origin": origin } : {}),
      "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
      "Access-Control-Allow-Methods": "POST, OPTIONS",
      "Vary": "Origin",
    },
  };
}

function json(body: Record<string, unknown>, status: number, headers: Record<string, string>) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...headers, "Content-Type": "application/json", "Cache-Control": "no-store" },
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

function createB2Client() {
  const endpoint = Deno.env.get("B2_S3_ENDPOINT") || "";
  const keyId = Deno.env.get("B2_KEY_ID") || "";
  const appKey = Deno.env.get("B2_APPLICATION_KEY") || "";
  if (!endpoint || !keyId || !appKey) throw new Error("B2 media deletion is not configured.");
  const host = new URL(endpoint).hostname;
  const region = Deno.env.get("B2_REGION") ||
    host.match(/^s3\.([a-z0-9-]+)\.backblazeb2\.com$/)?.[1];
  if (!region) throw new Error("B2 region is not configured.");
  return new S3Client({
    region,
    endpoint,
    forcePathStyle: true,
    credentials: { accessKeyId: keyId, secretAccessKey: appKey },
  });
}

Deno.serve(async (req: Request) => {
  const cors = corsHeaders(req);
  if (!cors.allowed) return json({ error: "Origin not allowed." }, 403, cors.headers);
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors.headers });
  if (req.method !== "POST") return json({ error: "Use POST." }, 405, cors.headers);

  try {
    const authorization = req.headers.get("Authorization") || "";
    const token = authorization.replace(/^Bearer\s+/i, "");
    if (!token || token === authorization) return json({ error: "Sign in first." }, 401, cors.headers);

    const url = Deno.env.get("SUPABASE_URL") || "";
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY") || "";
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
    if (!url || !anonKey || !serviceKey) {
      return json({ error: "Chat media deletion is not configured." }, 500, cors.headers);
    }

    const caller = createClient(url, anonKey, {
      auth: { autoRefreshToken: false, persistSession: false },
      global: { headers: { Authorization: `Bearer ${token}` } },
    });
    const { data: authData, error: authError } = await caller.auth.getUser(token);
    if (authError || !authData.user) return json({ error: "Your session is invalid. Sign in again." }, 401, cors.headers);
    if (isAdvertiserSession(token)) return json({ error: "Advertiser accounts cannot access member chat media." }, 403, cors.headers);

    const body = await req.json().catch(() => null) as { media_id?: unknown } | null;
    const mediaId = typeof body?.media_id === "string" ? body.media_id : "";
    if (!mediaId) return json({ error: "A media ID is required." }, 400, cors.headers);

    const admin = createClient(url, serviceKey, {
      auth: { autoRefreshToken: false, persistSession: false },
    });
    const { data: media, error: mediaError } = await admin
      .from("chat_media")
      .select("id,sender_id,receiver_id,storage_path,deleted_at,deleted_by")
      .eq("id", mediaId)
      .maybeSingle();

    if (mediaError) {
      console.error("Could not inspect chat media for deletion:", mediaError.message);
      return json({ error: "Could not delete this media." }, 500, cors.headers);
    }
    if (!media || media.sender_id !== authData.user.id) {
      return json({ error: "Only the sender can delete media for everyone." }, 403, cors.headers);
    }

    // This authenticated RPC enforces the conversation and 15-minute rules,
    // and leaves a tombstone so both participants see that the media was deleted.
    const { data: marked, error: markError } = await caller.rpc(
      "mark_chat_media_deleted_for_everyone",
      { p_media_id: mediaId },
    );
    if (markError || !marked?.length || typeof marked[0].storage_path !== "string") {
      return json({ error: markError?.message || "Could not mark this media as deleted." }, 409, cors.headers);
    }

    const storagePath = marked[0].storage_path as string;
    if (storagePath.startsWith("b2://")) {
      const objectKey = storagePath.slice(5);
      const expectedPrefix = `users/${media.sender_id}/chat_media/`;
      if (!objectKey.startsWith(expectedPrefix) || objectKey.includes("..") ||
          objectKey.includes("\\") || objectKey.length > 500) {
        return json({ error: "Media storage reference is invalid. The message is hidden, but storage cleanup needs review." }, 500, cors.headers);
      }
      const bucket = Deno.env.get("B2_BUCKET_NAME") || "";
      if (!bucket) return json({ error: "B2 bucket is not configured. The message is hidden; retry cleanup later." }, 500, cors.headers);
      const s3 = createB2Client();
      await s3.send(new DeleteObjectCommand({ Bucket: bucket, Key: objectKey }));
    } else {
      const { error: storageError } = await admin.storage.from("chat-media").remove([storagePath]);
      if (storageError) {
        console.error("Legacy chat media storage deletion failed:", storageError.message);
        return json({ error: "The message is hidden, but its stored file could not be removed yet." }, 500, cors.headers);
      }
    }

    return json({ ok: true }, 200, cors.headers);
  } catch (error) {
    console.error("Chat media deletion failed:", error instanceof Error ? error.message : "Unknown error");
    return json({ error: "Could not delete this media. Please try again." }, 500, cors.headers);
  }
});
