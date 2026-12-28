import fs from "node:fs";

const html = fs.readFileSync("index.html", "utf8");
const migration = fs.readFileSync(
  "supabase/migrations/20261228120000_discovery_radius_preferences.sql",
  "utf8"
);

function requireText(source, pattern, label) {
  if (!pattern.test(source)) throw new Error("Missing discovery-radius requirement: " + label);
  console.log("PASS " + label);
}

const radiusChips = (html.match(/data-discovery-radius="(?:10|20|30|50|anywhere)"/g) || []).length;
if (radiusChips !== 10) {
  throw new Error("Expected five distance choices on Discover and five on Nearby; found " + radiusChips);
}
console.log("PASS distance chips exist on both Discover and Nearby");

requireText(html, /id="discoverRadiusControl"/, "Discover radius control");
requireText(html, /id="nearbyRadiusControl"/, "Nearby radius control");
requireText(html, /saveCurrentAccountDiscoveryPreferences\(nextPreferences, saved\.showOnline !== false\)/, "radius persists through server-backed Discovery preferences");
requireText(html, /result\?\.fallback\) throw new Error\("Distance preferences could not be saved to your account/, "radius never silently falls back to local-only storage");
requireText(html, /if \(radius === "anywhere" && !premium\) throw new Error\("Anywhere distance requires Premium\."/,
  "client hides and rejects Anywhere without Premium");
requireText(html, /enableHighAccuracy: false, timeout: 20050, maximumAge: 0/,
  "location prompt requests approximate location first");
requireText(html, /data-enable-approx-location/, "Turn on location prompt is wired");
requireText(html, /showRadiusLocationPrompt\(selectedRadius !== "anywhere" && !discoverLocationRefresh\.ok, false\)/,
  "Discover prompts when finite-radius location is unavailable");
requireText(html, /if \(selectedRadius !== "anywhere" && !discoverLocationRefresh\.ok\) \{[\s\S]*?list\.replaceChildren\(\);[\s\S]*?return;/,
  "Discover fails closed and shows no finite-radius cards without viewer location");
requireText(html, /\.update\(\{ location_sharing: true \}\)[\s\S]*?\.eq\("id", currentUser\.id\)/,
  "explicit Turn on location action enables the member's own location-sharing setting");
const expandedNearestFirst = html.lastIndexOf("people = shuffleDiscoverProfiles(people);");
if (expandedNearestFirst < 0 || !html.slice(expandedNearestFirst).includes("people.sort((a,b) =>")) {
  throw new Error("Expanded Discover results must sort nearest first");
}
console.log("PASS expanded Discover results sort nearest first");
requireText(html, /radius: Number\(selectedRadius\) \* 1000/, "Nearby map circle matches the selected radius");
requireText(html, /fitBounds\(nearbyMapRadiusCircle\.getBounds\(\)/, "Nearby map zoom fits the selected radius");
requireText(html, /zIndexOffset: markers\.length - index/, "closer Nearby map markers receive visual priority");
requireText(html, /people\.sort\(\(a,b\)=>\s*\(a\._distance\s*\?\?\s*Infinity\)\s*-\s*\(b\._distance\s*\?\?\s*Infinity\)\)/,
  "Nearby cards sort nearest first");
requireText(html, /people\.sort\(\(a,b\) => \{\s*const distanceA = a\._distance \?\? a\._approx_distance \?\? Infinity;/,
  "Discover cards sort nearest first");
requireText(html, /"Approx\. "\+value\.toFixed\(1\)\+" km"/, "Discover cards label estimated distances as Approx. X km");
requireText(html, /selectedRadius === "anywhere" \? 20050 : Number\(selectedRadius\)/,
  "Discover uses the selected radius as its actual distance boundary");
requireText(html, /selectedRadius === "anywhere" && !viewerPremium/,
  "expired Premium Anywhere selection falls back to a finite radius");
requireText(html, /nearbyRadius === "anywhere" && !nearbyViewerIsPremium/,
  "Nearby expired Premium Anywhere selection falls back to a finite radius");

requireText(migration, /private\.discovery_radius_km\(p_max_distance_km\)/, "secure functions read the saved radius");
requireText(migration, /v_saved_radius IN \('10','20','30','50'\)/, "server validates the four finite radius values");
requireText(migration, /v_saved_radius = 'anywhere'/, "server supports the Premium Anywhere radius");
requireText(migration, /Anywhere distance requires an active Premium membership/, "server enforces Premium for Anywhere");
requireText(migration, /public\.discover_profiles_secure/, "Discover secure RPC is radius-enforced");
requireText(migration, /public\.nearby_map_markers_secure/, "Nearby map secure RPC is radius-enforced");
requireText(migration, /public\.premium_nearby_profiles_secure/, "Nearby card secure RPC is radius-enforced");
const sqlTest = fs.readFileSync("supabase/tests/discovery_radius_secure.sql", "utf8");
requireText(sqlTest, /my_loc\.discovery_latitude is not null[\s\S]*my_loc\.discovery_longitude is not null[\s\S]*other_loc\.discovery_latitude is not null[\s\S]*other_loc\.discovery_longitude is not null/,
  "SQL regression test asserts both Discover coordinates are required for finite radii");
requireText(sqlTest, /my_loc\.nearby_latitude IS NOT NULL[\s\S]*other_loc\.nearby_latitude IS NOT NULL/,
  "SQL regression test asserts both Nearby coordinates are required for finite radii");
requireText(sqlTest, /has_function_privilege\('authenticated'/,
  "SQL regression test verifies the private radius helper cannot be called by members");

console.log("Discovery radius verification passed.");
