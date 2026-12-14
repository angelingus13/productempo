"use strict";
const assert = require("node:assert/strict");
const path = require("node:path");
const { pathToFileURL } = require("node:url");
const { chromium } = require("playwright");

const app = pathToFileURL(
  path.resolve(__dirname, "../app/src/main/assets/index.html"),
);
const instant = new Date("2026-10-19T15:00:00Z");
const answer = "Las mitocondrias aprovechan la energía de los nutrientes para producir ATP.";
const biology = "Biología";

// Monday 19 October. Only six active biology questions containing «célula» are due.
const topics = [
  [17, "¿Cómo obtiene energía la célula?", "Las mitocondrias producen ATP mediante la respiración celular. El ATP aporta energía a la célula."],
  [18, "¿Qué hace la membrana celular?", "Regula qué sustancias entran en la célula y cuáles salen."],
  [19, "¿Dónde está el ADN?", "En una célula eucariota, casi todo el ADN se encuentra en el núcleo."],
  [19, "¿Para qué sirven los ribosomas?", "Fabrican las proteínas de la célula a partir de las instrucciones del ARN mensajero."],
  [19, "¿Qué es la mitosis?", "Es la división del núcleo de una célula en dos núcleos con la misma información genética."],
  [19, "¿Qué ocurre en la ósmosis?", "El agua cruza la membrana de la célula hacia el lado con más solutos no permeables."],
  [18, "¿Cómo funciona una célula solar?", "Transforma la energía de la luz en electricidad.", "Física"],
  [18, "¿Qué transporta la hemoglobina?", "Lleva oxígeno de los pulmones a los tejidos."],
  [16, "¿Qué es una célula?", "La unidad básica de los seres vivos.", biology, false],
  [20, "¿Qué es el citoplasma?", "Es el contenido de la célula entre la membrana y el núcleo."],
  [20, "¿Qué es un gen?", "Un segmento de ADN con información para producir ARN."],
  [21, "¿Qué es un tejido?", "Un conjunto de células que realizan una función común."],
  [22, "¿Qué es la fotosíntesis?", "La conversión de energía luminosa en energía química."],
  [22, "¿Dónde se capta la luz?", "En los pigmentos de los cloroplastos de la célula vegetal."],
  [22, "¿Qué es una enzima?", "Un catalizador biológico que acelera una reacción química."],
  [23, "¿Qué guarda una vacuola?", "Agua y otras sustancias en la célula vegetal."],
  [24, "¿Cómo actúa un anticuerpo?", "Se une de forma específica a un antígeno."],
  [24, "¿Qué es la difusión?", "El movimiento neto de partículas hacia zonas con menor concentración."],
  [25, "¿Qué forma un órgano?", "Varios tejidos que cooperan para cumplir una función."],
].map(([day, title, notes, category = biology, active = true], index) => ({
  id: index + 1,
  title,
  notes,
  category,
  active,
  nextDue: "2026-10-" + day,
  completedCount: 1,
  step: 1,
  intervals: "1,3,7,14,30",
}));

// The Android tests cover scheduling and transactions. This bridge verifies the
// WebView contract, including which card and receipt a request to undo targets.
function installBridge(topics) {
  const data = {
    version: 3,
    topics,
    history: [],
    items: [],
    meta: {},
    categories: [...new Set(topics.map((topic) => topic.category))],
  };
  let last;
  const calls = [];
  window.testCalls = calls;
  window.testHistory = data.history;
  window.testDropTopics = () => { data.topics = []; };
  window.Native = {
    call(action, raw) {
      const request = JSON.parse(raw);
      calls.push({ action, request });
      if (action === "load") return JSON.stringify(data);
      if (action === "review" || action === "undoReview") {
        const { id, grade } = request;
        const topic = topics.find((t) => t.id === id);
        if (!topic) return JSON.stringify({ error: "No existe ese tema." });
        if (action === "review") {
          if (window.testRejectGrade)
            return JSON.stringify({ error: "No se pudo guardar la valoración." });
          last = { id, before: { ...topic }, token: "receipt-" + calls.length };
          const offset = { again: 1, hard: 1, good: 3, easy: 4 }[grade];
          topic.nextDue = Engine.add(Engine.today(), offset);
          topic.completedCount++;
          data.history.push({ topicId: id, completedAt: Date.now(), grade });
          return JSON.stringify({
            ok: true,
            id,
            undoToken: last.token,
            nextDue: topic.nextDue,
            active: topic.active,
          });
        }
        if (
          !last ||
          last.id !== id ||
          request.undoToken !== last.token ||
          window.testRejectUndo
        ) {
          return JSON.stringify({
            error: "El repaso ha cambiado o ya no se puede deshacer.",
          });
        }
        Object.assign(topic, last.before);
        data.history.pop();
        last = null;
        return JSON.stringify({
          ok: true,
          id,
          nextDue: topic.nextDue,
          active: topic.active,
        });
      }
      return '{"ok":true}';
    },
  };
}

