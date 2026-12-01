import "jsr:@supabase/functions-js/edge-runtime.d.ts";
import { createClient } from "npm:@supabase/supabase-js@2";

const cors = {
  "Access-Control-Allow-Origin": "https://match.beyondthebinarymedia.online",
  "Access-Control-Allow-Headers": "authorization, apikey, content-type, x-client-info",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Vary": "Origin",
};
const reply = (data: unknown, status = 200) =>
  new Response(JSON.stringify(data), { status, headers: { ...cors, "Content-Type": "application/json" } });

const STORY_IDS = [
  "0e5a72de-647b-4512-9542-a19361a9c8c1",
  "10d9dbbe-29b8-4870-8646-73fbd7bea449",
  "11e6a716-22a3-44cc-b117-96a65e8eebca",
  "18730481-8eae-4d63-9f87-75366a37f636",
  "1c2790e6-f9c2-44f0-b31a-9bd6ee67f6b2",
  "1d97e5a5-8d35-4c04-a5ff-07469a6075b6",
  "1e60d0f7-6a5d-4859-a4f9-800a2ae1634c",
  "3e2d44d6-5dfd-418c-a6c8-5c05e2868555",
  "4e63ca58-29a1-4255-9f9a-ecc58a7b98a6",
  "538c242d-7dee-43e5-b756-5b0312fc8af0",
  "5c0cf85c-0c3d-4b42-aa53-1d9bc51b5373",
  "5eabf666-5b89-48b9-a6be-fee9b486a250",
  "5fac1a4e-fae6-43a1-9a4a-8a3066567293",
  "6c835f2a-3bc6-4a0f-9f2a-0a2b1234a46c",
  "6ea272a1-cc92-4155-8151-8c2e90123cdd",
  "78b834c2-75bb-4490-9bf6-ebdfa76e8338",
  "7903d974-f1a2-410c-933f-8fc651023407",
  "88c3cb63-4be4-4220-addb-ab27100dbb50",
  "96816fff-2418-4e67-a786-394dd3ade9df",
  "987a6a29-fe06-4261-b16a-35e407b3cfa4",
  "af4220be-356c-4554-9933-7bec29d35db0",
  "b3d7b83b-9e5c-4bd3-91e8-84efb5c88d97",
  "c47fe45d-d5da-4582-a8d5-3bf68413196b",
  "c94663ef-21e9-46ea-be4f-af4fa0f0d83f",
  "cb66cbbf-de21-4d38-81d9-564eca0207b3",
  "cfa7dfb8-f248-4aa1-950d-2aae2d2995d6",
  "d4a3e3c5-0fec-4a98-b0b6-10538c95d6ba",
  "d7b2cc11-9804-4eea-8f15-72e296d07674",
  "e702e08a-5780-46a3-b96f-3357ff17bdc7",
  "ed4a98e5-6019-4524-adee-228311561eec",
  "ef5ac1d5-48a0-4107-97ae-70db221ce243",
  "f7bd4c53-bb97-4629-abc8-d855dc00e9ff",
  "f7d7f220-e159-4723-9ff9-992643f1dbda",
  "f8722230-1920-4da5-a453-28ab49bbbe5d",
  "fdf7d290-821f-4917-a4d3-f61f52503d96"
];
const APPROVED_FILES = [
  {
    "path": "9513fb93-6157-4a36-88f1-687edd7999c8/6333a73e-bf68-4fae-82fe-31ef76b3d219.mp4",
    "sizeBytes": 1701904
  },
  {
    "path": "b6061f25-509d-4e24-9ef4-5d1f4456d35e/01453826-6a91-48c8-bbd6-c6eefde64425.mp4",
    "sizeBytes": 704525
  },
  {
    "path": "ed2ab0e1-5b52-45f0-ad57-eebadfb75cf1/bd953ef3-97d3-47a2-8266-6fa5e7474e04.mp4",
    "sizeBytes": 15581859
  },
  {
    "path": "fc10361f-bb75-428d-9fa8-d2e1f3a0115b/a0ed16ef-e8ae-46f1-9917-9c6f697d5e4d.jpg",
    "sizeBytes": 465379
  },
  {
    "path": "fc10361f-bb75-428d-9fa8-d2e1f3a0115b/b3188ba3-2840-4a2f-9343-5e57affe9144.jpg",
    "sizeBytes": 465379
  },
  {
    "path": "fc10361f-bb75-428d-9fa8-d2e1f3a0115b/b7eb3b2f-101e-432d-96f0-c5ea889ddba2.jpg",
    "sizeBytes": 465379
  },
  {
    "path": "fc10361f-bb75-428d-9fa8-d2e1f3a0115b/c75a2306-4bf8-4309-9873-2987f1fc2943.jpg",
    "sizeBytes": 1496516
  }
];
const EXPECTED_STORY_COUNT = 35;
const EXPECTED_FILE_BYTES = 20880941;

