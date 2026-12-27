import "jsr:@supabase/functions-js/edge-runtime.d.ts";

const ONESIGNAL_APP_ID = "c5deb192-536d-4498-ba4b-b973d50d5ba6";
const ONESIGNAL_API_URL = "https://api.onesignal.com/notifications";
const RESEND_API_URL = "https://api.resend.com/emails";
const APP_URL = "https://match.beyondthebinarymedia.online/";
const NOTIFICATION_ICON_PATH = "/icons/notification-icon-192.png";
const NOTIFICATION_BADGE_PATH = "/icons/notification-badge-96.png";
const SELF_ACTION_NOTIFICATION_TYPES = new Set(["message", "story_uploaded", "profile_viewed", "like", "match"]);
const EMAIL_FROM = "The Match <noreply@beyondthebinarymedia.online>";
const ACCOUNT_EMAIL_TYPES = new Set([
  "verification_rejected",
  "premium_welcome",
  "membership_payment_rejected",
]);

function reply(body: Record<string, unknown>, status = 200) {
  return new Response(JSON.stringify(body), {
    status,
    headers: { "Content-Type": "application/json" },
  });
}

function getServiceRoleJwt(req: Request): string | null {
  const authorization = req.headers.get("Authorization") ?? "";
  const token = authorization.startsWith("Bearer ") ? authorization.slice(7) : "";
  const payload = token.split(".")[1];
  if (!payload) return null;
  try {
    const normalized = payload.replace(/-/g, "+").replace(/_/g, "/");
    const claims = JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
    if (claims.role !== "service_role" || claims.ref !== "rxbdmgzmwhjnkcclyrcq") return null;
    // Supabase gateway verifies the JWT signature because verify_jwt is enabled.
    return token;
  } catch {
    return null;
  }
}

function getSafeNotificationPath(value: unknown): string {
  if (typeof value !== "string" || !value.startsWith("/") || value.startsWith("//")) {
    return "/";
  }
  try {
    const destination = new URL(value, APP_URL);
    return destination.origin === new URL(APP_URL).origin
      ? destination.pathname + destination.search + destination.hash
      : "/";
  } catch {
    return "/";
  }
}

function getSafeNotificationUrl(value: unknown): string {
  return new URL(getSafeNotificationPath(value), APP_URL).toString();
}

function escapeHtml(value: string): string {
  return value.replace(/[&<>"']/g, (character) => ({
    "&": "&amp;",
    "<": "&lt;",
    ">": "&gt;",
    '"': "&quot;",
    "'": "&#39;",
  })[character] ?? character);
}

async function sendMembershipEmail(
  userId: string,
  notificationId: string,
  type: string,
  title: string,
  body: string,
  serviceRoleJwt: string,
): Promise<void> {
  const resendKey = Deno.env.get("RESEND_API_KEY");
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  if (!resendKey) throw new Error("RESEND_API_KEY is not configured.");
  if (!supabaseUrl) throw new Error("SUPABASE_URL is not configured.");
  if (!serviceRoleJwt) throw new Error("SUPABASE_SERVICE_ROLE_KEY is unavailable for the Auth Admin lookup.");
  if (!notificationId) throw new Error("Membership email requires a notification ID for idempotency.");

  // Look up the recipient server-side. Never accept an email address from the webhook payload.
  const userResponse = await fetch(
    `${supabaseUrl}/auth/v1/admin/users/${encodeURIComponent(userId)}`,
    {
      headers: {
        "apikey": serviceRoleJwt,
        "Authorization": `Bearer ${serviceRoleJwt}`,
      },
    },
  );
  if (!userResponse.ok) {
    const detail = (await userResponse.text()).slice(0, 300);
    throw new Error(`Could not retrieve membership email recipient (${userResponse.status}): ${detail}`);
  }

  const user = await userResponse.json();
  const email = typeof user?.email === "string" ? user.email.trim() : "";
  if (!email) throw new Error("The member account does not have an email address.");

  const safeTitle = escapeHtml(title);
  const safeBody = escapeHtml(body);
  const subject = type === "membership_payment_rejected"
    ? "Update about your membership payment - The Match"
    : title.slice(0, 150);

  const html = `
    <div style="margin:0;padding:32px 16px;background:#080808;font-family:Arial,Helvetica,sans-serif;color:#f5f5f5">
      <div style="max-width:560px;margin:0 auto;border:1px solid #80652d;border-radius:16px;background:#111;padding:28px">
        <div style="font-size:12px;letter-spacing:3px;color:#d5b45c;font-weight:bold">THE MATCH</div>
        <h1 style="font-size:22px;line-height:1.35;margin:22px 0 14px;color:#f5d77b">${safeTitle}</h1>
        <p style="font-size:15px;line-height:1.7;color:#e7e2d7;white-space:pre-line">${safeBody}</p>
        <a href="${APP_URL}" style="display:inline-block;margin-top:18px;padding:12px 20px;border-radius:8px;background:#c5a34e;color:#090909;text-decoration:none;font-weight:bold">Open The Match</a>
        <p style="font-size:12px;line-height:1.6;color:#999;margin-top:28px">This is an account notification from The Match. Please do not reply to this automated email.</p>
      </div>
    </div>`;

  const emailResponse = await fetch(RESEND_API_URL, {
    method: "POST",
    headers: {
      "Authorization": `Bearer ${resendKey}`,
      "Content-Type": "application/json",
      // The same notification can be retried by the database webhook without sending duplicates.
      "Idempotency-Key": `the-match/membership-notification/${notificationId}`,
    },
    body: JSON.stringify({
      from: EMAIL_FROM,
      to: [email],
      subject,
      html,
      text: `${title}\n\n${body}\n\nOpen The Match: ${APP_URL}`,
    }),
  });

  if (!emailResponse.ok) {
    const detail = (await emailResponse.text()).slice(0, 500);
    throw new Error(`Resend rejected membership email (${emailResponse.status}): ${detail}`);
  }
  const result = await emailResponse.json();
  console.log("Membership email accepted by Resend:", result?.id ?? "accepted", "type:", type);
}

