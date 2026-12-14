const assert = require("node:assert/strict");
const e = require("../app/src/main/assets/engine.js");
assert.equal(e.add("2026-03-28", 1), "2026-03-29");
assert.equal(e.add("2026-03-29", 1), "2026-03-30");
assert.equal(e.add("2026-10-25", 1), "2026-10-26");
assert.equal(e.next("2024-01-31", "monthly"), "2024-02-29");
assert.equal(e.next("2026-01-31", "monthly"), "2026-02-28");
assert.equal(
  e.occurs({ date: "2026-01-31", repeat: "monthly" }, "2026-03-31"),
  true,
);
assert.equal(
  e.occurs({ date: "2026-01-31", repeat: "monthly" }, "2026-03-28"),
  false,
);
assert.equal(
  e.occurs(
    { date: "2026-01-31", repeat: "monthly", until: "2026-02-28" },
    "2026-03-31",
  ),
  false,
);
assert.equal(
  e.occurs({ date: "2026-09-20", repeat: "weekly" }, "2026-09-27"),
  true,
);
assert.equal(e.occurs({ date: "2026-09-20", repeat: "3" }, "2026-09-23"), true);
const h = {
  id: "h",
  start: "2026-09-14",
  days: "1,2,3,4,5",
  target: 1,
  negative: false,
};
const logs = ["2026-09-17", "2026-09-18"].map((date) => ({
  habit: "h",
  date,
  value: 1,
}));
assert.equal(e.streak(h, logs, "2026-09-20"), 2);
assert.equal(e.streak(h, logs, "2026-09-21"), 2);
assert.equal(e.streak(h, logs, "2026-09-22"), 0);
assert.equal(
  e.success({ ...h, negative: true, target: 0 }, { value: 0 }),
  true,
);
assert.equal(e.success({ ...h, negative: true, target: 0 }, undefined), false);
assert.equal(e.scheduled(h, "2026-09-13"), false);
console.log("16 calendar, recurrence and habit assertions passed.");
