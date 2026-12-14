"use strict";
const { execFileSync } = require("node:child_process");
const path = require("node:path");
const env = {
  ...process.env,
  AXE_PATH: process.env.AXE_PATH || require.resolve("axe-core/axe.min.js"),
};
const tests = [
  "engine",
  "study-queue",
  "study-session",
  "demo",
  "habit-metrics",
  "habit-consistency",
  "habit-rules",
  "ui",
  "performance",
  "first-home",
  "editor-drafts",
  "topic-drafts",
  "accessibility",
];
for (const name of tests) {
  process.stdout.write(`Running ${name}\n`);
  execFileSync(process.execPath, [path.join(__dirname, `${name}.test.cjs`)], {
    env,
    stdio: "inherit",
  });
}
console.log(
  "All JavaScript and browser suites passed. Android tests must run separately with Gradle.",
);
