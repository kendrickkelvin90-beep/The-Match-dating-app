import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";
import { S3Client, HeadObjectCommand, ListObjectsV2Command } from "npm:@aws-sdk/client-s3";

const cors = {
  "Access-Control-Allow-Origin": "https://match.beyondthebinarymedia.online",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Vary": "Origin",
};
const reply = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { ...cors, "Content-Type": "application/json" } });

const configs = [
  { category: "profile_photos", table: "profile_photos", bucket: "profile-photos", path: "storage_path", id: "id" },
  { category: "expired_stories", table: "stories", bucket: "story-media", path: "media_url", id: "id" },
  { category: "verification_selfies", table: "verification_requests", bucket: "verification-selfies", path: "selfie_path", id: "id" },
  { category: "event_posters", table: "match_event_poster_assets", bucket: "event-posters", path: "storage_path", id: "event_id" },
] as const;

function isAdvertiserSession(token: string): boolean {
  try {
    const segment = token.split(".")[1];
    if (!segment) return false;
    const normalized = segment.replace(/-/g, "+").replace(/_/g, "/");
    const payload = JSON.parse(atob(normalized.padEnd(Math.ceil(normalized.length / 4) * 4, "=")));
    return payload.role === "anon" && payload.user_role === "advertiser";
  } catch { return false; }
}

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "POST only" }, 405);
  try {
    const auth = req.headers.get("Authorization") || "";
    if (!auth.startsWith("Bearer ")) return reply({ error: "Sign-in required" }, 401);
    const url = Deno.env.get("SUPABASE_URL")!;
    const anon = Deno.env.get("SUPABASE_ANON_KEY")!;
    const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY")!;
    const caller = createClient(url, anon, { global: { headers: { Authorization: auth } }, auth: { persistSession: false } });
    const { data: user, error: userError } = await caller.auth.getUser();
    if (userError || !user.user) return reply({ error: "Invalid session" }, 401);
    if (isAdvertiserSession(auth.slice(7))) return reply({ error: "Advertiser accounts cannot access this audit." }, 403);
    const { data: isAdmin, error: adminError } = await caller.rpc("is_match_admin");
    if (adminError || isAdmin !== true) return reply({ error: "Administrator access required" }, 403);

    const body = await req.json().catch(() => ({}));
    if (body.action !== "dry-run") return reply({ error: "Read-only audit accepts action dry-run only." }, 400);

    const missing = ["B2_KEY_ID","B2_APPLICATION_KEY","B2_BUCKET_NAME","B2_S3_ENDPOINT"].filter(k => !Deno.env.get(k));
    if (missing.length) return reply({ error: "B2 configuration missing", missing }, 500);
    const endpoint = Deno.env.get("B2_S3_ENDPOINT")!;
    const region = Deno.env.get("B2_REGION") || new URL(endpoint).hostname.match(/^s3\.([a-z0-9-]+)\.backblazeb2\.com$/)?.[1];
    if (!region) return reply({ error: "Could not determine B2 region" }, 500);
    const bucketName = Deno.env.get("B2_BUCKET_NAME")!;
    const s3 = new S3Client({ region, endpoint, forcePathStyle: true, credentials: {
      accessKeyId: Deno.env.get("B2_KEY_ID")!, secretAccessKey: Deno.env.get("B2_APPLICATION_KEY")!
    }});
    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const results: any[] = [];
    let totalB2Refs = 0, totalSizeMatches = 0, totalSizeMismatches = 0, totalErrors = 0;

    async function getStorageObject(bucket: string, path: string) {
      const parts = path.split("/");
      const name = parts.pop() || "";
      const folder = parts.join("/");
      const { data, error } = await admin.storage.from(bucket).list(folder, { search: name, limit: 100 });
      if (error) throw new Error("Supabase Storage lookup failed: " + error.message);
      const found = (data || []).find((entry: any) => entry.name === name);
      return found ? { name: path, metadata: found.metadata || null } : null;
    }

    let legacyB2ScanPromise: Promise<{ matches: Map<string, any>; scanned: number; errors: string[] }> | null = null;
    async function scanB2ForExpiredStoryCopies() {
      if (legacyB2ScanPromise) return await legacyB2ScanPromise;
      legacyB2ScanPromise = (async () => {
        const keys: string[] = [];
        const errors: string[] = [];
        let continuationToken: string | undefined;
        try {
          do {
            const page = await s3.send(new ListObjectsV2Command({
              Bucket: bucketName,
              ContinuationToken: continuationToken,
              MaxKeys: 1000,
            }));
            for (const object of page.Contents || []) if (object.Key) keys.push(object.Key);
            continuationToken = page.IsTruncated ? page.NextContinuationToken : undefined;
          } while (continuationToken);
        } catch (error) {
          errors.push("B2 bucket listing failed: " + (error instanceof Error ? error.message : String(error)));
          return { matches: new Map<string, any>(), scanned: keys.length, errors };
        }

        const matches = new Map<string, any>();
        for (let i = 0; i < keys.length; i += 20) {
          const batch = await Promise.all(keys.slice(i, i + 20).map(async (key) => {
            try {
              const head = await s3.send(new HeadObjectCommand({ Bucket: bucketName, Key: key }));
              const md = head.Metadata || {};
              if (md["source-bucket"] !== "story-media" || !md["source-path"] || !md["source-row"]) return;
              const lookup = String(md["source-path"]) + "\u0000" + String(md["source-row"]);
              matches.set(lookup, {
                key,
                sizeBytes: head.ContentLength == null ? null : Number(head.ContentLength),
                sourceBucket: md["source-bucket"],
                sourcePath: md["source-path"],
                sourceRow: md["source-row"],
              });
            } catch (error) {
              errors.push(key + ": " + (error instanceof Error ? error.message : String(error)));
            }
          }));
        }
        return { matches, scanned: keys.length, errors };
      })();
      return await legacyB2ScanPromise;
    }

    for (const cfg of configs) {
      const items: any[] = [];
      let from = 0;
      while (true) {
        let q = admin.from(cfg.table).select(cfg.category === "expired_stories" ? `${cfg.id},${cfg.path},expires_at` : `${cfg.id},${cfg.path}`).range(from, from + 99);
        if (cfg.category === "expired_stories") q = q.lt("expires_at", new Date().toISOString()).not(cfg.path, "is", null);
        else q = q.like(cfg.path, "b2://%");
        const { data: rows, error } = await q;
        if (error) throw new Error(`Could not read ${cfg.table}: ${error.message}`);
        if (!rows?.length) break;

        for (const row of rows as any[]) {
          const rawPath = String(row[cfg.path] || "");
          const base: any = { category: cfg.category, rowId: String(row[cfg.id]), supabaseBucket: cfg.bucket, databasePath: rawPath };
          if (cfg.category === "expired_stories" && !rawPath.startsWith("b2://")) {
            try {
              const old = await getStorageObject(cfg.bucket, rawPath);
              const originalSize = old?.metadata?.size == null ? null : Number(old.metadata.size);
              const inventory = await scanB2ForExpiredStoryCopies();
              const b2Copy = inventory.matches.get(rawPath + "\u0000" + String(row[cfg.id])) || null;
              const sizeMatch = !!b2Copy && originalSize !== null && b2Copy.sizeBytes !== null && originalSize === b2Copy.sizeBytes;
              items.push({
                ...base,
                expiresAt: row.expires_at || null,
                supabaseObjectExists: !!old,
                supabaseSizeBytes: originalSize,
                b2ObjectExists: !!b2Copy,
                b2Key: b2Copy?.key || null,
                b2SizeBytes: b2Copy?.sizeBytes ?? null,
                provenanceMatch: !!b2Copy,
                sizeMatch,
                b2Status: b2Copy
                  ? (sizeMatch ? "B2 copy found; source path + row provenance + exact size verified" : originalSize === null ? "B2 copy found with provenance; original Supabase size unavailable" : "B2 copy found with provenance but size does not match")
                  : (inventory.errors.length ? "No matching copy found; B2 inventory scan incomplete" : "No matching B2 copy found after full bucket inventory scan"),
                b2InventoryObjectsScanned: inventory.scanned,
                b2InventoryScanComplete: inventory.errors.length === 0,
                b2InventoryScanErrors: inventory.errors.slice(0, 10),
                error: !old ? "No exact Supabase Storage metadata row; original object existence/size cannot be confirmed from database metadata." : null
              });
            } catch (e) {
              totalErrors++;
              items.push({ ...base, b2Status: "not checked", sizeMatch: false, error: e instanceof Error ? e.message : String(e) });
            }
            continue;
          }
          if (!rawPath.startsWith("b2://")) continue;

          totalB2Refs++;
          const key = rawPath.slice(5);
          const item: any = { ...base, b2Key: key, b2ObjectExists: false, supabaseObjectExists: false, supabaseSizeBytes: null, b2SizeBytes: null, sizeMatch: false, provenanceMatch: false, status: "unverified", error: null };
          try {
            if (!key || key.includes("..") || key.startsWith("/") || key.length > 900) throw new Error("Invalid B2 key format");
            const head = await s3.send(new HeadObjectCommand({ Bucket: bucketName, Key: key }));
            item.b2ObjectExists = true;
            item.b2SizeBytes = head.ContentLength == null ? null : Number(head.ContentLength);
            const md = head.Metadata || {};
            item.b2SourceBucket = md["source-bucket"] || null;
            item.b2SourcePath = md["source-path"] || null;
            item.b2SourceRow = md["source-row"] || null;
            item.provenanceMatch = item.b2SourceBucket === cfg.bucket && !!item.b2SourcePath && item.b2SourceRow === String(row[cfg.id]);
            if (item.provenanceMatch) {
              const old = await getStorageObject(cfg.bucket, item.b2SourcePath);
              item.supabaseObjectExists = !!old;
              item.supabaseOriginalPath = item.b2SourcePath;
              item.supabaseSizeBytes = old?.metadata?.size == null ? null : Number(old.metadata.size);
              item.sizeMatch = item.supabaseSizeBytes !== null && item.b2SizeBytes !== null && item.supabaseSizeBytes === item.b2SizeBytes;
              if (!old) item.status = "B2 exists; original Supabase object row not found";
              else if (item.sizeMatch) { item.status = "verified: exists + exact size + provenance"; totalSizeMatches++; }
              else { item.status = item.supabaseSizeBytes === null ? "size unavailable for comparison" : "SIZE MISMATCH"; if (item.supabaseSizeBytes !== null) totalSizeMismatches++; }
            } else item.status = "B2 exists but provenance metadata does not match";
          } catch (e) {
            const msg = e instanceof Error ? e.message : String(e);
            item.error = msg;
            if (/NotFound|NoSuchKey|404/i.test(msg)) item.status = "B2 object missing";
            else { item.status = "error"; totalErrors++; }
          }
          items.push(item);
        }
        from += rows.length;
        if (rows.length < 100) break;
      }
      results.push({ category: cfg.category, count: items.length, items });
    }

    // Read the lazily-created promise through a typed accessor. The promise is
    // assigned inside scanB2ForExpiredStoryCopies(), so Deno's control-flow
    // analysis otherwise incorrectly treats this outer-scope value as always null.
    function getLegacyB2ScanPromise(): Promise<{ matches: Map<string, any>; scanned: number; errors: string[] }> | null {
      return legacyB2ScanPromise;
    }
    const legacyB2Inventory = await getLegacyB2ScanPromise();
    if (legacyB2Inventory?.errors.length) totalErrors += legacyB2Inventory.errors.length;

    const chatInventory: any[] = [];
    const pendingFolders = [""];
    const visitedFolders = new Set<string>();
    while (pendingFolders.length) {
      const folder = pendingFolders.pop()!;
      if (visitedFolders.has(folder)) continue;
      visitedFolders.add(folder);
      const { data, error } = await admin.storage.from("chat-media").list(folder, { limit: 1000, offset: 0 });
      if (error) throw new Error("Could not inventory protected chat-media: " + error.message);
      for (const entry of data || []) {
        const path = folder ? folder + "/" + entry.name : entry.name;
        if (!entry.id && !entry.metadata) pendingFolders.push(path);
        else chatInventory.push({ bucket: "chat-media", path, sizeBytes: entry.metadata?.size == null ? null : Number(entry.metadata.size), status: "PROTECTED — not checked, copied, or modified by this audit" });
      }
    }

    return reply({
      mode: "READ_ONLY_DRY_RUN",
      generatedAt: new Date().toISOString(),
      summary: { b2ReferencesChecked: totalB2Refs, exactSizeMatches: totalSizeMatches, sizeMismatches: totalSizeMismatches, errors: totalErrors, expiredLegacyStories: (results.find(x => x.category === "expired_stories")?.items || []).filter((item: any) => !String(item.databasePath || "").startsWith("b2://")).length, protectedChatMediaObjects: chatInventory.length },
      legacyStoryB2Inventory: legacyB2Inventory ? { fullBucketScan: true, objectsScanned: legacyB2Inventory.scanned, scanComplete: legacyB2Inventory.errors.length === 0, errors: legacyB2Inventory.errors.slice(0, 20) } : null,
      results,
      protectedChatMedia: chatInventory,
      guarantees: ["No Supabase Storage files are deleted", "No B2 files are deleted or changed", "No database or Auth records are changed", "No chat-media or View Once files are touched", "Active stories are excluded"]
    });
  } catch (e) {
    return reply({ error: e instanceof Error ? e.message : "Audit failed" }, 500);
  }
});
