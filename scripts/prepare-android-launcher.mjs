import fs from "node:fs";
import path from "node:path";
import { execFileSync } from "node:child_process";

const run = (args) => execFileSync("magick", args, { stdio: "inherit" });
const root = "android/app/src/main/res";
const sizes = [
  ["mdpi", 48], ["hdpi", 72], ["xhdpi", 96],
  ["xxhdpi", 144], ["xxxhdpi", 192],
];

if (!fs.existsSync("icons/icon.svg")) {
  throw new Error("The approved Match logo source icons/icon.svg is missing.");
}
if (!fs.existsSync("icons/android-foreground.svg")) {
  throw new Error("The transparent Android launcher foreground is missing.");
}

// Legacy launcher icons, including the full dark rounded-square brand mark.
for (const [density, size] of sizes) {
  const dir = path.join(root, `mipmap-${density}`);
  fs.mkdirSync(dir, { recursive: true });
  for (const name of ["ic_launcher", "ic_launcher_round"]) {
    run(["-background", "none", "icons/icon.svg", "-resize", `${size}x${size}`,
      "-strip", path.join(dir, `${name}.png`)]);
  }
}

// Adaptive icon foreground stays transparent; Android supplies the dark background.
const drawable = path.join(root, "drawable-nodpi");
fs.mkdirSync(drawable, { recursive: true });
run(["-background", "none", "icons/android-foreground.svg", "-resize", "432x432",
  "-strip", path.join(drawable, "ic_launcher_foreground.png")]);

const adaptiveDir = path.join(root, "mipmap-anydpi-v26");
fs.mkdirSync(adaptiveDir, { recursive: true });
const adaptive = `<?xml version="1.0" encoding="utf-8"?>
<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">
    <background android:drawable="@color/match_launcher_background" />
    <foreground android:drawable="@drawable/ic_launcher_foreground" />
</adaptive-icon>
`;
fs.writeFileSync(path.join(adaptiveDir, "ic_launcher.xml"), adaptive);
fs.writeFileSync(path.join(adaptiveDir, "ic_launcher_round.xml"), adaptive);

const valuesDir = path.join(root, "values");
fs.mkdirSync(valuesDir, { recursive: true });
const colorsPath = path.join(valuesDir, "match_launcher_colors.xml");
const color = `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="match_launcher_background">#10070C</color>
</resources>
`;
fs.writeFileSync(colorsPath, color);

// Confirm all launcher density assets and adaptive resources exist and are non-empty.
for (const [density] of sizes) {
  for (const name of ["ic_launcher.png", "ic_launcher_round.png"]) {
    const file = path.join(root, `mipmap-${density}`, name);
    if (!fs.existsSync(file) || fs.statSync(file).size === 0) throw new Error(`Missing launcher asset: ${file}`);
  }
}
for (const file of [
  path.join(adaptiveDir, "ic_launcher.xml"),
  path.join(adaptiveDir, "ic_launcher_round.xml"),
  path.join(drawable, "ic_launcher_foreground.png"),
  colorsPath,
]) {
  if (!fs.existsSync(file) || fs.statSync(file).size === 0) throw new Error(`Missing adaptive launcher asset: ${file}`);
}
console.log("Verified The Match launcher icons: legacy densities + Android adaptive icon.");