async function getMemberPushPreferences(userId: string, serviceRoleJwt: string) {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  if (!supabaseUrl) throw new Error("SUPABASE_URL is not configured.");
  const preferencesUrl = new URL("/rest/v1/member_push_notification_preferences", supabaseUrl);
  preferencesUrl.searchParams.set("user_id", `eq.${userId}`);
  preferencesUrl.searchParams.set("select", "match_notifications,like_notifications,message_notifications,show_message_text,notification_sound,story_notifications,event_notifications,profile_view_notifications,discovery_notifications,promotion_notifications,account_notifications");
  const response = await fetch(preferencesUrl, {
    headers: {
      "apikey": serviceRoleJwt,
      "Authorization": `Bearer ${serviceRoleJwt}`,
    },
  });
  if (!response.ok) {
    const detail = (await response.text()).slice(0, 300);
    throw new Error(`Could not read member push preferences (${response.status}): ${detail}`);
  }
  const rows = await response.json();
  return rows?.[0] ?? {
    match_notifications: true,
    like_notifications: true,
    message_notifications: true,
    show_message_text: true,
    notification_sound: true,
    story_notifications: true,
    event_notifications: true,
    profile_view_notifications: true,
    discovery_notifications: true,
    promotion_notifications: true,
    account_notifications: true,
  };
}


