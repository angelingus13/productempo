const { chromium } = require("playwright");
const path = require("node:path");
const assert = require("node:assert/strict");
(async () => {
  const browser = await chromium.launch({
    headless: true,
    executablePath: process.env.PLAYWRIGHT_EXECUTABLE_PATH || undefined,
  });
  const page = await browser.newPage({ viewport: { width: 412, height: 915 } });
  const errors = [];
  page.on("pageerror", (e) => errors.push(e.message));
  await page.addInitScript(() => {
    let data = {
      version: 3,
      topics: [],
      history: [],
      categories: [],
      items: [],
      meta: {},
    };
    data = JSON.parse(
      localStorage.getItem("topicTestData") || JSON.stringify(data),
    );
    window.testLoadCount = 0;
    let plusPreview = false;
    let trash = [];
    window.testSnapshot = () => JSON.parse(JSON.stringify(data));
    window.Native = {
      call(a, raw) {
        const p = JSON.parse(raw);
        if (a === "saveTopicEditor") {
          const old = data.topics.find((t) => t.id === p.item.id) || null;
          if (JSON.stringify(old) !== JSON.stringify(p.expected))
            return JSON.stringify({
              error:
                "El original cambió o ya no existe. Tu borrador sigue aquí.",
            });
          const t = {
            ...p.item,
            id: p.item.id || Date.now(),
            completedCount: old?.completedCount || 0,
          };
          data.topics = data.topics.filter((x) => x.id !== t.id);
          data.topics.push(t);
          localStorage.setItem("topicTestData", JSON.stringify(data));
          return JSON.stringify(t);
        }

        if (a === "editorDrafts") {
          const drafts = JSON.parse(
            localStorage.getItem("testEditorDrafts") || "{}",
          );
          if (p.operation === "write") drafts[p.id] = p.draft;
          if (p.operation === "clear") delete drafts[p.id];
          localStorage.setItem("testEditorDrafts", JSON.stringify(drafts));
          return JSON.stringify({ drafts });
        }
        if (a === "saveEditor") {
          const old = data.items.find((x) => x.id === p.item.id) || null;
          if (JSON.stringify(old) !== JSON.stringify(p.expected))
            return JSON.stringify({
              error:
                "El original cambió o ya no existe. Tu borrador sigue aquí.",
            });
          data.items = data.items.filter((x) => x.id !== p.item.id);
          data.items.push(p.item);
          return JSON.stringify(p.item);
        }

        if (a === "quickDraft") {
          if (p.operation === "write")
            localStorage.setItem(
              "testQuickDraft",
              JSON.stringify({ id: p.id, title: p.title, when: p.when }),
            );
          if (p.operation === "clear")
            localStorage.removeItem("testQuickDraft");
          return localStorage.getItem("testQuickDraft") || "{}";
        }
        if (a === "load") {
          window.testLoadCount++;
          return JSON.stringify(data);
        }
        if (a === "plusStatus")
          return JSON.stringify({
            active: plusPreview,
            preview: plusPreview,
            debug: true,
            configured: false,
            canBuy: false,
            message: "Compras sin configurar",
          });
        if (a === "plusPreview") plusPreview = p.on;
        if (
          ["plusPlan", "plusApply", "plusTemplate", "plusReport"].includes(a) &&
          !plusPreview
        )
          return JSON.stringify({ error: "Plus requerido" });
        if (a === "plusReport")
          return JSON.stringify({
            start: "2026-09-08",
            end: "2026-09-21",
            current: 50,
            previous: 25,
            sessions: 2,
            days: [
              { date: "2026-09-20", value: 25 },
              { date: "2026-09-21", value: 25 },
            ],
          });
        if (a === "plusPlan")
          return JSON.stringify({
            blocks: p.tasks.map((t, i) => ({
              id: "block" + i,
              kind: "event",
              title: data.items.find((x) => x.id === t.id).title,
              date: p.date,
              start: "10:00",
              end: "10:25",
              repeat: "none",
              reminder: -1,
            })),
            unplaced: [],
          });
        if (a === "plusApply") {
          data.items.push(...p.preview);
          return JSON.stringify({ count: p.preview.length });
        }
        if (a === "plusTemplate") {
          let t = data.items.find((x) => x.id === p.id);
          data.items.push(
            ...t.steps.map((title, i) => ({
              id: "batch-" + p.token + "-" + i,
              kind: "task",
              title,
              date: p.date,
              priority: 2,
              subtasks: [],
            })),
          );
          return JSON.stringify({ count: t.steps.length });
        }

        if (a === "save") {
          data.items = data.items.filter((x) => x.id !== p.id);
          data.items.push(p);
        }
        if (a === "meta") data.meta[p.key] = p.value;
        // Native business rules are exercised by Robolectric; this adapter drives UI state.
        if (a === "taskComplete") {
          const task = data.items.find((x) => x.id === p.id);
          task.done = p.done;
          task.completed = p.done ? Date.now() : 0;
        }
        if (a === "timerCommand") {
          const timer = (data.meta.timer ||= {
            phase: "work",
            duration: 25,
            remaining: 1500000,
            count: 0,
            running: false,
          });
          if (p.command === "start") {
            timer.running = true;
            timer.end = Date.now() + timer.remaining;
          }
          if (p.command === "pause") {
            timer.remaining = Math.max(0, timer.end - Date.now());
            timer.running = false;
          }
          if (p.command === "reset") {
            timer.running = false;
            timer.remaining = timer.duration * 60000;
          }
        }
        if (a === "trashList") return JSON.stringify({ items: trash });
        if (a === "trashRestore") {
          const entry = trash.find((x) => x.item.id === p.id);
          if (entry.item.kind === "topic") {
            data.topics.push(entry.item.topic);
            data.history.push(...entry.item.history);
          } else data.items.push(entry.item);
          trash = trash.filter((x) => x.item.id !== p.id);
        }
        if (a === "trashPurge") trash = trash.filter((x) => x.item.id !== p.id);
        if (a === "delete") {
          const item = data.items.find((x) => x.id === p.id);
          if (item && ["task", "habit", "event"].includes(item.kind))
            trash.push({ item, deletedAt: Date.now() });
        }
        if (a === "delete")
          data.items = data.items.filter((x) => x.id !== p.id);
        if (a === "saveTopic") {
          data.topics = data.topics.filter((x) => x.id !== p.id);
          data.topics.push({
            ...p,
            id: p.id || Date.now(),
            completedCount: p.completedCount || 0,
          });
        }
        if (a === "deleteTopic") {
          const topic = data.topics.find((x) => x.id === p.id);
          if (topic)
            trash.push({
              item: {
                id: "topic:" + p.id,
                kind: "topic",
                title: topic.title,
                topic,
                history: data.history.filter((h) => h.topicId === p.id),
              },
              deletedAt: Date.now(),
            });
          data.topics = data.topics.filter((x) => x.id !== p.id);
          data.history = data.history.filter((h) => h.topicId !== p.id);
        }
        if (a === "review") {
          let t = data.topics.find((t) => t.id === p.id);
          t.nextDue = "2099-01-01";
          t.completedCount++;
          data.history.push({ topicId: t.id, completedAt: Date.now() });
        }
        return '{"ok":true}';
      },
    };
  });

  const { pathToFileURL } = require("node:url");
  await page.goto(pathToFileURL(path.resolve(__dirname, "../app/src/main/assets/index.html")).href);
  await page.evaluate(() => editTopic());
  await page
    .getByLabel("¿Qué estás aprendiendo?", { exact: true })
    .fill("Aprender con preguntas");
  await page
    .getByLabel("Tus notas o respuesta", { exact: true })
    .fill("Recordar antes de releer.\n¿Por qué funciona? 🎯");
  await page
    .locator('input[name="active"]')
    .evaluate((e) => (e.closest("details").open = true));
  await page.locator('input[name="active"]').uncheck();
  const draftId = await page.evaluate(() => activeEditorDraft.seed.id);
  assert.equal(await page.evaluate(() => state.topics.length), 0);
  await page.reload();
  await page.getByRole("button", { name: /Continuar borradores/ }).click();
  await page.getByRole("button", { name: /Aprender con preguntas/ }).click();
  assert.equal(await page.evaluate(() => activeEditorDraft.seed.id), draftId);
  assert.equal(
    await page
      .getByLabel("Tus notas o respuesta", { exact: true })
      .inputValue(),
    "Recordar antes de releer.\n¿Por qué funciona? 🎯",
  );
  assert.equal(await page.locator('input[name="active"]').isChecked(), false);
  await page.locator("#submit-form").click();
  assert.equal(await page.evaluate(() => state.topics.length), 1);
  assert.equal(await page.evaluate(() => editorDrafts().length), 0);
  await page.evaluate(() => editTopic(state.topics[0]));
  await page
    .getByLabel("Tus notas o respuesta", { exact: true })
    .fill("Notas que no quiero perder");
  await page.reload();
  await page.evaluate(() => resumeEditorDraft(editorDrafts()[0]));
  await page.evaluate(() =>
    call("review", { id: state.topics[0].id, grade: "good" }),
  );
  await page.locator("#submit-form").click();
  assert.match(await page.locator("#error").innerText(), /original cambió/);
  assert.equal(
    await page.evaluate(() => call("load").topics[0].completedCount),
    1,
  );
  await page
    .getByRole("button", { name: "Revisar estos cambios como una copia nueva" })
    .click();
  assert.equal(await page.evaluate(() => activeEditorDraft.base), null);
  await page.locator("#submit-form").click();
  assert.equal(await page.evaluate(() => state.topics.length), 2);
  assert.equal(await page.evaluate(() => state.topics[0].completedCount), 1);
  assert.equal(await page.evaluate(() => state.topics[1].completedCount), 0);
  assert.equal(await page.evaluate(() => state.history.length), 1);
  // Invalid intervals leave both text and persisted draft available for correction.
  await page.evaluate(() => editTopic());
  await page
    .getByLabel("¿Qué estás aprendiendo?", { exact: true })
    .fill("Borrador pendiente");
  await page
    .locator('input[name="intervals"]')
    .evaluate((e) => (e.closest("details").open = true));
  await page.locator('input[name="intervals"]').fill("1,0,3");
  await page.locator("#submit-form").click();
  assert.equal(await page.evaluate(() => state.topics.length), 2);
  assert.equal(await page.evaluate(() => editorDrafts().length), 1);
  assert.match(await page.locator("#error").innerText(), /intervalos enteros/);
  assert.equal(await page.evaluate(()=>document.activeElement.id),"error");
  assert(await page.locator("#error").evaluate(e=>{const r=e.getBoundingClientRect(),f=document.querySelector("#form footer").getBoundingClientRect();return r.top>=0&&r.bottom<=f.top;}));
  await page.screenshot({
    path: path.resolve(__dirname, "../screenshots/25-borrador-tema.png"),
  });
  await page.locator("#cancel").click();
  await page.locator("#discard-editing").click();
  assert.equal(await page.evaluate(() => editorDrafts().length), 0);
  assert.deepEqual(errors, []);
  await browser.close();
  console.log(
    "PASS: new/existing topic recovery, notes and active checkbox, stable draft identity, review conflict, independent copy without duplicate history, validation preserves draft.",
  );
})().catch((e) => {
  console.error(e);
  process.exit(1);
});