const button = (page, name) => page.getByRole("button", { name, exact: true });
const recall = (page) => page.locator("#recall-input");
const undo = "Deshacer última valoración";
const back = "Volver a mis temas";
const reveal = "Mostrar mis notas";
const demo = "Probar con 3 ejemplos";

async function openLibrary(browser, seed, errors) {
  const page = await browser.newPage({
    viewport: { width: 390, height: 844 },
    locale: "es-ES",
    timezoneId: "Europe/Madrid",
    reducedMotion: "reduce",
  });
  page.setDefaultTimeout(7500);
  page.on("pageerror", (e) => errors.push(e.message));
  await page.clock.setFixedTime(instant);
  await page.addInitScript(installBridge, seed);
  await page.goto(app.href);
  const axe = process.env.AXE_PATH || require.resolve("axe-core/axe.min.js");
  await page.evaluate(require("node:fs").readFileSync(axe, "utf8"));
  await button(page, "Aprender").click();
  return page;
}

async function checkLayout(page) {
  for (const [width, height, size] of [[320, 680, 32], [390, 844, 16]]) {
    await page.setViewportSize({ width, height });
    await page.evaluate((size) => {
      document.documentElement.style.fontSize = size + "px";
    }, size);
    const report = await page.evaluate(async () => {
      const { violations } = await axe.run(document, {
        runOnly: { type: "tag", values: ["wcag2a", "wcag2aa", "wcag21aa"] },
      });
      return {
        overflow: document.documentElement.scrollWidth > innerWidth + 1,
        errors: violations.map(({ id, nodes }) => [id, nodes.map((n) => n.target)]),
      };
    });
    assert.deepEqual(report, { overflow: false, errors: [] });
  }
}

async function screenshot(page, name, dark = false) {
  await page.locator("#toast").waitFor({ state: "hidden" });
  await page.mouse.move(0, 0);
  await page.evaluate((dark) => {
    document.body.classList.toggle("dark", dark);
    window.scrollTo(0, 0);
  }, dark);
  await checkLayout(page);
  assert(
    await page.evaluate(() => document.documentElement.scrollWidth <= innerWidth),
    "Study screens must fit the viewport",
  );
  await page.screenshot({
    path: path.resolve(__dirname, "../screenshots", name + ".png"),
    animations: "disabled",
  });
  if (dark) await page.evaluate(() => document.body.classList.remove("dark"));
}

async function checkPrivacy(page, value) {
  const stored = await page.evaluate(() =>
    JSON.stringify([window.testCalls, localStorage, sessionStorage]),
  );
  assert(!stored.includes(value), "Recall text must stay in memory");
}

async function grade(page, label) {
  assert.equal(await recall(page).inputValue(), "");
  await button(page, reveal).click();
  await button(page, label).click();
}

async function testDemo(browser, errors) {
  const page = await openLibrary(browser, [], errors);
  await screenshot(page, "ejemplos");
  await button(page, demo).click();
  await checkLayout(page);
  const text = "Mi respuesta <provisional> & privada";
  await recall(page).fill(text);
  await button(page, "Hoy").click();
  await button(page, "Aprender").click();
  assert.equal(await recall(page).inputValue(), text);
  await checkPrivacy(page, text);
  await button(page, "Salir").click();
  await button(page, "Seguir repasando").click();
  assert.equal(await recall(page).inputValue(), text);
  await button(page, reveal).click();
  assert(await page.getByText(text, { exact: true }).isVisible());
  await button(page, "Lo recuerdo").click();
  assert.equal(await recall(page).inputValue(), "");
  await button(page, undo).click();
  await grade(page, "Otra vez");
  await grade(page, "Me ha costado");
  await grade(page, "Muy fácil");
  await button(page, back).click();
  await button(page, demo).click();
  await recall(page).fill(text);
  await button(page, "Salir").click();
  await button(page, "Salir y borrar respuesta").click();
  await button(page, demo).click();
  assert.equal(await recall(page).inputValue(), "");
  await recall(page).fill(text);
  await checkPrivacy(page, text);
  const writes = await page.evaluate(() =>
    window.testCalls.filter(({ action }) =>
      ["review", "undoReview", "undo", "saveTopic", "saveTopicEditor"].includes(action),
    ),
  );
  assert.deepEqual(writes, []);
  await page.reload();
  await button(page, "Aprender").click();
  await button(page, demo).click();
  assert.equal(await recall(page).inputValue(), "");
  await page.close();
}