function base64Url(input: Uint8Array | string): string {
  const bytes = typeof input === "string" ? new TextEncoder().encode(input) : input;
  let binary = "";
  for (const byte of bytes) binary += String.fromCharCode(byte);
  return btoa(binary).replace(/=/g, "").replace(/\+/g, "-").replace(/\//g, "_");
}

function privateKeyBytes(pem: string): ArrayBuffer {
  const body = pem.replace(/-----BEGIN PRIVATE KEY-----|-----END PRIVATE KEY-----|\s/g, "");
  const bytes = Uint8Array.from(atob(body), (character) => character.charCodeAt(0));
  return bytes.buffer.slice(bytes.byteOffset, bytes.byteOffset + bytes.byteLength) as ArrayBuffer;
}

async function getFirebaseAccessToken(serviceAccount: Record<string, string>): Promise<string> {
  const now = Math.floor(Date.now() / 1000);
  const tokenUri = serviceAccount.token_uri || "https://oauth2.googleapis.com/token";
  const header = base64Url(JSON.stringify({ alg: "RS256", typ: "JWT" }));
  const claims = base64Url(JSON.stringify({
    iss: serviceAccount.client_email,
    scope: "https://www.googleapis.com/auth/datastore https://www.googleapis.com/auth/firebase.messaging",
    aud: tokenUri,
    iat: now,
    exp: now + 3600,
  }));
  const unsigned = header + "." + claims;
  const key = await crypto.subtle.importKey(
    "pkcs8",
    privateKeyBytes(serviceAccount.private_key),
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["sign"],
  );
  const signature = new Uint8Array(await crypto.subtle.sign(
    "RSASSA-PKCS1-v1_5", key, new TextEncoder().encode(unsigned),
  ));
  const response = await fetch(tokenUri, {
    method: "POST",
    headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: new URLSearchParams({
      grant_type: "urn:ietf:params:oauth:grant-type:jwt-bearer",
      assertion: unsigned + "." + base64Url(signature),
    }),
  });
  if (!response.ok) throw new Error("Firebase server authentication failed: " + response.status);
  const result = await response.json();
  if (typeof result?.access_token !== "string") throw new Error("Firebase did not return an access token.");
  return result.access_token;
}


async function shouldSuppressMessageNotification(
  senderId: string,
  recipientId: string,
  notificationId: string,
  serviceRoleJwt: string,
): Promise<boolean> {
  const supabaseUrl = Deno.env.get("SUPABASE_URL");
  if (!supabaseUrl) throw new Error("SUPABASE_URL is not configured.");

  const validSender = /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(senderId)
    && senderId !== recipientId;
  const headers = {
    "apikey": serviceRoleJwt,
    "Authorization": `Bearer ${serviceRoleJwt}`,
  };

  let suppressed = !validSender;
  if (validSender) {
    const moderationUrl = new URL("/rest/v1/member_moderation", supabaseUrl);
    moderationUrl.searchParams.set("user_id", `eq.${senderId}`);
    moderationUrl.searchParams.set("select", "status,expires_at");
    moderationUrl.searchParams.set("limit", "1");
    const moderationResponse = await fetch(moderationUrl, { headers });
    if (!moderationResponse.ok) {
      throw new Error("Could not verify message sender moderation status (" + moderationResponse.status + ").");
    }
    const moderationRows = await moderationResponse.json();
    const moderation = moderationRows?.[0];
    const isBanned = moderation?.status === "banned";
    const isCurrentlySuspended = moderation?.status === "suspended" &&
      typeof moderation?.expires_at === "string" &&
      Date.parse(moderation.expires_at) > Date.now();

    const blocksUrl = new URL("/rest/v1/member_blocks", supabaseUrl);
    blocksUrl.searchParams.set(
      "or",
      `(and(blocker_id.eq.${senderId},blocked_id.eq.${recipientId}),and(blocker_id.eq.${recipientId},blocked_id.eq.${senderId}))`,
    );
    blocksUrl.searchParams.set("select", "blocker_id");
    blocksUrl.searchParams.set("limit", "1");
    const blocksResponse = await fetch(blocksUrl, { headers });
    if (!blocksResponse.ok) {
      throw new Error("Could not verify message block status (" + blocksResponse.status + ").");
    }
    const blockRows = await blocksResponse.json();
    const isBlocked = Array.isArray(blockRows) && blockRows.length > 0;
    suppressed = isBanned || isCurrentlySuspended || isBlocked;
  }

  if (!suppressed) return false;

  // Remove only the newly inserted notification row so it cannot appear in-app
  // or be delivered as a phone push. No table or policy definition is changed.
  if (notificationId) {
    const deleteUrl = new URL("/rest/v1/notifications", supabaseUrl);
    deleteUrl.searchParams.set("id", `eq.${notificationId}`);
    const deleteResponse = await fetch(deleteUrl, {
      method: "DELETE",
      headers: { ...headers, "Prefer": "return=minimal" },
    });
    if (!deleteResponse.ok) {
      throw new Error("Could not suppress an ineligible message notification (" + deleteResponse.status + ").");
    }
  }
  return true;
}

async function sendFirebasePush(
  userId: string,
  title: string,
  body: string,
  notificationId: string,
  type: string,
  relatedUserId: unknown,
  notificationPath: string,
  notificationSoundEnabled: boolean,
): Promise<{ sent: number; failed: number; migratedOneSignalSubscriptionIds: string[] }> {
  const rawServiceAccount = Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON");
  if (!rawServiceAccount) throw new Error("FIREBASE_SERVICE_ACCOUNT_JSON is not configured.");
  const serviceAccount = JSON.parse(rawServiceAccount);
  if (serviceAccount.project_id !== "the-match-c362c" || !serviceAccount.private_key || !serviceAccount.client_email) {
    throw new Error("Firebase service account does not match The Match project.");
  }

  const accessToken = await getFirebaseAccessToken(serviceAccount);
  const base = "https://firestore.googleapis.com/v1/projects/the-match-c362c/databases/(default)/documents";
  const queryResponse = await fetch(base + ":runQuery", {
    method: "POST",
    headers: {
      "Authorization": "Bearer " + accessToken,
      "Content-Type": "application/json",
    },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: "pushTokens" }],
        where: {
          fieldFilter: {
            field: { fieldPath: "user_id" },
            op: "EQUAL",
            value: { stringValue: userId },
          },
        },
      },
    }),
  });
  if (!queryResponse.ok) {
    const detail = (await queryResponse.text()).slice(0, 300);
    throw new Error("Could not read Firebase device registrations (" + queryResponse.status + "): " + detail);
  }
  const queryRows = await queryResponse.json();
  const documents = Array.isArray(queryRows)
    ? queryRows.map((row: any) => row?.document).filter(Boolean)
    : [];
  if (!documents.length) {
    return { sent: 0, failed: 0, migratedOneSignalSubscriptionIds: [] };
  }

  let sent = 0;
  let failed = 0;
  const migratedOneSignalSubscriptionIds: string[] = [];
  await Promise.all(documents.map(async (document: any) => {
    const token = document?.fields?.token?.stringValue;
    const documentName = document?.name;
    const oneSignalMapping = document?.fields?.onesignal_subscription_id;
    const platform = document?.fields?.platform?.stringValue || "web";
    // Browser Firebase tokens need their OneSignal mapping to avoid duplicate
    // sends during the existing web migration. Native Android tokens are
    // independent installations and do not use the OneSignal browser provider.
    if (platform !== "android" && (!oneSignalMapping || typeof oneSignalMapping.stringValue !== "string")) {
      console.warn("Skipping a browser Firebase token until its OneSignal device mapping is known.");
      return;
    }
    if (typeof token !== "string" || !token || typeof documentName !== "string") return;
    let response: Response;
    try {
      response = await fetch(
        "https://fcm.googleapis.com/v1/projects/the-match-c362c/messages:send",
        {
          method: "POST",
          headers: {
            "Authorization": "Bearer " + accessToken,
            "Content-Type": "application/json",
          },
          body: JSON.stringify({
            message: {
              token,
              // Native Android message alerts stay generic so neither a View Once
              // caption nor any other private message text can leak to the lock screen.
              // Browser Firebase subscriptions retain their existing preview behavior.
              ...(platform === "android" ? {
                notification: {
                  title: title || "The Match",
                  body: type === "message" ? "New message" : (body || "You have a new notification."),
                },
              } : {}),
              android: {
                priority: "HIGH",
                notification: {
                  channel_id: platform === "android"
                    ? (type === "message" ? "messages" : (type === "match" || type === "like") ? "matches_likes" : "general")
                    : (type === "message"
                      ? (notificationSoundEnabled ? "match_messages" : "match_messages_silent")
                      : (type === "match" || type === "like")
                        ? (notificationSoundEnabled ? "match_matches" : "match_matches_silent")
                        : "match_general"),
                  icon: platform === "android" ? "ic_stat_notification" : undefined,
                  color: platform === "android" ? "#C9A24B" : undefined,
                  tag: type === "message" && typeof relatedUserId === "string"
                    ? "match-message-" + relatedUserId
                    : (notificationId || undefined),
                },
              },
              data: {
                notification_id: notificationId || "",
                type: type || "activity",
                related_user_id: typeof relatedUserId === "string" ? relatedUserId : "",
                action_url: notificationPath,
                title,
                body: platform === "android" && type === "message" ? "New message" : body,
                group_key: type === "message" && typeof relatedUserId === "string" ? "match-message-" + relatedUserId : "",
              },
            },
          }),
        },
      );
    } catch (error) {
      failed++;
      console.error("Firebase push transport failed for one device:", error);
      return;
    }
    if (response.ok) {
      sent++;
      const oneSignalId = document?.fields?.onesignal_subscription_id?.stringValue;
      if (
        typeof oneSignalId === "string" &&
        /^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(oneSignalId)
      ) {
        migratedOneSignalSubscriptionIds.push(oneSignalId);
      }
      return;
    }
    const errorText = await response.text();
    if (errorText.includes("UNREGISTERED")) {
      const deleted = await fetch("https://firestore.googleapis.com/v1/" + documentName, {
        method: "DELETE",
        headers: { "Authorization": "Bearer " + accessToken },
      });
      if (!deleted.ok && deleted.status !== 404) {
        console.warn("Could not prune an expired Firebase token:", deleted.status);
      }
      return;
    }
    failed++;
    console.error("Firebase push delivery failed:", response.status, errorText.slice(0, 300));
  }));
  return {
    sent,
    failed,
    migratedOneSignalSubscriptionIds: [...new Set(migratedOneSignalSubscriptionIds)],
  };
}

