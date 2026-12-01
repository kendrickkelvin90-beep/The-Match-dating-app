"use strict";
const test = require("node:test");
const assert = require("node:assert/strict");
const { calculatePackageUse } = require("../../coin-package-math.js");

test("coin package use applies one formula to every tier", () => {
  assert.deepEqual(calculatePackageUse("50 coins"), { coins: 50, superLikes: 5, boosts: 1 });
  assert.deepEqual(calculatePackageUse("120 coins"), { coins: 120, superLikes: 12, boosts: 3 });
  assert.deepEqual(calculatePackageUse("260 coins"), { coins: 260, superLikes: 26, boosts: 6 });
  assert.deepEqual(calculatePackageUse("700 coins"), { coins: 700, superLikes: 70, boosts: 17 });
  assert.deepEqual(calculatePackageUse("1,500 coins"), { coins: 1500, superLikes: 150, boosts: 37 });
});

test("invalid package data never produces NaN", () => {
  assert.equal(calculatePackageUse(undefined), null);
  assert.equal(calculatePackageUse("coins"), null);
  assert.equal(calculatePackageUse("0 coins"), null);
});
