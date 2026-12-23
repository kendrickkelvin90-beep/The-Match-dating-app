import { createClient } from "npm:@supabase/supabase-js@2";
import { S3Client, DeleteObjectCommand } from "npm:@aws-sdk/client-s3";

const corsHeaders = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
};

function response(body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { ...corsHeaders, "Content-Type": "application/json" },
  });
}

function storagePath(value: unknown, bucket: string): string | null {
  if (typeof value !== "string" || !value.trim()) return null;
  const raw = value.trim();
  // B2 objects are removed through the S3 API, never Supabase Storage.
  if (raw.startsWith("b2://")) return null;
  const markers = [
    "/storage/v1/object/public/" + bucket + "/",
    "/storage/v1/object/sign/" + bucket + "/",
    "/storage/v1/object/authenticated/" + bucket + "/",
  ];
  for (const marker of markers) {
    const index = raw.indexOf(marker);
    if (index >= 0) {
      const path = raw.slice(index + marker.length).split("?")[0];
      try { return decodeURIComponent(path); } catch { return path; }
    }
  }
  if (!raw.startsWith("http://") && !raw.startsWith("https://")) {
    return raw.replace(/^[/]+/, "");
  }
  return null;
}

function b2ObjectKey(value: unknown, userId: string): string | null {
  if (typeof value !== "string" || !value.trim()) return null;
  const raw = value.trim();
  if (!raw.startsWith("b2://")) return null;
  const key = raw.slice("b2://".length);
  if (!key.startsWith(`users/${userId}/`) || key.split("/").includes("..") || key.includes("\\")) {
    throw new Error("A stored B2 media path did not belong to the deleting account.");
  }
  return key;
}

function isAdvertiserSession(token: string): boolean {
  try {
    const segment = token.split(".")[1];
    if (!segment) return false;
    const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
    const payload = JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
    return payload.role === "anon" && payload.user_role === "advertiser";
  } catch { return false; }
}