async function getUnmigratedOneSignalSubscriptionIds(
  userId: string,
  oneSignalKey: string,
  migratedSubscriptionIds: string[],
): Promise<string[]> {
  const userUrl = `https://api.onesignal.com/apps/${ONESIGNAL_APP_ID}/users/by/external_id/${encodeURIComponent(userId)}`;
  const response = await fetch(userUrl, {
    headers: { "Authorization": `Key ${oneSignalKey}` },
  });
  if (response.status === 404) return [];
  if (!response.ok) {
    const detail = (await response.text()).slice(0, 300);
    throw new Error("Could not inspect OneSignal device subscriptions (" + response.status + "): " + detail);
  }

  const user = await response.json();
  if (!Array.isArray(user?.subscriptions)) {
    throw new Error("OneSignal returned no usable subscription list for this member.");
  }
  const migrated = new Set(migratedSubscriptionIds);
  const subscriptions: unknown[] = user.subscriptions;
  const remaining: string[] = subscriptions.flatMap((subscription: any): string[] => {
    const type = String(subscription?.type ?? "").toLowerCase();
    // OneSignal v16/API represents browser push as Web Push or a browser
    // engine-specific type such as ChromePush, FirefoxPush, SafariPush.
    // Do not include native Android/iOS subscriptions in this web migration.
    const isWebPush = type === "web push" ||
      type.includes("web") ||
      type.includes("chromepush") ||
      type.includes("firefoxpush") ||
      type.includes("safaripush") ||
      type.includes("edgepush") ||
      type.includes("operapush");
    if (!isWebPush) return [];
    const id = typeof subscription?.id === "string"
      ? subscription.id
      : typeof subscription?.subscription_id === "string"
        ? subscription.subscription_id
        : "";
    if (!id || migrated.has(id)) return [];
    const status = String(subscription?.status ?? "").toLowerCase();
    const notificationTypes = subscription?.notification_types;
    const active = typeof notificationTypes === "number"
      ? notificationTypes > 0
      : status
        ? status === "subscribed"
        : subscription?.enabled === true ||
          (typeof subscription?.token === "string" && Boolean(subscription.token) &&
            subscription?.enabled !== false);
    return active ? [id] : [];
  });
  return [...new Set<string>(remaining)];
}