async function testSession(browser, errors) {
  const page = await openLibrary(browser, topics, errors);
  const history = () =>
    page.evaluate(() =>
      window.testHistory.map(({ topicId, grade }) => [topicId, grade]),
    );
  await screenshot(page, "aprender");
  await button(page, "Buscar un tema").click();
  await page.getByLabel("Buscar", { exact: true }).fill("celula");
  await page
    .getByLabel("Categoría", { exact: true })
    .selectOption({ label: biology });
  await button(page, "Buscar").click();
  const limit = page.getByRole("group", { name: "Límite de temas" });
  await button(limit, "5").click();
  await button(page, "Comenzar repaso").click();
  assert(await page.getByText("Tema 1 de 5", { exact: true }).isVisible());
  await page.getByText(topics[0].title, { exact: true }).waitFor();
  assert.equal(await page.getByText(topics[0].notes).isVisible(), false);
  await recall(page).fill(answer);
  await button(page, reveal).click();
  await page.getByText(answer, { exact: true }).waitFor();
  await page.getByText(topics[0].notes).waitFor();
  await screenshot(page, "respuesta", true);
  await button(page, "Otra vez").click();
  assert.equal(await recall(page).inputValue(), "");
  assert.deepEqual(await history(), [[1, "again"]]);
  await recall(page).fill("Una respuesta a medio escribir");
  await button(page, undo).click();
  await button(page, "Seguir escribiendo").click();
  assert.equal(await recall(page).inputValue(), "Una respuesta a medio escribir");
  await button(page, undo).click();
  await button(page, "Borrar y deshacer").click();
  assert.deepEqual(await history(), []);
  await grade(page, "Lo recuerdo");
  await grade(page, "Me ha costado");
  await grade(page, "Muy fácil");
  await grade(page, "Otra vez");
  await grade(page, "Lo recuerdo");
  await button(page, back).waitFor();
  const expected = [
    [1, "good"],
    [2, "hard"],
    [3, "easy"],
    [4, "again"],
    [5, "good"],
  ];
  assert.deepEqual(await history(), expected);
  await screenshot(page, "resumen");
  await button(page, undo).click();
  assert.deepEqual(await history(), expected.slice(0, -1));
  await grade(page, "Muy fácil");
  assert.deepEqual(await history(), [...expected.slice(0, -1), [5, "easy"]]);
  await checkPrivacy(page, answer);

  // An expired native receipt must not rewind the displayed session.
  await page.evaluate(() => {
    window.testRejectUndo = true;
  });
  await button(page, undo).click();
  await page.getByText(/El repaso ha cambiado/).waitFor();
  const saved = await history();
  assert.equal(saved.length, 5);

  // Practice only the two difficult questions, without another native review.
  await button(page, "Practicar de nuevo (2)").click();
  await page.getByText(topics[1].title, { exact: true }).waitFor();
  await grade(page, "Lo recuerdo");
  await page.getByText(topics[3].title, { exact: true }).waitFor();
  await grade(page, "Muy fácil");
  assert.deepEqual(await history(), saved);
  await button(page, back).click();
  await button(page, "Comenzar repaso").waitFor();
  await page.close();
}

async function testLibraryChanges(browser, errors) {
  const page = await openLibrary(browser, [topics[0], topics[8]], errors);
  await button(page, "Completados").click();
  await page.getByText(topics[8].title, { exact: true }).click();
  await button(page, "Practicar sin reactivar").click();
  await grade(page, "Otra vez");
  assert.equal(await page.evaluate(() => window.testHistory.length), 0);
  await button(page, back).click();
  await button(page, "Comenzar repaso").click();
  await grade(page, "Otra vez");
  await button(page, "Practicar de nuevo (1)").click();
  await button(page, reveal).click();
  await page.getByText(topics[0].notes).waitFor();
  await page.evaluate(() => {
    window.testDropTopics();
    refresh();
  });
  assert.equal(await page.getByText(topics[0].notes).count(), 0);
  assert.equal(await page.getByText(topics[0].title).count(), 0);
  await button(page, back).click();
  await button(page, demo).waitFor();
  await page.close();
}

// A failed write must be retryable. Tomorrow's card stays out of today's session.
async function testSingleDue(browser, errors) {
  const page = await openLibrary(browser, [topics[0], topics[9]], errors);
  await button(page, "Comenzar repaso").click();
  await recall(page).fill(answer);
  await button(page, reveal).click();
  await page.evaluate(() => {
    window.testRejectGrade = true;
  });
  await button(page, "Lo recuerdo").click();
  await page.getByText("No se pudo guardar la valoración.").waitFor();
  assert.equal(await page.evaluate(() => window.testHistory.length), 0);
  assert(await page.getByText(answer, { exact: true }).isVisible());
  await page.evaluate(() => {
    window.testRejectGrade = false;
  });
  await button(page, "Lo recuerdo").click();
  await button(page, back).waitFor();
  assert.equal(await page.evaluate(() => window.testHistory.length), 1);
  const writes = await page.evaluate(() =>
    window.testCalls.filter(({ action }) => action === "review"),
  );
  const write = { action: "review", request: { id: 1, grade: "good" } };
  assert.deepEqual(writes, [write, write]);
  await checkPrivacy(page, answer);
  await page.close();
}

(async () => {
  const browser = await chromium.launch({
    headless: true,
    executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined,
  });
  try {
    const errors = [];
    await testDemo(browser, errors);
    await testSession(browser, errors);
    await testSingleDue(browser, errors);
    await testLibraryChanges(browser, errors);
    assert.deepEqual(errors, []);
    console.log("Study demo, private recall, review filters and undo passed.");
  } finally {
    await browser.close();
  }
})().catch((error) => {
  console.error(error);
  process.exitCode = 1;
});