function makeB2Client() {
  const keyId = Deno.env.get("B2_KEY_ID");
  const applicationKey = Deno.env.get("B2_APPLICATION_KEY");
  const bucket = Deno.env.get("B2_BUCKET_NAME");
  const endpoint = Deno.env.get("B2_S3_ENDPOINT");
  if (!keyId || !applicationKey || !bucket || !endpoint) {
    throw new Error("Backblaze account deletion is not configured.");
  }
  let endpointRegion: string | undefined;
  try {
    const host = new URL(endpoint).hostname.toLowerCase();
    endpointRegion = /^s3\.([a-z0-9-]+)\.backblazeb2\.com$/.exec(host)?.[1];
  } catch {
    throw new Error("The Backblaze S3 endpoint is invalid.");
  }
  const region = Deno.env.get("B2_REGION") || endpointRegion || "us-east-005";
  return {
    bucket,
    client: new S3Client({
      region,
      endpoint,
      forcePathStyle: true,
      credentials: { accessKeyId: keyId, secretAccessKey: applicationKey },
    }),
  };
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: corsHeaders });
  if (req.method !== "POST") return response({ error: "Use POST." }, 405);

  try {
    const authHeader = req.headers.get("Authorization") || "";
    const token = authHeader.replace(/^Bearer\s+/i, "");
    if (!token || token === authHeader) return response({ error: "Sign in first." }, 401);

    const url = Deno.env.get("SUPABASE_URL");
    const anonKey = Deno.env.get("SUPABASE_ANON_KEY");
    const serviceKey = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!url || !anonKey || !serviceKey) {
      console.error("Missing required Supabase function environment variables.");
      return response({ error: "Account deletion is temporarily unavailable." }, 500);
    }

    const userClient = createClient(url, anonKey, {
      auth: { persistSession: false, autoRefreshToken: false },
      global: { headers: { Authorization: "Bearer " + token } },
    });
    const { data: userData, error: userError } = await userClient.auth.getUser(token);
    if (userError || !userData.user) return response({ error: "Your session is invalid. Sign in again." }, 401);
    if (isAdvertiserSession(token)) {
      return response({ error: "Use the advertiser account controls to close an advertiser account." }, 403);
    }

    const body = await req.json().catch(() => ({}));
    if (body?.confirm !== "DELETE_MY_ACCOUNT") {
      return response({ error: "Explicit deletion confirmation is required." }, 400);
    }

    const userId = userData.user.id;
    if (!userData.user.email) {
      return response({ error: "A verified email is required to permanently delete this account." }, 400);
    }

    const admin = createClient(url, serviceKey, {
      auth: { persistSession: false, autoRefreshToken: false },
    });

    // Keep administrator/audit identities intact; those accounts require a separate handover.
    const [appAdmin, advertisingAdmin, adminActions, adminChatAudit, organiserEvents] = await Promise.all([
      admin.from("app_admins").select("user_id").eq("user_id", userId).maybeSingle(),
      admin.from("advertising_admins").select("user_id").eq("user_id", userId).maybeSingle(),
      admin.from("admin_actions").select("id").eq("admin_id", userId).limit(1),
      admin.from("admin_chat_review_audit").select("id").eq("admin_user_id", userId).limit(1),
      admin.from("match_events").select("id").eq("organiser_id", userId),
    ]);
    for (const result of [appAdmin, advertisingAdmin, adminActions, adminChatAudit, organiserEvents]) {
      if (result.error) {
        console.error("Could not check account deletion safeguards:", result.error.message);
        return response({ error: "Could not safely prepare this account reset. No account data was deleted." }, 500);
      }
    }
    if (appAdmin.data || advertisingAdmin.data || adminActions.data?.length || adminChatAudit.data?.length) {
      return response({
        error: "This account has administrator or moderation-audit responsibilities. Transfer those responsibilities before closing the account."
      }, 409);
    }
    if (organiserEvents.data?.length) {
      const eventIds = organiserEvents.data.map((row: { id: string }) => row.id);
      const { data: eventOrders, error: eventOrdersError } = await admin
        .from("match_event_orders").select("id").in("event_id", eventIds).limit(1);
      if (eventOrdersError) {
        return response({ error: "Could not check event ticket obligations. No account data was deleted." }, 500);
      }
      if (eventOrders?.length) {
        return response({
          error: "This account organises an event with ticket orders. Close or transfer the event before resetting this account."
        }, 409);
      }
    }

    // Clear the member's own restricted-reference rows first so Auth deletion can
    // cascade the rest of their private profile, matches, chats and notifications.
    const restrictedCleanup = [
      await admin.from("coin_purchase_requests").update({ reviewed_by: null }).eq("reviewed_by", userId),
      await admin.from("match_event_promotion_payments").update({ reviewed_by: null }).eq("reviewed_by", userId),
      await admin.from("match_events").update({ reviewed_by: null }).eq("reviewed_by", userId),
      await admin.from("match_event_tickets").update({ checked_in_by: null }).eq("checked_in_by", userId),
      await admin.from("match_event_tickets").delete().eq("owner_id", userId),
      await admin.from("match_event_orders").delete().eq("buyer_id", userId),
      await admin.from("match_event_inquiries").delete().eq("sender_id", userId),
      await admin.from("member_gifts").delete().or("sender_id.eq." + userId + ",recipient_id.eq." + userId),
      await admin.from("member_promotional_flags").delete().or("member_id.eq." + userId + ",flagged_by.eq." + userId + ",reviewed_by.eq." + userId),
      await admin.from("admin_actions").delete().eq("member_id", userId),
    ];
    const restrictedCleanupError = restrictedCleanup.find((result) => result.error)?.error;
    if (restrictedCleanupError) {
      console.error("Account reset could not clear restricted member records:", restrictedCleanupError.message);
      return response({
        error: "The account was not deleted because some linked records could not be safely cleared. Please contact support."
      }, 500);
    }

    const [photos, stories, selfies, profile, chatMediaSent, eventAssets, events] = await Promise.all([
      admin.from("profile_photos").select("storage_path").eq("user_id", userId),
      admin.from("stories").select("media_url").eq("user_id", userId),
      admin.from("verification_requests").select("selfie_path").eq("user_id", userId),
      admin.from("profiles").select("avatar_url").eq("id", userId).maybeSingle(),
      admin.from("chat_media").select("storage_path").eq("sender_id", userId),
      admin.from("match_event_poster_assets").select("storage_path").eq("organiser_id", userId),
      admin.from("match_events").select("poster_path").eq("organiser_id", userId),
    ]);
    for (const result of [photos, stories, selfies, profile, chatMediaSent, eventAssets, events]) {
      if (result.error) {
        console.error("Could not prepare account data cleanup:", result.error.message);
        return response({ error: "Could not prepare deletion. No account data was deleted." }, 500);
      }
    }

    const files: Record<string, Set<string>> = {
      "profile-photos": new Set<string>(),
      "story-media": new Set<string>(),
      "verification-selfies": new Set<string>(),
      "chat-media": new Set<string>(),
      "event-posters": new Set<string>(),
    };
    const b2Keys = new Set<string>();

    for (const row of photos.data || []) {
      const key = b2ObjectKey(row.storage_path, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.storage_path, "profile-photos");
      if (path) files["profile-photos"].add(path);
    }
    const avatarKey = b2ObjectKey(profile.data?.avatar_url, userId);
    if (avatarKey) b2Keys.add(avatarKey);
    const avatarPath = storagePath(profile.data?.avatar_url, "profile-photos");
    if (avatarPath) files["profile-photos"].add(avatarPath);

    for (const row of stories.data || []) {
      const key = b2ObjectKey(row.media_url, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.media_url, "story-media");
      if (path) files["story-media"].add(path);
    }
    for (const row of selfies.data || []) {
      const key = b2ObjectKey(row.selfie_path, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.selfie_path, "verification-selfies");
      if (path) files["verification-selfies"].add(path);
    }
    for (const row of (chatMediaSent.data || [])) {
      const key = b2ObjectKey(row.storage_path, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.storage_path, "chat-media");
      if (path) files["chat-media"].add(path);
    }
    for (const row of eventAssets.data || []) {
      const key = b2ObjectKey(row.storage_path, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.storage_path, "event-posters");
      if (path) files["event-posters"].add(path);
    }
    for (const row of events.data || []) {
      const key = b2ObjectKey(row.poster_path, userId);
      if (key) b2Keys.add(key);
      const path = storagePath(row.poster_path, "event-posters");
      if (path) files["event-posters"].add(path);
    }

    // Delete every B2 object referenced by this member before removing their account.
    // Deletion is idempotent, so a failed attempt can safely be retried.
    if (b2Keys.size > 0) {
      const b2 = makeB2Client();
      for (const key of b2Keys) {
        await b2.client.send(new DeleteObjectCommand({ Bucket: b2.bucket, Key: key }));
      }
    }

    for (const [bucket, paths] of Object.entries(files)) {
      if (paths.size === 0) continue;
      const { error } = await admin.storage.from(bucket).remove([...paths]);
      if (error) {
        console.error("Supabase Storage cleanup failed for bucket", bucket, error.message);
        return response({
          error: "The account was not deleted. Some media cleanup may have completed; please retry to finish safely.",
        }, 500);
      }
    }

    const { error: deleteError } = await admin.auth.admin.deleteUser(userId);
    if (deleteError) {
      console.error("Auth account deletion failed:", deleteError.message);
      return response({ error: "Could not delete your account. Please contact support." }, 500);
    }

    return response({
      success: true,
      message: "Your account and associated database and Backblaze media records have been deleted.",
      deletedMediaObjects: b2Keys.size,
    });
  } catch (error) {
    console.error("Unexpected account deletion error:", error instanceof Error ? error.message : "Unknown error");
    return response({ error: "Account deletion failed. Please contact support." }, 500);
  }
});