type PushPreferenceColumn =
  | "match_notifications"
  | "like_notifications"
  | "message_notifications"
  | "story_notifications"
  | "event_notifications"
  | "profile_view_notifications"
  | "discovery_notifications"
  | "promotion_notifications"
  | "account_notifications";

function pushPreferenceColumn(type: string): PushPreferenceColumn | null {
  if (type === "match") return "match_notifications";
  if (type === "like") return "like_notifications";
  if (type === "message") return "message_notifications";
  if (type === "story_uploaded") return "story_notifications";
  if (type === "event_published") return "event_notifications";
  if (type === "profile_viewed") return "profile_view_notifications";
  if (type === "new_member_suggestion" || type === "member_welcome_back") return "discovery_notifications";
  if (type === "promotional_campaign") return "promotion_notifications";
  if ([
    "profile_completion_reminder",
    "verification_approved",
    "verification_rejected",
    "verification_reminder",
    "verification_grace_expired",
    "premium_welcome",
    "premium_expired",
    "premium_expiring",
    "premium_expiring_soon",
    "membership_payment_rejected",
    "coins_credited",
    "coin_purchase_rejected",
    "account_suspended",
    "account_banned",
    "story_limit",
  ].includes(type)) return "account_notifications";
  return null;
}

Deno.serve(async (req: Request) => {
  if (req.method !== "POST") return reply({ error: "Method not allowed." }, 405);

  // Database Webhooks send the project secret in the apikey header.
  const serviceRoleJwt = getServiceRoleJwt(req);
  if (!serviceRoleJwt) return reply({ error: "Unauthorized webhook." }, 401);

  try {
    const payload = await req.json();
    if (
      payload?.type !== "INSERT" ||
      payload?.schema !== "public" ||
      payload?.table !== "notifications"
    ) {
      return reply({ ignored: true, reason: "Unsupported database event." });
    }

    const notification = payload.record;
    const userId = typeof notification?.user_id === "string" ? notification.user_id : "";
    if (!/^[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}$/i.test(userId)) {
      return reply({ ignored: true, reason: "Missing or invalid recipient." });
    }
    const title = String(notification?.title ?? "New activity on The Match").slice(0, 120);
    const body = String(notification?.body ?? "You have a new notification.").slice(0, 500);
    const notificationId = String(notification?.id ?? "");
    const type = String(notification?.type ?? "activity").slice(0, 80);
    const notificationPath = getSafeNotificationPath(notification?.action_url);
    const notificationUrl = getSafeNotificationUrl(notification?.action_url);

    if (type === "message") {
      const senderId = typeof notification?.related_user_id === "string"
        ? notification.related_user_id
        : "";
      const suppress = await shouldSuppressMessageNotification(
        senderId,
        userId,
        notificationId,
        serviceRoleJwt,
      );
      if (suppress) {
        return reply({ success: true, message_notification_suppressed: true });
      }
    }

    if (
      SELF_ACTION_NOTIFICATION_TYPES.has(type) &&
      notification?.related_user_id === userId
    ) {
      if (notificationId) {
        const supabaseUrl = Deno.env.get("SUPABASE_URL");
        if (!supabaseUrl) throw new Error("SUPABASE_URL is not configured.");
        const deleteUrl = new URL("/rest/v1/notifications", supabaseUrl);
        deleteUrl.searchParams.set("id", "eq." + notificationId);
        const deleteResponse = await fetch(deleteUrl, {
          method: "DELETE",
          headers: {
            "apikey": serviceRoleJwt,
            "Authorization": "Bearer " + serviceRoleJwt,
            "Prefer": "return=minimal",
          },
        });
        if (!deleteResponse.ok) {
          throw new Error("Could not suppress a self-action notification (" + deleteResponse.status + ").");
        }
      }
      return reply({ success: true, self_action_notification_suppressed: true });
    }

    const failures: string[] = [];
    const oneSignalKey = Deno.env.get("ONESIGNAL_REST_API_KEY");
    const firebaseConfigured = Boolean(Deno.env.get("FIREBASE_SERVICE_ACCOUNT_JSON"));
    const preferenceColumn = pushPreferenceColumn(type);
    const pushPreferences = (firebaseConfigured || oneSignalKey) && preferenceColumn
      ? await getMemberPushPreferences(userId, serviceRoleJwt)
      : null;
    const pushAllowed = !preferenceColumn || !pushPreferences || pushPreferences[preferenceColumn] !== false;
    const pushBody = type === "message"
      ? (pushPreferences?.show_message_text === false ? "New message" : String(body || "New message").replace(/\s+/g, " ").slice(0, 100))
      : String(body || "You have a new notification.").slice(0, 500);

    if (pushAllowed) {
      let firebaseSent = 0;
      let firebaseFailed = 0;
      let firebaseDeliveredOneSignalSubscriptionIds: string[] = [];

      // Send Firebase to registered devices first. Successful Firebase sends
      // are tracked per device so their matching OneSignal subscriptions can
      // be excluded while unmigrated devices remain eligible for OneSignal.
      if (firebaseConfigured) {
        try {
          const delivery = await sendFirebasePush(
            userId, title, pushBody, notificationId, type,
            notification?.related_user_id ?? null, notificationPath,
            pushPreferences?.notification_sound !== false,
          );
          firebaseSent = delivery.sent;
          firebaseFailed = delivery.failed;
          firebaseDeliveredOneSignalSubscriptionIds = delivery.migratedOneSignalSubscriptionIds;
          console.log("Firebase push delivery:", delivery.sent, "sent;", delivery.failed, "failed.");
        } catch (error) {
          console.error("Firebase push request failed; keeping OneSignal fallback:", error);
        }
      }

      // Route each device through exactly one provider. Firebase-successful
      // devices are excluded from OneSignal by their device-level subscription
      // IDs; legacy OneSignal devices continue receiving notifications.
      if (oneSignalKey) {
        let oneSignalTargets: string[] = [];
        const useLegacyMemberFallback = firebaseSent === 0;

        if (firebaseSent > 0) {
          try {
            oneSignalTargets = await getUnmigratedOneSignalSubscriptionIds(
              userId,
              oneSignalKey,
              firebaseDeliveredOneSignalSubscriptionIds,
            );
          } catch (error) {
            // If OneSignal cannot be inspected, do not broadcast to every device:
            // that could duplicate Firebase alerts already accepted. Return a
            // retryable webhook failure rather than silently dropping legacy devices.
            console.error("Could not safely determine unmigrated OneSignal devices:", error);
            failures.push("push");
          }
        }

        if (useLegacyMemberFallback || oneSignalTargets.length > 0) {
          const targeting = useLegacyMemberFallback
            ? { include_aliases: { external_id: [userId] }, target_channel: "push" }
            : { include_subscription_ids: oneSignalTargets };
          const pushResponse = await fetch(ONESIGNAL_API_URL, {
            method: "POST",
            headers: {
              "Content-Type": "application/json",
              "Authorization": `Key ${oneSignalKey}`,
            },
            body: JSON.stringify({
              app_id: ONESIGNAL_APP_ID,
              ...targeting,
              // Match the Firebase payload: sender/event title first, actual preview as body.
              headings: { en: title || "The Match" },
              contents: { en: pushBody || "You have a new notification." },
              chrome_web_icon: new URL(NOTIFICATION_ICON_PATH, APP_URL).toString(),
              chrome_web_badge: new URL(NOTIFICATION_BADGE_PATH, APP_URL).toString(),
              url: notificationUrl,
              data: {
                notification_id: notificationId,
                type,
                related_user_id: notification?.related_user_id ?? null,
              },
              android_group: type === "message" && typeof notification?.related_user_id === "string"
                ? "match-message-" + notification.related_user_id
                : undefined,
              existing_android_channel_id: type === "message"
                ? (pushPreferences?.notification_sound === false ? "match_messages_silent" : "match_messages")
                : (type === "match" || type === "like")
                  ? (pushPreferences?.notification_sound === false ? "match_matches_silent" : "match_matches")
                  : "match_general",
              idempotency_key: notificationId || undefined,
            }),
          });

          if (!pushResponse.ok) {
            const responseText = await pushResponse.text();
            console.error("OneSignal push request failed:", pushResponse.status, responseText.slice(0, 500));
            failures.push("push");
          } else {
            console.log(
              useLegacyMemberFallback
                ? "OneSignal fallback accepted for all still-eligible member subscriptions because Firebase delivered to no devices."
                : "OneSignal fallback accepted for unmigrated devices only:",
              useLegacyMemberFallback ? "member-level fallback" : oneSignalTargets.length,
            );
          }
        } else if (firebaseSent > 0) {
          console.log("All known OneSignal web subscriptions for this member are migrated or inactive.");
        }
      } else if (firebaseSent === 0 && !oneSignalKey) {
        console.error("Firebase has no working registered device and OneSignal is not configured.");
        failures.push("push");
      } else if (firebaseFailed > 0) {
        console.warn("Some Firebase devices failed; no OneSignal key is configured for fallback.");
      }

    } else {
      console.log("Push notification skipped by the member's notification preferences.");
    }

    if (ACCOUNT_EMAIL_TYPES.has(type)) {
      try {
        await sendMembershipEmail(userId, notificationId, type, title, body, serviceRoleJwt);
      } catch (error) {
        console.error("Membership email delivery failed:", error);
        failures.push("email");
      }
    }

    // Returning a failure lets Supabase retry the webhook. Both providers receive
    // stable idempotency keys, so a successful channel is not duplicated on retry.
    if (failures.length) {
      return reply({ error: "One or more notification channels failed.", failed_channels: failures }, 502);
    }
    return reply({ success: true, push: Boolean((firebaseConfigured || oneSignalKey) && pushAllowed), push_skipped_by_preference: !pushAllowed, email: ACCOUNT_EMAIL_TYPES.has(type) });
  } catch (error) {
    console.error("Notification webhook failed:", error);
    return reply({ error: "Could not process notification event." }, 500);
  }
});
