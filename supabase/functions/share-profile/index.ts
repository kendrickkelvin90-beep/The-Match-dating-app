import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { S3Client, GetObjectCommand } from "npm:@aws-sdk/client-s3";
import { getSignedUrl } from "npm:@aws-sdk/s3-request-presigner";

const allowedOrigins = new Set([
  "https://match.beyondthebinarymedia.online",
  "https://the-match-datingapp.onrender.com",
]);
const json = (body: unknown, status = 200, origin = "") => new Response(JSON.stringify(body), {
  status,
  headers: {
    "Content-Type": "application/json",
    "Access-Control-Allow-Origin": origin || "https://match.beyondthebinarymedia.online",
    "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
    "Access-Control-Allow-Methods": "POST, OPTIONS",
    "Cache-Control": "no-store",
    "Vary": "Origin",
  },
});
const hex = (bytes: Uint8Array) => Array.from(bytes, b => b.toString(16).padStart(2, "0")).join("");

async function isMemberRestricted(admin: ReturnType<typeof createClient>, userId: string): Promise<boolean> {
  const { data, error } = await admin.from("member_moderation")
    .select("status,expires_at").eq("user_id", userId).maybeSingle();
  if (error) throw error;
  return data?.status === "banned" ||
    (data?.status === "suspended" && !!data.expires_at && new Date(data.expires_at).getTime() > Date.now());
}

