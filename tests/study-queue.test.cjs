"use strict";
const assert = require("node:assert/strict");
const { readFileSync } = require("node:fs");
const { runInNewContext } = require("node:vm");
const source = require.resolve("../app/src/main/assets/study-queue.js");
const { select, stats, forecast } = require(source);

const today = "2024-02-29";
const topic = (id, title, nextDue = today, category = "Física") => ({
  id,
  title,
  nextDue,
  category,
  active: true,
});
const topics = Object.freeze([
  topic(1, "Óptica"),
  topic(2, "Ñandú", today, "Biología"),
  topic(3, "Núcleo"),
  {
    ...topic(4, "Álgebra lineal", "2024-02-28", "Matemáticas"),
    notes: "Matriz inversa",
  },
  topic(5, "Luz", "2024-03-01"),
  topic(6, "Zonas", "2023-12-31"),
  { ...topic(7, "Finalizado"), active: false },
  topic(8, "óptica"),
  topic("1", "Óptica"),
  topic(9, "Fuera de la semana", "2024-03-07"),
  topic(10, "Fecha imposible", "2024-02-30"),
  { ...topic(11, "Estado inválido"), active: "false" },
].map(Object.freeze));
const ids = (options = {}) =>
  select(topics, { today, ...options }).map((t) => t.id);

// Equal titles keep their input order, while repeated IDs appear only once.
assert.deepEqual(ids(), [6, 4, 3, 2, 1, 8]);
assert.deepEqual(ids({ scope: "upcoming" }), [5, 9]);
assert.deepEqual(ids({ scope: "finished", query: "finalizado" }), [7]);
assert.deepEqual(ids({ scope: "all", limit: 0 }), [6, 4, 3, 2, 1, 8, 5, 9]);
assert.deepEqual(ids({ scope: "all", limit: 5 }), [6, 4, 3, 2, 1]);
assert.deepEqual(ids({ category: "Física", query: " ÓP ti ca " }), [1, 8]);
assert.deepEqual(ids({ category: "Biología", query: "óptica" }), []);
assert.deepEqual(ids({ query: "algebraLINEAL" }), [4]);
assert.deepEqual(ids({ query: "MATRIZ  inversa" }), [4]);
assert.deepEqual(ids({ query: "biologia" }), [2]);
assert.deepEqual(ids({ query: "  \t " }), ids());
assert.equal(select(topics, { today })[0], topics[5]);

const batch = Array.from({ length: 22 }, (_, i) =>
  topic(22 - i, "Tema " + (22 - i)),
);
for (const limit of [5, 10, 20]) {
  const queue = select(batch, { today, limit });
  assert.equal(queue.length, limit);
  assert.equal(queue[0].id, 1);
  assert.equal(queue.at(-1).id, limit);
}
assert.deepEqual(stats(topics, today), {
  overdue: 2,
  dueToday: 4,
  upcoming: 2,
  total: 8,
});
assert.deepEqual(stats([], today), {
  overdue: 0,
  dueToday: 0,
  upcoming: 0,
  total: 0,
});
assert.deepEqual(forecast(topics, today), [
  { date: "2024-02-29", count: 6 },
  { date: "2024-03-01", count: 1 },
  { date: "2024-03-02", count: 0 },
  { date: "2024-03-03", count: 0 },
  { date: "2024-03-04", count: 0 },
  { date: "2024-03-05", count: 0 },
  { date: "2024-03-06", count: 0 },
]);
assert.deepEqual(forecast(topics, today, 0), []);
for (const dates of [
  ["2024-02-28", "2024-02-29", "2024-03-01"],
  ["2026-02-28", "2026-03-01", "2026-03-02"],
  ["2026-03-28", "2026-03-29", "2026-03-30"],
  ["2026-10-24", "2026-10-25", "2026-10-26"],
  ["2026-12-31", "2027-01-01", "2027-01-02"],
]) {
  assert.deepEqual(forecast([], dates[0], 3).map((day) => day.date), dates);
}

// Android loads the same file as a standalone script without CommonJS.
const context = { window: {} };
runInNewContext(readFileSync(source, "utf8"), context);
assert.equal(context.window.StudyQueue.select(topics, { today }).length, 6);
console.log("Study session filters, priorities and local calendar forecasts passed.");
