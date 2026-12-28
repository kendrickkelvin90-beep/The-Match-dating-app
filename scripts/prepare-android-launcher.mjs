import fs from "node:fs";
import path from "node:path";
import { execFileSync } from "node:child_process";

// Ubuntu 24.04 ships ImageMagick 6 as `convert`; ImageMagick 7 uses `magick`.
const imageMagickCommand = process.env.IMAGEMAGICK_COMMAND ||
  (process.platform === "linux" ? "convert" : "magick");
const run = (args) => execFileSync(imageMagickCommand, args, { stdio: "inherit" });
const root = "android/app/src/main/res";
const logoSource = "icons/file_00000000194481f48390cd96271ae5c9.png";
const sizes = [
  ["mdpi", 48], ["hdpi", 72], ["xhdpi", 96],
  ["xxhdpi", 144], ["xxxhdpi", 192],
];

if (!fs.existsSync(logoSource)) {
  throw new Error("The approved The Match logo is missing: " + logoSource);
}
if (!fs.existsSync("icons/android-foreground.svg")) {
  throw new Error("The transparent Android launcher foreground is missing.");
}

// Use the exact supplied brand artwork for every legacy launcher density.
for (const [density, size] of sizes) {
  const dir = path.join(root, `mipmap-${density}`);
  fs.mkdirSync(dir, { recursive: true });
  for (const name of ["ic_launcher", "ic_launcher_round"]) {
    run([logoSource, "-resize", `${size}x${size}`, "-strip",
      path.join(dir, `${name}.png`)]);
  }
}

// Adaptive icon: transparent brand foreground over the exact logo's near-black background.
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
fs.writeFileSync(path.join(valuesDir, "match_launcher_colors.xml"),
  `<?xml version="1.0" encoding="utf-8"?>
<resources>
    <color name="match_launcher_background">#090207</color>
</resources>
`);

for (const [density] of sizes) {
  for (const name of ["ic_launcher.png", "ic_launcher_round.png"]) {
    const file = path.join(root, `mipmap-${density}`, name);
    if (!fs.existsSync(file) || fs.statSync(file).size === 0) {
      throw new Error(`Missing launcher asset: ${file}`);
    }
  }
}
for (const file of [
  path.join(adaptiveDir, "ic_launcher.xml"),
  path.join(adaptiveDir, "ic_launcher_round.xml"),
  path.join(drawable, "ic_launcher_foreground.png"),
  path.join(valuesDir, "match_launcher_colors.xml"),
]) {
  if (!fs.existsSync(file) || fs.statSync(file).size === 0) {
    throw new Error(`Missing adaptive launcher asset: ${file}`);
  }
}
console.log("Verified The Match launcher icons from the approved PNG: legacy densities + adaptive foreground/background.");