Deno.serve(async (req: Request) => {
  if (req.method === "OPTIONS") return new Response("ok", { headers: cors });
  if (req.method !== "POST") return reply({ error: "POST only" }, 405);

  try {
    const authorization = req.headers.get("Authorization") || "";
    if (!authorization.startsWith("Bearer ")) return reply({ error: "Sign-in required" }, 401);

    const url = Deno.env.get("SUPABASE_URL");
    const anon = Deno.env.get("SUPABASE_ANON_KEY");
    const service = Deno.env.get("SUPABASE_SERVICE_ROLE_KEY");
    if (!url || !anon || !service) return reply({ error: "Server configuration missing" }, 500);

    const caller = createClient(url, anon, {
      global: { headers: { Authorization: authorization } },
      auth: { persistSession: false, autoRefreshToken: false },
    });
    const { data: authData, error: authError } = await caller.auth.getUser();
    if (authError || !authData.user) return reply({ error: "Invalid sign-in session" }, 401);
    const { data: isAdmin, error: adminError } = await caller.rpc("is_match_admin");
    if (adminError || isAdmin !== true) return reply({ error: "Administrator access required" }, 403);

    const body = await req.json().catch(() => ({}));
    if (!["dry-run", "execute"].includes(body.action)) return reply({ error: "Use action dry-run or execute." }, 400);

    const admin = createClient(url, service, { auth: { persistSession: false, autoRefreshToken: false } });
    const { data: rows, error: rowsError } = await admin.from("stories")
      .select("id,media_url,expires_at")
      .in("id", STORY_IDS);
    if (rowsError) return reply({ error: "Could not verify approved Story records: " + rowsError.message }, 500);
    if (!rows || rows.length !== EXPECTED_STORY_COUNT) {
      return reply({ error: "Safety stop: the approved Story record set has changed.", found: rows?.length ?? 0, expected: EXPECTED_STORY_COUNT }, 409);
    }

    const now = Date.now();
    const rowIds = new Set(rows.map((row: any) => String(row.id)));
    if (STORY_IDS.some((id) => !rowIds.has(id))) return reply({ error: "Safety stop: an approved Story record is missing." }, 409);
    const unsafeRows = rows.filter((row: any) =>
      !row.expires_at || new Date(row.expires_at).getTime() >= now ||
      typeof row.media_url !== "string" || !row.media_url || row.media_url.startsWith("b2://")
    );
    if (unsafeRows.length) return reply({ error: "Safety stop: one or more approved records are no longer expired legacy Storage rows.", unsafeCount: unsafeRows.length }, 409);

    const activeRefs = await admin.from("stories").select("id").in("media_url", APPROVED_FILES.map((f) => f.path)).gte("expires_at", new Date().toISOString());
    if (activeRefs.error) return reply({ error: "Could not verify active Story references: " + activeRefs.error.message }, 500);
    if (activeRefs.data?.length) return reply({ error: "Safety stop: an approved file is referenced by an active Story.", activeReferenceCount: activeRefs.data.length }, 409);

    async function inspectFile(path: string) {
      const parts = path.split("/");
      const name = parts.pop() || "";
      const folder = parts.join("/");
      const { data, error } = await admin.storage.from("story-media").list(folder, { search: name, limit: 100 });
      if (error) throw new Error("Storage verification failed: " + error.message);
      const item = (data || []).find((entry: any) => entry.name === name);
      return item ? { exists: true, sizeBytes: item.metadata?.size == null ? null : Number(item.metadata.size) } : { exists: false, sizeBytes: null };
    }

    const inspected = [];
    for (const file of APPROVED_FILES) {
      const state = await inspectFile(file.path);
      if (state.exists && state.sizeBytes !== file.sizeBytes) {
        return reply({ error: "Safety stop: a file size differs from the approved inventory.", path: file.path, expectedBytes: file.sizeBytes, actualBytes: state.sizeBytes }, 409);
      }
      inspected.push({ path: file.path, ...state, expectedBytes: file.sizeBytes });
    }
    const existingFiles = inspected.filter((f) => f.exists);
    const existingBytes = existingFiles.reduce((sum, f) => sum + (f.sizeBytes || 0), 0);

    if (body.action === "dry-run") {
      return reply({
        mode: "SAFE_PREVIEW_ONLY",
        approvedStoryRecords: rows.length,
        expiredLegacyRecords: rows.length,
        physicalFilesRemaining: existingFiles.length,
        physicalBytesRemaining: existingBytes,
        expectedOriginalPhysicalBytes: EXPECTED_FILE_BYTES,
        excluded: {
          activeStories: true,
          b2Stories: true,
          allProfilePhotos: true,
          chatAndViewOnceMedia: true,
          verificationSelfies: true,
          eventPosters: true,
          threeUnreferencedStoryFiles: true,
        },
        note: "No data or files were changed. Execute is a separate explicit action.",
      });
    }

    if (existingFiles.length) {
      const { error: removeError } = await admin.storage.from("story-media").remove(existingFiles.map((f) => f.path));
      if (removeError) return reply({ error: "Storage deletion failed; Story rows were not deleted.", detail: removeError.message }, 500);
    }

    const remainingFiles = [];
    for (const file of APPROVED_FILES) {
      const state = await inspectFile(file.path);
      if (state.exists) remainingFiles.push(file.path);
    }
    if (remainingFiles.length) return reply({ error: "Storage verification failed; Story rows were retained.", remainingFiles }, 500);

    const { data: deletedRows, error: deleteError } = await admin.from("stories")
      .delete().in("id", STORY_IDS).select("id");
    if (deleteError) return reply({ error: "Files were removed, but Story record deletion failed. Retry execute to finish safely.", detail: deleteError.message }, 500);
    if ((deletedRows || []).length !== EXPECTED_STORY_COUNT) {
      return reply({ error: "Unexpected Story deletion count. Please stop and inspect.", deletedCount: deletedRows?.length ?? 0 }, 500);
    }

    const { data: leftoverRows, error: verifyRowsError } = await admin.from("stories").select("id").in("id", STORY_IDS);
    if (verifyRowsError || (leftoverRows || []).length) {
      return reply({ error: "Post-cleanup database verification failed.", remainingRows: leftoverRows?.length ?? null }, 500);
    }

    return reply({
      mode: "CLEANUP_COMPLETED_AND_VERIFIED",
      deletedStoryRecords: deletedRows.length,
      deletedPhysicalFiles: existingFiles.length,
      deletedPhysicalBytes: existingBytes,
      excluded: ["B2 stories", "active stories", "three unreferenced files", "profiles", "chat media", "View Once media", "verification selfies", "event posters"],
    });
  } catch (error) {
    return reply({ error: error instanceof Error ? error.message : "Cleanup failed unexpectedly" }, 500);
  }
});
