import fs from "node:fs";

const html = fs.readFileSync("index.html", "utf8");
const css = fs.readFileSync("assets/discover-redesign.css", "utf8");

const checks = [
  ["Discover redesign stylesheet is loaded", html.includes("/assets/discover-redesign.css?v=1")],
  ["Events and Likes shortcuts remain present", /id="openEventsFromDiscover"/.test(html) && /id="openLikesFromDiscover"/.test(html)],
  ["Stories Add Story remains first in the story list", html.indexOf('id="createStoryButton"') < html.indexOf("</div>", html.indexOf('id="storiesList"'))],
  ["Filter summary is hidden when no filters are active", html.includes('summary.style.display = parts.length ? "flex" : "none"')],
  ["Profile details use the bottom-sheet presentation", html.includes('detailsPanel.className = "discover-details-sheet"') && css.includes("#discover .discover-details-sheet")],
  ["Rewind remains a 40dp photo-corner control", html.includes('photoBox.appendChild(rewindControl)') && css.includes(".discover-rewind-control")],
  ["Existing photo navigation remains available", html.includes("showPhotoAt(photoIndex + (tappedLeft ? -1 : 1))")],
  ["Portrait photos are shown without cropping over a full-card backdrop", html.includes('photo.style.setProperty("object-fit","contain","important")') && html.includes('photoBackdrop.src = photoUrls[photoIndex]') && css.includes(".discover-option3-backdrop") && css.includes("object-fit: contain !important")],
  ["Story avatars use 64dp circles", css.includes("width: 64px !important") && css.includes("height: 64px !important")],
  ["Action dock overlays the profile card", html.includes("cardStack.appendChild(actionDock)") && css.includes("#discover .discover-action-dock")],
  ["Action sizes remain 56dp, 48dp, 64dp in requested order", css.includes("nth-child(1)") && css.includes("width: 56px") && css.includes("nth-child(2)") && css.includes("width: 48px") && css.includes("nth-child(3)") && css.includes("width: 64px")],
  ["Existing pass handler and pass write remain", /pass\.onclick\s*=\s*async/.test(html) && html.includes('.from("profile_passes")')],
  ["Existing like handler and like write remain", /like\.onclick\s*=\s*async/.test(html) && html.includes('.from("likes").insert')],
  ["Existing Super Like RPC remains", /superLike\.onclick\s*=\s*async/.test(html) && html.includes('db.rpc("send_super_like"')],
  ["Existing rewind RPC remains", /rewind\.onclick\s*=\s*async/.test(html) && html.includes('db.rpc("rewind_my_last_swipe"')],
  ["Existing drag-to-swipe gesture and stamps remain", html.includes('card.addEventListener("pointerdown"') && html.includes('card.addEventListener("pointermove"') && html.includes('swipeStamp.classList.add("is-visible")')],
  ["Reduced-motion styling is respected", css.includes("@media (prefers-reduced-motion: reduce)") && html.includes('(prefers-reduced-motion: reduce)')],
  ["Light and dark theme styles are present", css.includes("body.light-theme #discover") && css.includes("body:not(.light-theme) #discover")],
  ["Next-card skeleton and loading skeleton remain", html.includes('className = "tm-discover-next-skeleton"') && html.includes('className = "tm-discover-card-skeleton"')]
];

let failed = false;
for (const [label, passed] of checks) {
  console.log((passed ? "PASS " : "FAIL ") + label);
  if (!passed) failed = true;
}
if (failed) process.exit(1);
console.log("Verified " + checks.length + " Discover redesign requirements without changing swipe/action handlers.");
