"use strict";

const assert = require("node:assert/strict");
const { execFileSync } = require("node:child_process");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { chromium } = require("playwright");

(async () => {
  execFileSync(process.execPath, [path.resolve(__dirname, "../scripts/demo.cjs")]);
  const demo = pathToFileURL(path.resolve(__dirname, "../dist/productempo.html"));
  const browser = await chromium.launch({
    executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined,
  });
  try {
    const page = await browser.newPage({ offline: true, colorScheme: "light" });
    page.setDefaultTimeout(5000);
    const errors = [];
    page.on("pageerror", (e) => errors.push(e.message));
    page.on("console", (e) => { if (e.type() === "error") errors.push(e.text()); });
    const requests = [];
    page.on("request", (r) => requests.push(r.url()));
    const click = (name) => page.getByRole("button", { name, exact: true }).click();
    await page.goto(demo.href);
    assert.deepEqual(errors, []);
    assert.deepEqual(requests, [demo.href]);
    assert.equal(await page.locator("#nav").isVisible(), false);
    await click("Modo oscuro");
    await click("Probar con 3 ejemplos");
    await page.locator("#recall-input").fill("<b>clorofila</b>");
    for (const grade of ["Otra vez", "Lo recuerdo", "Muy fácil"]) {
      await click("Mostrar mis notas");
      await click(grade);
    }
    await click("Practicar de nuevo (1)");
    await click("Salir");
    await page.getByRole("button", { name: "Probar con 3 ejemplos" }).waitFor();
    assert.deepEqual(errors, []);
    assert.deepEqual(requests, [demo.href]);
    console.log("Standalone study demo passed offline.");
  } finally {
    await browser.close();
  }
})().catch((e) => {
  console.error(e);
  process.exitCode = 1;
});
