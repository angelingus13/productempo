"use strict";
const { today, add, next, occurs, scheduled, success, streak } = Engine;
const $ = (s) => document.querySelector(s),
  esc = (s) =>
    String(s ?? "").replace(
      /[&<>"']/g,
      (c) =>
        ({
          "&": "&amp;",
          "<": "&lt;",
          ">": "&gt;",
          '"': "&quot;",
          "'": "&#39;",
        })[c],
    );
let state = { items: [], topics: [], meta: {} },
  page = "home",
  agendaDate = today(),
  agendaView = "day",
  taskFilter = "open",
  query = "",
  habitArchive = false,
  focus = false,
  actions = {},
  seq = 0;
const defaults = {
  work: 25,
  shortBreak: 5,
  longBreak: 15,
  cycles: 4,
  auto: false,
  sound: true,
  vibration: true,
  daily: 100,
  weekly: 500,
  theme: "light",
};
let config = { ...defaults };
function call(action, p = {}) {
  const r = JSON.parse(Native.call(action, JSON.stringify(p)));
  if (r.error) throw Error(r.error);
  return r;
}
function toast(s) {
  $("#toast").textContent = s;
  $("#toast").style.display = "block";
  setTimeout(() => ($("#toast").style.display = "none"), 3500);
}
function act(fn) {
  const key = "a" + ++seq;
  actions[key] = fn;
  return key;
}
function button(text, fn, cls = "") {
  return `<button type="button" class="${cls}" data-action="${act(fn)}">${esc(text)}</button>`;
}
function rows(kind) {
  return state.items.filter((x) => x.kind === kind);
}
function save(o) {
  if (activeEditorDraft && activeEditorDraft.seed.id === o.id) {
    o = call("saveEditor", { item: o, expected: activeEditorDraft.base });
    activeEditorDraft.base = JSON.parse(JSON.stringify(o));
    state = call("load");
    return;
  } else call("save", o);
  if (o.kind === "habit") {
    state = call("load");
    return;
  }
  const i = state.items.findIndex((x) => x.id === o.id);
  if (i >= 0) state.items[i] = o;
  else state.items.push(o);
}
function meta(k, v) {
  call("meta", { key: k, value: v });
  state.meta[k] = v;
}
function uid() {
  return (
    Date.now().toString(36) + "-" + Math.random().toString(36).slice(2, 10)
  );
}
function fresh(kind) {
  return { id: uid(), kind, title: "", created: Date.now() };
}
function refresh() {
  try {
    state = call("load");
    config = { ...defaults, ...state.meta.settings };
    applyTheme();
    if (!$("#dialog").open && !$("#sheet").open) render();
    else tickLabel();
  } catch (e) {
    toast(e.message);
  }
}
function applyTheme() {
  document.body.classList.toggle("dark", config.theme === "dark");
  call("chrome", { dark: config.theme === "dark" });
}
function card(title, body, cls = "") {
  return `<section class="card ${cls}"><h3>${esc(title)}</h3>${body}</section>`;
}
function progress(n, target) {
  return `<div class="bar"><i style="width:${Math.min(100, Math.max(0, (100 * n) / target))}%"></i></div>`;
}
document.addEventListener("click", (e) => {
  const b = e.target.closest("[data-action]");
  if (b)
    try {
      actions[b.dataset.action]?.();
    } catch (err) {
      toast(err.message);
    }
});
$("#settings-button").onclick = () => setPage("settings");
$("#cancel").onclick = () => $("#dialog").close();
function field(key, label, type = "text", value = "", extra = "") {
  return `<label for="f-${key}">${esc(label)}</label><input id="f-${key}" name="${key}" type="${type}" value="${esc(value)}" ${extra}>`;
}
function area(key, label, value = "") {
  return `<label for="f-${key}">${esc(label)}</label><textarea id="f-${key}" name="${key}">${esc(value)}</textarea>`;
}
function select(key, label, options, value) {
  return `<label for="f-${key}">${esc(label)}</label><select id="f-${key}" name="${key}">${options.map(([v, l]) => `<option value="${esc(v)}" ${String(value) === String(v) ? "selected" : ""}>${esc(l)}</option>`).join("")}</select>`;
}
function check(key, label, value) {
  return `<label><input type="checkbox" name="${key}" ${value ? "checked" : ""}> ${esc(label)}</label>`;
}
const repeats = [
  ["none", "No se repite"],
  ["daily", "Cada día"],
  ["weekly", "Cada semana"],
  ["monthly", "Cada mes"],
  ["2", "Cada 2 días"],
  ["3", "Cada 3 días"],
  ["14", "Cada 2 semanas"],
];
function projects() {
  return [
    ["", "Entrada / sin proyecto"],
    ...rows("project")
      .filter((p) => !p.archived)
      .map((p) => [p.id, p.title]),
  ];
}
function projectName(id) {
  return rows("project").find((p) => p.id === id)?.title || "Entrada";
}
function alarmFor(date, time) {
  return date && time ? new Date(date + "T" + time).getTime() : 0;
}
function completeTask(t) {
  call("taskComplete", { id: t.id, done: !t.done });
  state = call("load");
  render();
}
function matchesTask(t, projectNames) {
  let visible =
    taskFilter === "all" || taskFilter === "done"
      ? taskFilter === "all" || t.done
      : !t.done;
  if (taskFilter === "today") visible = visible && t.date === today();
  if (taskFilter === "overdue") visible = visible && t.date && t.date < today();
  if (taskFilter === "inbox") visible = visible && !t.project;
  if (taskFilter.startsWith("project:"))
    visible = visible && t.project === taskFilter.slice(8);
  let term = query.toLowerCase();
  if (!visible || !term) return visible;
  return (
    visible &&
    [
      t.title,
      t.notes,
      t.tags,
      projectNames.get(t.project) || "Entrada",
      "p" + t.priority,
    ]
      .join(" ")
      .toLowerCase()
      .includes(term)
  );
}
function logHabit(h, day = today()) {
  const rule = Engine.habitRule(h, day);
  let l = rows("log").find((l) => l.habit === h.id && l.date === day);
  form(
    h.title,
    field(
      "date",
      "Día",
      "date",
      day,
      `required min="${Engine.habitStart(h)}" max="${today()}"`,
    ) +
      field(
        "value",
        rule.negative
          ? "Cantidad realizada (0 también cuenta)"
          : `Progreso en ${rule.unit}`,
        "number",
        l?.value ?? (rule.negative ? 0 : rule.target),
        'min="0" step="0.1" required',
      ) +
      area("notes", "Nota del día", l?.notes || ""),
    (d) => {
      if (!scheduled(h, d.date))
        throw Error("Ese día no está programado para este hábito.");
      save({
        id: l?.date === d.date ? l.id : "log-" + h.id + "-" + d.date,
        kind: "log",
        habit: h.id,
        date: d.date,
        value: Number(d.value),
        notes: d.notes,
      });
      state = call("load");
    },
  );
  $("#f-date").addEventListener("change", () => {
    const selected = Engine.habitRule(h, $("#f-date").value);
    $("#f-value").labels[0].textContent = selected.negative
      ? "Cantidad realizada (0 también cuenta)"
      : `Progreso en ${selected.unit}`;
  });
}
function linkOptions() {
  return [
    ["", "Sin vínculo"],
    ...rows("task")
      .filter((t) => !t.done)
      .map((t) => ["task:" + t.id, "Tarea · " + t.title]),
    ...rows("habit")
      .filter((t) => !t.archived)
      .map((t) => ["habit:" + t.id, "Hábito · " + t.title]),
    ...state.topics
      .filter((t) => t.active)
      .map((t) => ["topic:" + t.id, "Repaso · " + t.title]),
  ];
}
function shiftAgenda(n) {
  if (agendaView === "month") {
    let x = new Date(agendaDate + "T12:00:00");
    x.setDate(1);
    x.setMonth(x.getMonth() + n);
    agendaDate = Engine.date(x);
  } else agendaDate = add(agendaDate, n * (agendaView === "week" ? 7 : 1));
  render();
}
function timer() {
  return (
    state.meta.timer || {
      phase: "work",
      duration: config.work,
      count: 0,
      remaining: config.work * 60000,
      running: false,
      title: "Enfoque libre",
      project: "",
      tags: "",
    }
  );
}
function startPause() {
  call("timerCommand", { command: timer().running ? "pause" : "start" });
  state = call("load");
  render();
}
function preset(w, b, l) {
  if (timer().running) {
    toast("Pausa primero la sesión.");
    return;
  }
  config = { ...config, work: w, shortBreak: b, longBreak: l };
  meta("settings", config);
  meta("timer", {
    ...timer(),
    phase: "work",
    duration: w,
    remaining: w * 60000,
    running: false,
    count: 0,
  });
  render();
}
let wallClockOffset = Date.now() - performance.now();
setInterval(() => {
  try {
    const offset = Date.now() - performance.now();
    if (Math.abs(offset - wallClockOffset) > 2000) refresh();
    wallClockOffset = offset;
    let t = timer();
    if (
      t.running &&
      t.end <= Date.now() &&
      !$("#dialog").open &&
      !$("#sheet").open
    )
      refresh();
    else tickLabel();
  } catch (e) {
    toast(e.message);
  }
}, 1000);
