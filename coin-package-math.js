(function (root) {
  "use strict";
  function parseCoinAmount(value) {
    if (typeof value === "number") return Number.isFinite(value) && value > 0 ? value : null;
    if (typeof value !== "string") return null;
    const normalized = value.replace(/,/g, "").match(/\d+(?:\.\d+)?/);
    if (!normalized) return null;
    const amount = Number(normalized[0]);
    return Number.isFinite(amount) && amount > 0 ? amount : null;
  }
  function calculatePackageUse(value) {
    const coins = parseCoinAmount(value);
    if (coins === null) return null;
    return Object.freeze({
      coins,
      superLikes: Math.floor(coins / 10),
      boosts: Math.floor(coins / 40)
    });
  }
  const api = Object.freeze({ parseCoinAmount, calculatePackageUse });
  if (root) root.MatchCoinPackageMath = api;
  if (typeof module !== "undefined" && module.exports) module.exports = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