Deno.serve(async (req: Request) => {
  const origin = req.headers.get("Origin") || "";
  if (origin && !allowedOrigins.has(origin)) return json({ error: "Origin not allowed" }, 403, origin);
  if (req.method === "OPTIONS") return new Response("ok", {
    headers: {
      "Access-Control-Allow-Origin": origin || "https://match.beyondthebinarymedia.online",
      "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
      "Access-Control-Allow-Methods": "POST, OPTIONS",
      "Vary": "Origin",
    },
  });
  if (req.method !== "POST") return json({ error: "Method not allowed" }, 405, origin);

  try {
    const url = Deno.env.get("SUPABASE_URL") || "";
    const anon = Deno.env.get("SUPABASE_ANON_KEY") || "";
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY") || "";
    if (!url || !anon || !serviceKey) return json({ error: "Share service is not configured" }, 500, origin);

    const admin = createClient(url, serviceKey, { auth: { autoRefreshToken: false, persistSession: false } });
    const body = await req.json().catch(() => ({}));
    const action = String(body?.action || "");

    if (action === "create" || action === "disable" || action === "status" || action === "get-link") {
      const authHeader = req.headers.get("Authorization") || "";
      const bearer = authHeader.replace(/^Bearer\s+/i, "");
      if (!bearer || bearer === authHeader) return json({ error: "Sign in to manage your profile link." }, 401, origin);
      const caller = createClient(url, anon, {
        auth: { autoRefreshToken: false, persistSession: false },
        global: { headers: { Authorization: authHeader } },
      });
      const { data: authData, error: authError } = await caller.auth.getUser(bearer);
      if (authError || !authData.user) return json({ error: "Your session has expired. Please sign in again." }, 401, origin);
      const userId = authData.user.id;

      if (action === "get-link") {
        const targetUserId = typeof body?.userId === "string" ? body.userId : "";
        if (!/^[0-9a-f-]{36}$/i.test(targetUserId)) return json({ error: "Invalid profile." }, 400, origin);
        const { data: share, error } = await admin.from("member_profile_shares")
          .select("token").eq("user_id", targetUserId).eq("enabled", true).maybeSingle();
        if (error) throw error;
        if (!share) return json({ error: "This member has not enabled profile sharing." }, 404, origin);
        return json({ ok: true, url: "https://match.beyondthebinarymedia.online/shared-profile.html?t=" + share.token }, 200, origin);
      }

      if (action === "status") {
        const { data: share, error } = await admin.from("member_profile_shares")
          .select("enabled").eq("user_id", userId).maybeSingle();
        if (error) throw error;
        return json({ ok: true, enabled: share?.enabled === true }, 200, origin);
      }

      if (action === "disable") {
        const { error } = await admin.from("member_profile_shares")
          .update({ enabled: false, updated_at: new Date().toISOString() }).eq("user_id", userId);
        if (error) throw error;
        return json({ ok: true, enabled: false }, 200, origin);
      }

      const { data: profile, error: profileError } = await admin.from("profiles")
        .select("id,display_name,age,bio,city,pronouns,is_verified,verification_level,profile_paused")
        .eq("id", userId).maybeSingle();
      if (profileError) throw profileError;
      if (!profile || profile.profile_paused || await isMemberRestricted(admin, userId)) {
        return json({ error: "Your profile is currently unavailable for sharing." }, 403, origin);
      }
      const { data: existing, error: existingError } = await admin.from("member_profile_shares")
        .select("token,enabled").eq("user_id", userId).maybeSingle();
      if (existingError) throw existingError;
      const token = existing?.enabled ? existing.token : hex(crypto.getRandomValues(new Uint8Array(32)));
      const { error: saveError } = await admin.from("member_profile_shares").upsert({
        user_id: userId, token, enabled: true, updated_at: new Date().toISOString(),
      }, { onConflict: "user_id" });
      if (saveError) throw saveError;
      return json({ ok: true, enabled: true, url: "https://match.beyondthebinarymedia.online/shared-profile.html?t=" + token }, 200, origin);
    }

    if (action === "resolve") {
      const token = typeof body?.token === "string" ? body.token : "";
      if (!/^[a-f0-9]{64}$/.test(token)) return json({ error: "This profile link is invalid or unavailable." }, 404, origin);
      const { data: share, error: shareError } = await admin.from("member_profile_shares")
        .select("user_id,enabled").eq("token", token).eq("enabled", true).maybeSingle();
      if (shareError) throw shareError;
      if (!share) return json({ error: "This profile link is no longer available." }, 404, origin);

      const { data: profile, error: profileError } = await admin.from("profiles")
        .select("id,display_name,age,bio,city,pronouns,is_verified,verification_level,profile_paused")
        .eq("id", share.user_id).maybeSingle();
      if (profileError) throw profileError;
      if (!profile || profile.profile_paused || await isMemberRestricted(admin, share.user_id)) {
        return json({ error: "This profile is no longer available." }, 404, origin);
      }

      const { data: photos, error: photosError } = await admin.from("profile_photos")
        .select("storage_path,position").eq("user_id", share.user_id)
        .order("position", { ascending: true }).order("id", { ascending: true }).limit(7);
      if (photosError) throw photosError;

      const photoUrls: string[] = [];
      const bucket = Deno.env.get("B2_BUCKET_NAME") || "";
      const endpoint = Deno.env.get("B2_S3_ENDPOINT") || "";
      const keyId = Deno.env.get("B2_KEY_ID") || "";
      const appKey = Deno.env.get("B2_APPLICATION_KEY") || "";
      let s3: S3Client | null = null;
      if (bucket && endpoint && keyId && appKey) {
        const host = new URL(endpoint).hostname;
        const region = Deno.env.get("B2_REGION") || host.match(/^s3\.([a-z0-9-]+)\.backblazeb2\.com$/)?.[1] || "";
        if (region) s3 = new S3Client({ region, endpoint, forcePathStyle: true, credentials: { accessKeyId: keyId, secretAccessKey: appKey } });
      }
      for (const photo of photos || []) {
        const path = String(photo.storage_path || "");
        if (path.startsWith("b2://")) {
          if (!s3 || !bucket) continue;
          const key = path.slice(5);
          if (!key.startsWith("users/") || key.includes("..") || key.includes("\\")) continue;
          const signed = await getSignedUrl(s3, new GetObjectCommand({ Bucket: bucket, Key: key }), { expiresIn: 120 });
          photoUrls.push(signed);
        } else if (path && !path.includes("..")) {
          const publicUrl = url + "/storage/v1/object/public/profile-photos/" + path.split("/").map(encodeURIComponent).join("/");
          photoUrls.push(publicUrl);
        }
      }
      return json({
        profile: {
          display_name: profile.display_name || "The Match member",
          age: profile.age,
          bio: profile.bio || "",
          city: profile.city || "",
          pronouns: profile.pronouns || "",
          verified: profile.is_verified === true || ["basic", "enhanced"].includes(profile.verification_level),
        },
        photos: photoUrls,
      }, 200, origin);
    }

    return json({ error: "Unknown action" }, 400, origin);
  } catch (error) {
    console.error("share-profile failed:", error instanceof Error ? error.message : "unknown");
    return json({ error: "We could not complete that request. Please try again." }, 500, origin);
  }
});
