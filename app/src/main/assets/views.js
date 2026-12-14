"use strict";
// Presentation layer. Data writes stay in app.js and the native SQLite bridge.
let planTab = "tasks",
  pomoTab = "timer",
  habitTab = "today",
  taskSearchOpen = false;
const paths = {
  cloud: "M7 18H5a4 4 0 0 1-1-8 7 7 0 0 1 13-2 5 5 0 0 1 2 10h-2M12 12v9m-3-3 3 3 3-3",
  home: "M3 11 12 3l9 8M5 10v10h5v-6h4v6h5V10",
  plan: "M8 4H5v17h14V4h-3M9 3h6v4H9zM8 12h8M8 16h5",
  timer: "M9 2h6M12 8v5l3 2M18 5l2 2M20 14a8 8 0 1 1-16 0 8 8 0 0 1 16 0",
  habit: "M20 5c-9-2-16 3-14 10 2 7 12 5 14-10ZM5 20l9-10",
  book: "M12 5v16M12 5C8 2 4 3 2 4v15c4-2 7-1 10 2 3-3 6-4 10-2V4c-4-1-7-2-10 1Z",
  plus: "M12 5v14M5 12h14",
  arrow: "M5 12h14M14 7l5 5-5 5",
  chevron: "m9 6 6 6-6 6",
  back: "m15 6-6 6 6 6",
  check: "m5 12 4 4L19 6",
  search: "M20 20l-5-5M17 10a7 7 0 1 1-14 0 7 7 0 0 1 14 0",
  more: "M4 12h1m6.5 0h1m6.5 0h1",
  calendar:
    "M5 4h14a2 2 0 0 1 2 2v14H3V6a2 2 0 0 1 2-2ZM7 2v4M17 2v4M3 9h18M7 13h2M13 13h2M7 17h2",
  reset: "M4 8a9 9 0 1 1 0 9M4 3v5h5",
  expand: "M8 3H3v5M16 3h5v5M3 16v5h5M21 16v5h-5",
  settings: "M4 7h16M4 17h16M8 4v6m8 4v6",
  folder: "M3 6h6l2 3h10v11H3ZM3 6V4h7l2 2h8v3",
  archive: "M3 4h18v5H3ZM5 9v12h14V9M9 13h6",
  download: "M12 3v12m-5-5 5 5 5-5M4 17v4h16v-4",
  moon: "M19 15A8 8 0 0 1 9 5a8 8 0 1 0 10 10Z",
  bell: "M6 9a6 6 0 0 1 12 0v6l2 2H4l2-2ZM10 21h4",
  chart: "M4 20V10M12 20V4M20 20v-7",
  edit: "m4 15 11-11 5 5L9 20H4ZM13 6l5 5",
  trash: "M4 6h16M9 3h6M6 6l1 15h10l1-15M10 10v7M14 10v7",
  shield: "M12 2 3 6v6c0 5 9 10 9 10s9-5 9-10V6ZM8 12l3 3 5-6",
  clock: "M12 7v6h4M21 12a9 9 0 1 1-18 0 9 9 0 0 1 18 0",
};
function icon(name) {
  return `<svg class="icon" viewBox="0 0 24 24" aria-hidden="true"><path ${name === 'more' ? 'stroke-width="3"' : ''} d="${paths[name] || paths.plus}"/></svg>`;
}
function iconButton(name, label, fn, cls = "") {
  return `<button type="button" class="icon-button ${cls}" aria-label="${esc(label)}" data-action="${act(fn)}">${icon(name)}</button>`;
}
function menuItem(name, label, description, fn, cls = "") {
  return `<button type="button" class="menu-item ${cls}" data-action="${act(fn)}">${icon(name)}<span class="menu-copy"><strong>${esc(label)}</strong>${description ? `<small>${esc(description)}</small>` : ""}</span><span class="chevron">${icon("chevron")}</span></button>`;
}
function head(title, subtitle) {
  return `<div class="page-head"><h1>${esc(title)}</h1><p>${esc(subtitle)}</p></div>`;
}
function section(title, label, fn) {
  return `<div class="section-head"><h2>${esc(title)}</h2>${label ? button(label, fn, "text-button") : ""}</div>`;
}
function empty(
  title,
  description = "",
  label = "",
  fn = () => {},
  name = "plan",
) {
  return `<div class="empty"><span class="item-icon">${icon(name)}</span><h3>${esc(title)}</h3>${description ? `<p>${esc(description)}</p>` : ""}${label ? button(label, fn, "secondary") : ""}</div>`;
}
function dateLabel(d) {
  if (!d) return "Sin fecha";
  if (d === today()) return "Hoy";
  if (d === add(today(), 1)) return "Mañana";
  return new Date(d + "T12:00:00").toLocaleDateString("es", {
    day: "numeric",
    month: "short",
  });
}
function render() {
  actions = {};
  seq = 0;
  const nav = [
    ["home", "Hoy", "home"],
    [planTab, "Plan", "calendar"],
    ["pomo", "Enfoque", "timer"],
    ["habits", "Hábitos", "habit"],
    ["reviews", "Aprender", "book"],
  ];
  $("#nav").innerHTML = nav
    .map(
      ([p, label, i]) =>
        `<button type="button" class="${page === p || (["tasks", "agenda"].includes(page) && label === "Plan") ? "active" : ""}" ${page === p ? 'aria-current="page"' : ""} data-action="${act(() => setPage(p))}"><span class="nav-icon">${icon(i)}</span><span>${label}</span></button>`,
    )
    .join("");
  $("#app").innerHTML = (
    {
      home,
      tasks,
      agenda,
      pomo,
      habits,
      reviews,
      settings,
      search: searchWorkspace,
    }[page] || home
  )();
  document.body.classList.toggle("focus", focus);
  tickLabel();
}
function setPage(p) {
  if ($("#dialog").open && formHasChanges()) {
    requestFormClose(() => setPage(p));
    return;
  }
  $("#dialog").close();
  $("#sheet").close();
  if (page === "pomo" && p !== "pomo" && focus) {
    focus = false;
    call("focus", { on: false });
  }
  if (p === "tasks" || p === "agenda") planTab = p;
  page = p;
  render();
  window.scrollTo(0, 0);
  $("#app").focus({ preventScroll: true });
}
function sheet(title, body) {
  $("#dialog").close();
  $("#sheet-body").innerHTML =
    `<div class="sheet-heading"><h2 id="sheet-title">${esc(title)}</h2></div>${body}`;
  if (!$("#sheet").open) $("#sheet").showModal();
}
function form(title, html, fn, submit = "Guardar") {
  activeQuickDraft = null;
  activeEditorDraft = null;
  if ($("#sheet").open) $("#sheet").close();
  $("#fields").innerHTML = `<h2 id="form-title">${esc(title)}</h2>${html}`;
  $("#error").textContent = "";
  $("#submit-form").textContent = submit;
  $("#form").onsubmit = (e) => {
    e.preventDefault();
    try {
      const d = Object.fromEntries(new FormData(e.target));
      fn(d);
      finishEditorDraft();
      formBaseline = "";
      activeQuickDraft = null;
      $("#dialog").close();
      render();
    } catch (err) {
      $("#error").textContent = err.message;
      if (activeEditorDraft && err.message.startsWith("El original cambió")) {
        const copy = document.createElement("button");
        copy.type = "button";
        copy.className = "text-button";
        copy.textContent = "Revisar estos cambios como una copia nueva";
        copy.onclick = copyEditorDraft;
        $("#error").append(copy);
      }
      $("#error").focus({preventScroll:true});
      $("#error").scrollIntoView({block:"center",behavior:"instant"});
    }
  };
  formBaseline = formFingerprint();
  if (!$("#dialog").open) $("#dialog").showModal();
}
function details(title, content) {
  return `<details><summary>${esc(title)}</summary>${content}</details>`;
}
function grid(a, b) {
  return `<div class="form-grid"><div>${a}</div><div>${b}</div></div>`;
}
$("#close-sheet").onclick = () => $("#sheet").close();
$("#form").addEventListener(
  "invalid",
  (e) => {
    let d = e.target.closest("details");
    while (d) {
      d.open = true;
      d = d.parentElement.closest("details");
    }
  },
  true,
);
for (const id of ["dialog", "sheet"])
  $("#" + id).addEventListener("click", (e) => {
    if (e.target === e.currentTarget) {
      const r = e.target.getBoundingClientRect();
      if (
        e.clientX < r.left ||
        e.clientX > r.right ||
        e.clientY < r.top ||
        e.clientY > r.bottom
      )
        id === "dialog" ? requestFormClose() : e.target.close();
    }
  });
window.handleBack = () => {
  if ($("#discard-dialog").open) {
    $("#discard-dialog").close();
    return;
  }
  if ($("#dialog").open) {
    requestFormClose();
    return;
  }
  if ($("#sheet").open) {
    $("#sheet").close();
    return;
  }
  if (focus) {
    focus = false;
    call("focus", { on: false });
    render();
    return;
  }
  if (page === "reviews" && studyRun) {
    leaveStudy();
    return;
  }
  if (page !== "home") {
    setPage("home");
    return;
  }
  call("exit");
};
function home() {
  if (
    !state.items.length &&
    !state.topics.length &&
    !(state.history || []).length &&
    !state.meta.timer?.duration
  )
    return firstHome();
  const due = state.topics.filter((t) => t.active && t.nextDue <= today()),
    pending = rows("task")
      .filter(
        (t) =>
          !t.done &&
          (t.date <= today() || !t.date) &&
          !planRecord("day", today()).priorities.includes(t.id),
      )
      .sort((a, b) => a.priority - b.priority),
    mins = rows("session")
      .filter((s) => s.date === today())
      .reduce((n, s) => n + s.minutes, 0),
    hs = rows("habit").filter((h) => !h.archived && scheduled(h, today())),
    achieved = hs.filter((h) =>
      success(
        h,
        rows("log").find((l) => l.habit === h.id && l.date === today()),
      ),
    ).length;
  return (
    editorDraftMenu() +
    `<div class="page-head"><div class="eyebrow">${esc(new Date().toLocaleDateString("es", { weekday: "long", day: "numeric", month: "long" }))}</div><h1 style="margin-top:10px">Tu día, a la vista.</h1></div><div class="dashboard-grid"><div><section class="card hero"><div class="eyebrow">ENFOQUE</div><h2>${timer().running ? "Sesión en marcha" : "¿Por dónde empezamos?"}</h2><p>${timer().running ? "Tu sesión de enfoque sigue en marcha." : `Un bloque de ${config.work} minutos. El resto puede esperar.`}</p>${button(timer().running ? "Volver a mi sesión" : "Preparar sesión", () => setPage("pomo"), "primary")}</section><div class="stats-strip"><div class="stat"><strong>${mins}<span style="font-size:11px"> min</span></strong><span class="label">de enfoque</span></div><div class="stat"><strong>${due.length}</strong><span class="label">repasos para hoy</span></div><div class="stat"><strong>${achieved}<span style="font-size:14px;color:var(--sub)"> / ${hs.length}</span></strong><span class="label">hábitos logrados</span></div></div></div><div>${dailyPriorities()}${section("Tareas pendientes", "Ver tareas", () => setPage("tasks"))}${pending.length ? `<div class="list">${pending.slice(0, 3).map(taskCard).join("")}</div>` : empty("Nada pendiente por aquí", "Añade una tarea cuando tengas algo en mente.", "Añadir tarea", () => editTask())}${pending.length ? button("+ Añadir una tarea", () => editTask(), "text-button") : ""}${section("Hábitos de hoy", "Mis hábitos", () => setPage("habits"))}${
      hs.length
        ? `<div class="list">${hs
            .slice(0, 2)
            .map((h) => habitSummary(h))
            .join("")}</div>`
        : empty(
            "¿Qué quieres repetir?",
            "Leer, caminar, practicar… Elige un hábito y tus días.",
            "Crear hábito",
            () => editHabit(),
            "habit",
          )
    }${section("Mi siguiente bloque", "Ver agenda", () => setPage("agenda"))}${nextAppointment()}</div></div>`
  );
}
function nextAppointment() {
  const events = rows("event")
    .filter((e) => occurs(e, today()) && alarmFor(today(), e.end) > Date.now())
    .sort((a, b) => a.start.localeCompare(b.start));
  if (!events.length)
    return `<div class="card" style="display:flex;gap:14px;align-items:center"><span class="item-icon">${icon("calendar")}</span><div><h3 style="margin:0">Sin más bloques para hoy</h3><p class="muted" style="margin-top:5px">Consulta la agenda para planificar otro día.</p></div></div>`;
  let e = events[0];
  return `<div class="list">${menuItem("clock", e.title, `${e.start} — ${e.end} · ${e.category || "Personal"}`, () => eventDetail(e))}</div>`;
}
function planHeader() {
  return (
    head("Tu planificación", "Tareas y agenda, en el mismo sitio.") +
    `<details class="plan-tools"><summary>Organizar mi plan</summary><div class="planning-access">${button("Herramientas Plus", plusHome, "secondary")}${button("Mi semana", () => weekSheet(), "secondary")}${button("Cierre del día", () => reflectionSheet(), "quiet")}</div></details><div class="segments" aria-label="Vistas de planificación">${button("Tareas", () => setPage("tasks"), page === "tasks" ? "active" : "")}${button("Agenda", () => setPage("agenda"), page === "agenda" ? "active" : "")}</div>`
  );
}
function taskCard(t) {
  const sub = t.subtasks || [],
    checked = sub.filter((s) => s.done).length;
  return `<div class="item"><button type="button" class="check-button" aria-label="${esc((t.done ? "Reabrir " : "Completar ") + t.title)}" data-action="${act(
    () => {
      completeTask(t);
      toast(t.done ? "Tarea reabierta" : "Tarea completada");
    },
  )}"><span class="check-circle ${t.done ? "checked" : ""}">${t.done ? icon("check") : ""}</span></button><button class="item-main" data-action="${act(() => taskDetail(t))}"><span class="item-title ${t.done ? "done" : ""}">${esc(t.title)}</span><span class="item-meta"><i class="priority-dot priority-${Number(t.priority)}"></i>${esc(projectName(t.project))} · ${dateLabel(t.date)}${sub.length ? " · " + checked + "/" + sub.length : ""}</span></button><span class="chevron">${icon("chevron")}</span></div>`;
}
let taskPage = 0,
  taskPageKey = "";
function tasks() {
  const key = JSON.stringify([taskFilter, query]);
  if (key !== taskPageKey) {
    taskPage = 0;
    taskPageKey = key;
  }
  const projectNames = new Map(rows("project").map((p) => [p.id, p.title]));
  const list = rows("task")
    .filter((t) => matchesTask(t, projectNames))
    .sort(
      (a, b) =>
        a.priority - b.priority ||
        (a.date || "9999").localeCompare(b.date || "9999"),
    );
  const filters = [
    ["open", "Pendientes"],
    ["today", "Hoy"],
    ["inbox", "Entrada"],
    ["done", "Hechas"],
  ];
  let html =
    planHeader() +
    `<div class="action-header"><h2>Mis tareas <span class="muted">${list.length}</span></h2><div class="row">${iconButton("more", "Opciones de tareas", taskMenu)}${button("+ Nueva", () => editTask(), "primary")}</div></div><div class="toolbar"><input id="task-search" type="search" aria-label="Buscar tareas" placeholder="Buscar una tarea o etiqueta…" value="${esc(query)}">${iconButton(
      "search",
      "Aplicar búsqueda",
      () => {
        query = $("#task-search").value;
        render();
      },
    )}</div><div class="chips">${filters
      .map(([f, label]) =>
        button(
          label,
          () => {
            taskFilter = f;
            render();
          },
          taskFilter === f ? "active" : "",
        ),
      )
      .join(
        "",
      )}${button("Más filtros", taskFilters, filters.some(([f]) => f === taskFilter) ? "" : "active")}</div>`;
  if (!list.length)
    return (
      html +
      empty(
        "Todo en su sitio",
        query
          ? "No hay tareas con esa búsqueda. Prueba otras palabras."
          : "No hay tareas en esta vista. Puedes añadir una cuando quieras.",
        "Nueva tarea",
        () => editTask(),
      )
    );
  const groups = [
    ["Vencidas", (t) => !t.done && t.date && t.date < today()],
    ["Hoy", (t) => !t.done && t.date === today()],
    ["Más adelante", (t) => !t.done && t.date > today()],
    ["Sin fecha", (t) => !t.done && !t.date],
    ["Completadas", (t) => t.done],
  ];
  const grouped = groups.map(([label, predicate]) => [
    label,
    list.filter(predicate),
  ]);
  const ordered = grouped.flatMap(([, items]) => items);
  const pages = Math.ceil(ordered.length / 50);
  taskPage = Math.min(taskPage, Math.max(0, pages - 1));
  const start = taskPage * 50;
  const visibleIds = new Set(ordered.slice(start, start + 50).map((t) => t.id));
  for (const [label, items] of grouped) {
    const visible = items.filter((t) => visibleIds.has(t.id));
    if (visible.length)
      html += `<div class="group-label">${label} · ${items.length}</div><div class="list">${visible.map(taskCard).join("")}</div>`;
  }
  if (pages > 1) {
    const changePage = (delta) => {
      taskPage += delta;
      render();
      $("#app").focus({ preventScroll: true });
      window.scrollTo(0, 0);
    };
    html += `<nav class="list-pagination" aria-label="Páginas de tareas"><p role="status">${start + 1}–${Math.min(start + 50, ordered.length)} de ${ordered.length} tareas · Página ${taskPage + 1} de ${pages}</p><div class="row">${taskPage > 0 ? button("Página anterior", () => changePage(-1), "secondary") : ""}${taskPage + 1 < pages ? button("Página siguiente", () => changePage(1), "secondary") : ""}</div></nav>`;
  }
  return html;
}
function taskFilters() {
  form(
    "Encuentra lo que necesitas",
    select(
      "filter",
      "Vista",
      [
        ["open", "Pendientes"],
        ["all", "Todas"],
        ["today", "Hoy"],
        ["overdue", "Vencidas"],
        ["inbox", "Entrada"],
        ["done", "Completadas"],
        ...projects()
          .filter((x) => x[0])
          .map(([id, n]) => ["project:" + id, n]),
      ],
      taskFilter,
    ) + field("q", "Palabra, etiqueta o prioridad (p1, p2…)", "search", query),
    (d) => {
      query = d.q;
      taskFilter = d.filter;
    },
    "Aplicar filtro",
  );
}
function taskMenu() {
  sheet(
    "Tu organización",
    menuItem(
      "folder",
      "Proyectos y listas",
      "Crea espacios para cada área de tu vida",
      projectManager,
    ) +
      menuItem(
        "search",
        "Guardar esta vista",
        "Vuelve a encontrarla con un toque",
        () =>
          form(
            "Guardar filtro",
            field("title", "Nombre de la vista", "text", "", "required"),
            (d) =>
              save({
                ...fresh("filter"),
                title: d.title,
                query,
                filter: taskFilter,
              }),
          ),
      ) +
      menuItem(
        "chart",
        "Mi progreso",
        "Completadas, pendientes y prioridades",
        taskStats,
      ) +
      (rows("filter").length
        ? `<div class="detail-label">Mis filtros</div>` +
          rows("filter")
            .map((f) =>
              menuItem("plan", f.title, "Abrir vista guardada", () => {
                query = f.query;
                taskFilter = f.filter;
                $("#sheet").close();
                render();
              }),
            )
            .join("") +
          menuItem(
            "trash",
            "Eliminar un filtro",
            "Las tareas se conservan",
            () =>
              form(
                "Eliminar filtro",
                select(
                  "id",
                  "Filtro",
                  rows("filter").map((f) => [f.id, f.title]),
                  "",
                ),
                (d) => {
                  call("delete", { id: d.id });
                  state.items = state.items.filter((x) => x.id !== d.id);
                },
                "Eliminar",
              ),
          )
        : ""),
  );
}
function taskStats() {
  const all = rows("task"),
    done = all.filter((t) => t.done),
    week = add(today(), -6);
  sheet(
    "Lo que ya has avanzado",
    `<div class="stats-strip"><div class="stat"><strong>${done.length}</strong><span class="label">completadas</span></div><div class="stat"><strong>${all.length - done.length}</strong><span class="label">pendientes</span></div><div class="stat"><strong>${done.filter((t) => Engine.date(new Date(t.completed)) >= week).length}</strong><span class="label">últimos 7 días</span></div></div>` +
      barChart(
        Array.from({ length: 7 }, (_, i) => {
          const d = add(today(), i - 6);
          return {
            date: d,
            value: done.filter((t) => Engine.date(new Date(t.completed)) === d)
              .length,
          };
        }),
      ) +
      '<p class="muted">Cada tarea terminada cuenta, también las pequeñas.</p>',
  );
}
function taskDetail(t) {
  const sessions = rows("session").filter((s) => s.taskId === t.id);
  const minutes = sessions.reduce((sum, s) => sum + Number(s.minutes || 0), 0);
  sheet(
    t.title,
    `<div class="row"><span class="tag">${esc(projectName(t.project))}</span><span class="tag">${dateLabel(t.date)} ${esc(t.time || "")}</span><span class="tag">${["", "Alta", "Media", "Baja", "Sin prioridad"][t.priority] || "Media"}</span></div>${t.tags ? `<p class="detail-notes">${esc(t.tags)}</p>` : ""}${t.notes ? `<p class="detail-notes">${esc(t.notes)}</p>` : ""}${
      (t.subtasks || []).length
        ? '<div class="detail-label">Paso a paso</div><div class="list">' +
          t.subtasks
            .map(
              (s, i) =>
                `<div class="item"><button class="check-button" aria-label="${esc("Subtarea " + s.title)}" data-action="${act(
                  () => {
                    t.subtasks[i].done = !s.done;
                    save(t);
                    taskDetail(t);
                  },
                )}"><span class="check-circle ${s.done ? "checked" : ""}">${s.done ? icon("check") : ""}</span></button><span class="item-title ${s.done ? "done" : ""}">${esc(s.title)}</span></div>`,
            )
            .join("") +
          "</div>"
        : ""
    }<div class="card" style="margin-top:18px"><div class="detail-label">Tiempo dedicado</div><strong>${minutes} min</strong><p class="muted">${sessions.length} ${sessions.length === 1 ? "sesión completada" : "sesiones completadas"}. Las pausas y los bloques sin terminar no se suman.</p></div><div class="spacer"></div>${button(
      t.done ? "Reabrir tarea" : "Marcar como hecha",
      () => {
        $("#sheet").close();
        completeTask(t);
        toast(t.done ? "Tarea reabierta" : "Tarea completada.");
      },
      "primary full-width",
    )}<div class="sheet-actions">${button("Enfocarme", () => {
      setPage("pomo");
      timerSetup(t.title, t.project, t.tags, t.id);
    })}${button("Reservar tiempo", () => editEvent(null, { title: t.title, link: "task:" + t.id }))}</div>${menuItem("edit", "Editar tarea", "Fechas, notas, subtareas y repetición", () => editTask(t))}${details(
      "Más opciones",
      menuItem(
        "trash",
        "Eliminar tarea",
        "Revisar antes de eliminar",
        () => removeItem(t),
        "danger",
      ),
    )}`,
  );
}
function editTask(old = null, seed = {}) {
  const t = old || {
    ...fresh("task"),
    project: "",
    priority: 2,
    date: "",
    time: "",
    repeat: "none",
    tags: "",
    notes: "",
    subtasks: [],
    ...seed,
  };
  form(
    old ? "Editar tarea" : "Una idea menos en tu cabeza",
    field(
      "title",
      "¿Qué quieres hacer?",
      "text",
      t.title,
      'required maxlength="180" autofocus',
    ) +
      grid(
        field("date", "Fecha", "date", t.date),
        select(
          "priority",
          "Prioridad",
          [
            [1, "Alta"],
            [2, "Media"],
            [3, "Baja"],
            [4, "Sin prioridad"],
          ],
          t.priority,
        ),
      ) +
      select("project", "Proyecto", projects(), t.project) +
      details(
        "Recordatorio y repetición",
        field("time", "Avisarme a las", "time", t.time) +
          select("repeat", "Repetición", repeats, t.repeat) +
          field(
            "every",
            "O cada N días (0 para usar la opción anterior)",
            "number",
            /^\d+$/.test(t.repeat) ? t.repeat : 0,
            'min="0" max="3650"',
          ),
      ) +
      details(
        "Notas, etiquetas y subtareas",
        area("notes", "Notas", t.notes) +
          field("tags", "Etiquetas, separadas por comas", "text", t.tags) +
          area(
            "subtasks",
            "Una subtarea por línea",
            (t.subtasks || []).map((s) => s.title).join("\n"),
          ),
      ),
    (d) => {
      if (Number(d.every) > 0) d.repeat = String(Number(d.every));
      delete d.every;
      if (d.repeat !== "none" && !d.date)
        throw Error("Añade una fecha para repetir esta tarea.");
      if (d.time && !d.date)
        throw Error("Añade una fecha para el recordatorio.");
      const subtasks = d.subtasks
        .split("\n")
        .map((x) => x.trim())
        .filter(Boolean)
        .map((title) => ({
          title,
          done:
            (t.subtasks || []).find((s) => s.title === title)?.done || false,
        }));
      save({
        ...t,
        ...d,
        title: d.title.trim(),
        priority: Number(d.priority),
        subtasks,
        anchor: Number((d.date || today()).slice(-2)),
        alarm: t.done ? 0 : alarmFor(d.date, d.time),
      });
      toast(old ? "Cambios guardados" : "Tarea guardada. Ya puedes soltarla.");
    },
    old ? "Guardar cambios" : "Crear tarea",
  );
  beginEditorDraft(t, old);
}
function projectManager() {
  sheet(
    "Mis proyectos",
    `<p class="muted">Un espacio para cada parte de tu vida.</p><div class="spacer"></div>${rows(
      "project",
    )
      .map((p) =>
        menuItem(
          p.archived ? "archive" : "folder",
          p.title,
          p.archived ? "Archivado" : "Proyecto activo",
          () => editProject(p),
        ),
      )
      .join(
        "",
      )}${button("+ Crear proyecto", () => editProject(), "primary full-width")}`,
  );
}
function editProject(p = null) {
  form(
    p ? "Editar proyecto" : "Nuevo proyecto",
    field(
      "title",
      "Nombre",
      "text",
      p?.title || "",
      'required maxlength="100"',
    ) + (p ? check("archived", "Archivar este proyecto", p.archived) : ""),
    (d) =>
      save({
        ...(p || fresh("project")),
        title: d.title.trim(),
        archived: d.archived === "on",
      }),
  );
}
function removeItem(t) {
  form(
    "Eliminar " + t.title,
    ["task", "habit", "event"].includes(t.kind)
      ? '<p class="muted">Se moverá a la papelera. Podrás recuperarlo desde Ajustes → Papelera.</p>'
      : '<p class="muted">Esta acción no se puede deshacer.</p>',
    () => {
      call("delete", { id: t.id });
      state.items = state.items.filter((x) => x.id !== t.id);
      toast(
        ["task", "habit", "event"].includes(t.kind)
          ? "Movido a la papelera"
          : "Registro eliminado",
      );
    },
    "Eliminar",
  );
}
function habitSummary(h) {
  let log = rows("log").find((l) => l.habit === h.id && l.date === today()),
    hit = success(h, log);
  return `<div class="item"><span class="item-icon">${icon("habit")}</span><button class="item-main" data-action="${act(() => habitDetail(h))}"><span class="item-title">${esc(h.title)}</span><span class="item-meta">${log ? log.value : 0} / ${h.target} ${esc(h.unit)}${h.negative ? " · reducir" : ""}</span></button><button class="check-button" aria-label="${esc("Registrar " + h.title)}" data-action="${act(() => logHabit(h))}"><span class="check-circle ${hit ? "checked" : ""}">${hit ? icon("check") : ""}</span></button></div>`;
}
function habits() {
  if (habitTab === "charts") return habitAnalytics();
  const all = rows("habit").filter((h) => !!h.archived === habitArchive),
    list =
      habitTab === "today" && !habitArchive
        ? all.filter((h) => scheduled(h, today()))
        : all;
  return (
    head("Tus hábitos", "Registra lo que haces y observa cómo va tu semana.") +
    `<div class="action-header"><h2>${habitArchive ? "Hábitos archivados" : "Mis hábitos"}</h2><div class="row">${iconButton(
      "chart",
      "Gráficas de hábitos",
      () => {
        habitTab = "charts";
        render();
      },
    )}${iconButton(
      "archive",
      habitArchive ? "Ver hábitos activos" : "Ver hábitos archivados",
      () => {
        habitArchive = !habitArchive;
        render();
      },
    )}${button("+ Nuevo", () => editHabit(), "primary")}</div></div>${
      habitArchive
        ? ""
        : `<div class="segments">${button(
            "Hoy",
            () => {
              habitTab = "today";
              render();
            },
            habitTab === "today" ? "active" : "",
          )}${button(
            "Todos",
            () => {
              habitTab = "all";
              render();
            },
            habitTab === "all" ? "active" : "",
          )}</div>`
    }<div class="habit-grid">${list
      .map((h) => {
        let logs = rows("log").filter((l) => l.habit === h.id),
          days = Array.from({ length: 7 }, (_, i) => add(today(), i - 6));
        return `<section class="card habit-card">${habitSummary(h)}<div class="week-dots" aria-label="Últimos siete días">${days
          .map(
            (d) =>
              `<span class="${
                success(
                  h,
                  logs.find((l) => l.date === d),
                )
                  ? "hit"
                  : ""
              }" title="${d}">${new Date(d + "T12:00:00").toLocaleDateString("es", { weekday: "narrow" })}</span>`,
          )
          .join(
            "",
          )}</div><p class="muted" style="margin-top:13px">${streak(h, logs)} días de constancia${h.time ? " · " + h.time : ""}</p></section>`;
      })
      .join(
        "",
      )}</div>${!list.length ? empty(habitArchive ? "Nada archivado" : "Un cambio pequeño empieza aquí", habitTab === "today" && all.length ? "Hoy no tienes hábitos programados. Disfruta del descanso." : "Elige algo fácil de repetir y dale tiempo.", "Crear hábito", () => editHabit(), "habit") : ""}`
  );
}
function habitDetail(h) {
  let logs = rows("log").filter((l) => l.habit === h.id),
    days = Array.from({ length: 28 }, (_, i) => add(today(), i - 27)),
    planned = days.filter((d) => scheduled(h, d)),
    hits = planned.filter((d) =>
      success(
        h,
        logs.find((l) => l.date === d),
      ),
    ).length;
  sheet(
    h.title,
    `<p class="muted">${h.negative ? "No superar" : "Alcanzar"} ${h.target} ${esc(h.unit)} en cada día programado.</p><div class="stats-strip"><div class="stat"><strong>${streak(h, logs)}</strong><span class="label">días de racha</span></div><div class="stat"><strong>${planned.length ? Math.round((hits / planned.length) * 100) : 0}%</strong><span class="label">últimas 4 semanas</span></div><div class="stat"><strong>${logs.length}</strong><span class="label">registros</span></div></div><div class="detail-label">Tu constancia, día a día</div><div class="heatmap">${days
      .map(
        (d) =>
          `<button class="${
            success(
              h,
              logs.find((l) => l.date === d),
            )
              ? "hit"
              : ""
          } ${scheduled(h, d) ? "" : "unscheduled"}" aria-label="${esc("Registro del " + dateLabel(d))}" ${scheduled(h, d) ? `data-action="${act(() => logHabit(h, d))}"` : "disabled"}>${Number(d.slice(-2))}</button>`,
      )
      .join(
        "",
      )}</div><p class="muted" style="margin-top:9px">Toca un día para ver o editar su registro.</p>${h.notes ? `<p class="detail-notes">${esc(h.notes)}</p>` : ""}<div class="sheet-actions">${button("Registrar hoy", () => logHabit(h))}${button("Planificar", () => editEvent(null, { title: h.title, link: "habit:" + h.id }))}</div>${menuItem("edit", "Editar hábito", "Meta, días y recordatorio", () => editHabit(h))}${details(
      "Ver mi diario",
      logs
        .slice()
        .sort((a, b) => b.date.localeCompare(a.date))
        .map(
          (l) =>
            `<div class="item"><div><h3>${dateLabel(l.date)} · ${l.value} ${esc(Engine.habitRule(h, l.date).unit)}</h3><p class="detail-notes">${esc(l.notes || "Sin nota")}</p></div></div>`,
        )
        .join("") || '<p class="muted">Todavía no hay registros.</p>',
    )}${details(
      "Más opciones",
      menuItem(
        "archive",
        h.archived ? "Reactivar hábito" : "Archivar hábito",
        "El historial se conserva",
        () => {
          save({ ...h, archived: !h.archived, alarm: 0 });
          $("#sheet").close();
          render();
        },
      ),
    )}`,
  );
}
function editHabit(old = null, seed = {}) {
  let h = old || {
    ...fresh("habit"),
    start: today(),
    target: 1,
    unit: "veces",
    days: "1,2,3,4,5,6,0",
    negative: false,
    time: "",
    notes: "",
    ...seed,
  };
  form(
    old ? "Editar hábito" : "Empieza con algo pequeño",
    (old
      ? '<p class="muted">Los cambios de meta, unidad, tipo y días se aplican desde hoy. Los días anteriores conservan sus reglas.</p>'
      : "") +
      field(
        "title",
        "¿Qué hábito quieres cuidar?",
        "text",
        h.title,
        'required maxlength="180"',
      ) +
      select(
        "negative",
        "Quiero…",
        [
          [false, "Construir un hábito"],
          [true, "Reducir un hábito"],
        ],
        h.negative,
      ) +
      grid(
        field(
          "target",
          "Meta o límite diario",
          "number",
          h.target,
          'min="0" step="0.1" required',
        ),
        field("unit", "Unidad", "text", h.unit, "required"),
      ) +
      `<label>Días de la semana</label><div class="row">${[
        ["1", "L"],
        ["2", "M"],
        ["3", "X"],
        ["4", "J"],
        ["5", "V"],
        ["6", "S"],
        ["0", "D"],
      ]
        .map(
          ([v, n]) =>
            `<label style="margin:4px"><input type="checkbox" name="day${v}" ${h.days.split(",").includes(v) ? "checked" : ""}>${n}</label>`,
        )
        .join("")}</div>` +
      details(
        "Recordatorio y fecha de inicio",
        field("time", "Avisarme a las", "time", h.time) +
          field("start", "Comenzar el", "date", h.start, "required"),
      ) +
      details(
        "Mi motivación",
        area("notes", "¿Por qué es importante para ti?", h.notes),
      ),
    (d) => {
      const days = Object.keys(d)
        .filter((k) => k.startsWith("day"))
        .map((k) => k.slice(3))
        .join(",");
      if (!days) throw Error("Elige al menos un día.");
      save({
        ...h,
        title: d.title.trim(),
        target: Number(d.target),
        unit: d.unit,
        start: d.start,
        negative: d.negative === "true",
        days,
        time: d.time,
        notes: d.notes,
        alarm: 0,
      });
      toast("Hábito guardado. Un paso cada día.");
    },
  );
  beginEditorDraft(h, old);
}
function agenda() {
  let html =
    planHeader() +
    `<div class="action-header"><h2>Mi agenda</h2>${button("+ Bloque", () => editEvent(), "primary")}</div><div class="chips">${[
      "day",
      "week",
      "month",
    ]
      .map((v, i) =>
        button(
          ["Día", "Semana", "Mes"][i],
          () => {
            agendaView = v;
            render();
          },
          agendaView === v ? "active" : "",
        ),
      )
      .join("")}${button("Hoy", () => {
      agendaDate = today();
      render();
    })}</div><div class="calendar-header">${iconButton("back", "Periodo anterior", () => shiftAgenda(-1))}<button aria-label="Elegir fecha" data-action="${act(() => form("Ir a una fecha", field("date", "Fecha", "date", agendaDate, "required"), (d) => (agendaDate = d.date), "Ver día"))}"><h3>${esc(new Date(agendaDate + "T12:00:00").toLocaleDateString("es", { month: "long", year: "numeric" }))}</h3></button>${iconButton("chevron", "Periodo siguiente", () => shiftAgenda(1))}</div>`;
  if (agendaView === "month") {
    let first = agendaDate.slice(0, 8) + "01",
      start = add(first, -((new Date(first + "T12:00:00").getDay() + 6) % 7));
    html +=
      '<div class="calendar">' +
      ["L", "M", "X", "J", "V", "S", "D"]
        .map((d) => `<span class="dow">${d}</span>`)
        .join("") +
      Array.from({ length: 42 }, (_, i) => {
        let d = add(start, i),
          count = entriesFor(d).length;
        return `<button class="${d === agendaDate ? "selected" : ""} ${d === today() ? "today" : ""} ${d.slice(0, 7) !== first.slice(0, 7) ? "other-month" : ""}" aria-label="${esc(dateLabel(d) + ", " + count + " actividades")}" data-action="${act(
          () => {
            agendaDate = d;
            render();
          },
        )}">${Number(d.slice(-2))}<span class="date-dots">${Array.from({ length: Math.min(count, 3) }, () => "<i></i>").join("")}</span></button>`;
      }).join("") +
      "</div>";
  } else {
    let start = add(
      agendaDate,
      -((new Date(agendaDate + "T12:00:00").getDay() + 6) % 7),
    );
    html +=
      '<div class="weekly-grid">' +
      Array.from({ length: 7 }, (_, i) => {
        let d = add(start, i);
        return `<button class="${d === agendaDate ? "active" : ""}" aria-label="${esc(dateLabel(d))}" data-action="${act(
          () => {
            agendaDate = d;
            render();
          },
        )}"><small>${new Date(d + "T12:00:00").toLocaleDateString("es", { weekday: "short" }).replace(".", "")}</small>${Number(d.slice(-2))}</button>`;
      }).join("") +
      "</div>";
  }
  if (agendaView === "week") {
    let start = add(
      agendaDate,
      -((new Date(agendaDate + "T12:00:00").getDay() + 6) % 7),
    );
    for (let i = 0; i < 7; i++) {
      let d = add(start, i);
      html +=
        section(
          new Date(d + "T12:00:00").toLocaleDateString("es", {
            weekday: "long",
            day: "numeric",
          }),
        ) + dayEntries(d);
    }
  } else
    html +=
      section(`${dateLabel(agendaDate)} · tu día`) + dayEntries(agendaDate);
  return html;
}
function entriesFor(d) {
  const entries = [];
  rows("event")
    .filter((e) => occurs(e, d))
    .forEach((e) =>
      entries.push({
        time: e.start,
        title: e.title,
        subtitle: `${e.start} — ${e.end} · ${e.category || "Evento"}`,
        color: e.color,
        fn: () => eventDetail(e),
      }),
    );
  rows("task")
    .filter((t) => !t.done && t.date === d)
    .forEach((t) =>
      entries.push({
        time: t.time || "",
        title: t.title,
        subtitle: "Tarea · " + projectName(t.project),
        fn: () => taskDetail(t),
      }),
    );
  rows("habit")
    .filter((h) => !h.archived && scheduled(h, d))
    .forEach((h) =>
      entries.push({
        time: h.time || "",
        title: h.title,
        subtitle: "Hábito · " + h.target + " " + h.unit,
        fn: () => habitDetail(h),
      }),
    );
  state.topics
    .filter((t) => t.active && t.nextDue === d)
    .forEach((t) =>
      entries.push({
        time: "",
        title: t.title,
        subtitle: "Repaso · " + (t.category || "Aprendizaje"),
        fn: () => topicDetail(t),
      }),
    );
  return entries.sort((a, b) => (a.time || "99").localeCompare(b.time || "99"));
}
function dayEntries(d) {
  const items = entriesFor(d);
  if (!items.length)
    return `<div class="empty"><p>Sin actividades programadas. Un poco de espacio también viene bien.</p>${button("Reservar un bloque", () => editEvent(null, { date: d }), "text-button")}</div>`;
  return items
    .map(
      (e) =>
        `<div class="timeline-row"><span class="timeline-time">${esc(e.time || "Sin hora")}</span><button class="timeline-block" ${/^#[a-f\d]{6}$/i.test(e.color) ? `style="border-left-color:${e.color}"` : ""} data-action="${act(e.fn)}"><span class="item-title">${esc(e.title)}</span><span class="item-meta">${esc(e.subtitle)}</span></button></div>`,
    )
    .join("");
}
function eventDetail(e) {
  sheet(
    e.title,
    `<div class="row"><span class="tag">${dateLabel(e.date)}</span><span class="tag">${esc(e.start)} — ${esc(e.end)}</span><span class="tag">${esc(e.category || "Personal")}</span></div>${e.repeat && e.repeat !== "none" ? '<p class="muted" style="margin-top:14px">Este bloque forma parte de una serie recurrente.</p>' : ""}${e.notes ? `<p class="detail-notes">${esc(e.notes)}</p>` : ""}<div class="spacer"></div>${e.link ? menuItem("arrow", "Abrir elemento vinculado", "Tarea, hábito o repaso", () => openLink(e.link)) : ""}${menuItem("edit", "Editar bloque", "Los cambios afectan a toda la serie", () => editEvent(e))}${details(
      "Más opciones",
      menuItem(
        "trash",
        "Eliminar bloque o serie",
        "Revisar antes de eliminar",
        () => removeItem(e),
        "danger",
      ),
    )}`,
  );
}
function editEvent(old = null, seed = {}) {
  let e = old || {
    ...fresh("event"),
    date: agendaDate,
    start: "09:00",
    end: "10:00",
    repeat: "none",
    until: "",
    category: "Personal",
    color: "#a34830",
    link: "",
    notes: "",
    reminder: 10,
    ...seed,
  };
  form(
    old ? "Editar bloque" : "Hazle sitio en tu día",
    field(
      "title",
      "¿Para qué quieres reservar tiempo?",
      "text",
      e.title,
      'required maxlength="180"',
    ) +
      field("date", "Fecha", "date", e.date, "required") +
      grid(
        field("start", "Desde", "time", e.start, "required"),
        field("end", "Hasta", "time", e.end, "required"),
      ) +
      select(
        "reminder",
        "Recordatorio",
        [
          [0, "Al comenzar"],
          [5, "5 minutos antes"],
          [10, "10 minutos antes"],
          [30, "30 minutos antes"],
          [60, "1 hora antes"],
          [-1, "Sin aviso"],
        ],
        e.reminder,
      ) +
      details(
        "Repetir este bloque",
        select("repeat", "Repetición", repeats, e.repeat) +
          field(
            "every",
            "O cada N días (0 para usar la opción anterior)",
            "number",
            /^\d+$/.test(e.repeat) ? e.repeat : 0,
            'min="0" max="3650"',
          ) +
          field("until", "Hasta el día (opcional)", "date", e.until),
      ) +
      details(
        "Organizar, enlazar y añadir notas",
        grid(
          field("category", "Categoría", "text", e.category),
          field("color", "Color", "color", e.color),
        ) +
          select("link", "Vincular con", linkOptions(), e.link) +
          area("notes", "Notas", e.notes),
      ),
    (d) => {
      if (Number(d.every) > 0) d.repeat = String(Number(d.every));
      delete d.every;
      if (d.end <= d.start)
        throw Error("El final debe ser posterior al inicio.");
      if (d.until && d.until < d.date)
        throw Error("La fecha final no puede ser anterior al inicio.");
      let reminder = Number(d.reminder);
      save({
        ...e,
        ...d,
        title: d.title.trim(),
        reminder,
        alarm: reminder < 0 ? 0 : alarmFor(d.date, d.start) - reminder * 60000,
      });
      toast("Tiempo reservado.");
    },
  );
  beginEditorDraft(e, old);
}
function openLink(link) {
  let [kind, id] = link.split(":");
  $("#sheet").close();
  if (kind === "topic") {
    let t = state.topics.find((t) => String(t.id) === id);
    if (t) topicDetail(t);
    else toast("El repaso vinculado ya no existe.");
    return;
  }
  let o = state.items.find((x) => x.id === id);
  if (!o) {
    toast("El elemento vinculado ya no existe.");
    return;
  }
  if (kind === "habit") habitDetail(o);
  else taskDetail(o);
}
function reviewStats() {
  let history = state.history || [];
  sheet(
    "Tu aprendizaje",
    `<div class="stats-strip"><div class="stat"><strong>${history.length}</strong><span class="label">repasos realizados</span></div><div class="stat"><strong>${state.topics.filter((t) => t.active).length}</strong><span class="label">temas activos</span></div><div class="stat"><strong>${state.topics.filter((t) => !t.active).length}</strong><span class="label">planes completados</span></div></div>` +
      barChart(
        Array.from({ length: 7 }, (_, i) => {
          let d = add(today(), i - 6);
          return {
            date: d,
            value: history.filter(
              (h) => Engine.date(new Date(h.completedAt)) === d,
            ).length,
          };
        }),
      ) +
      (lastStudyReceipt && history.length ? menuItem(
        "reset",
        "Deshacer el último repaso",
        "Restaura su fecha y progreso anteriores",
        () => form("¿Deshacer el último repaso?",
          '<p>Se quitará del historial y se recuperará su fecha anterior.</p>',
          () => {
            const result = call("undoReview", lastStudyReceipt);
            lastStudyReceipt = null;
            state = call("load");
            toast(result.reminderWarning || "Último repaso deshecho.");
          }, "Deshacer"),
      ) : ""),
  );
}
function topicDetail(t) {
  sheet(
    t.title,
    `<div class="row"><span class="tag">${esc(t.category || "Sin categoría")}</span><span class="tag">${dateLabel(t.nextDue)}</span><span class="tag">${t.completedCount} repasos</span></div>${t.notes ? `<p class="detail-notes">${esc(t.notes)}</p>` : ""}<div class="spacer"></div>${button(t.active ? "Repasar este tema" : "Practicar sin reactivar", () => startStudy([t], false, !t.active), "primary full-width")}<div class="sheet-actions">${button("Editar tema", () => editTopic(t))}${button("Reservar tiempo", () => editEvent(null, { title: "Repasar: " + t.title, link: "topic:" + t.id }))}</div>${details("Plan de aprendizaje", `<p class="muted">Intervalos en días: ${esc(t.intervals)}. Próximo repaso: ${esc(t.nextDue)}.</p>`)}${details(
      "Más opciones",
      menuItem(
        "trash",
        "Eliminar tema",
        "Se conservará su historial en la papelera",
        () =>
          form(
            "Eliminar este tema",
            '<p class="muted">El tema y sus repasos se moverán a la papelera. Podrás recuperarlos desde Ajustes.</p>',
            () => {
              call("deleteTopic", { id: t.id });
              state = call("load");
            },
            "Eliminar",
          ),
        "danger",
      ),
    )}`,
  );
}
function editTopic(old = null, seed = {}) {
  let t = old || {
    id: 0,
    title: "",
    category: "",
    notes: "",
    intervals: "1,3,7,14,30,60,90,180",
    nextDue: today(),
    reminderHour: 18,
    reminderMinute: 0,
    color: "#a34830",
    active: true,
    ...seed,
    id: 0,
  };
  form(
    old ? "Editar tema" : "Algo que merece quedarse",
    field(
      "title",
      "¿Qué estás aprendiendo?",
      "text",
      t.title,
      'required maxlength="180"',
    ) +
      field("category", "Categoría", "text", t.category) +
      area("notes", "Tus notas o respuesta", t.notes) +
      details(
        "Plan de repaso y recordatorio",
        field(
          "nextDue",
          "Primer / próximo repaso",
          "date",
          t.nextDue,
          "required",
        ) +
          field(
            "intervals",
            "Intervalos en días, separados por comas",
            "text",
            t.intervals,
            "required",
          ) +
          field(
            "time",
            "Hora del recordatorio",
            "time",
            String(t.reminderHour).padStart(2, "0") +
              ":" +
              String(t.reminderMinute).padStart(2, "0"),
            "required",
          ) +
          field("color", "Color", "color", t.color) +
          check("active", "Tema activo", t.active),
      ),
    (d) => {
      let intervals = d.intervals.split(",").map((v) => Number(v.trim()));
      if (
        !intervals.length ||
        intervals.some((n) => !Number.isInteger(n) || n < 1 || n > 36500)
      )
        throw Error(
          "Usa intervalos enteros de 1 a 36500 días, separados por comas.",
        );
      const saved = call("saveTopicEditor", {
        draftId: activeEditorDraft.seed.id,
        expected: activeEditorDraft.base,
        item: {
          ...t,
          ...d,
          title: d.title.trim(),
          active: d.active === "on",
          intervals: intervals.join(","),
        },
      });
      activeEditorDraft.base = saved;
      activeEditorDraft.seed.topicId = saved.id;
      t = saved;
      state = call("load");
      toast("Tema guardado.");
    },
  );
  beginEditorDraft(
    {
      ...t,
      id: seed.draftId || (old ? "topic:" + old.id : "topic-new:" + uid()),
      kind: "topic",
      topicId: old?.id || 0,
    },
    old,
  );
}
function pomo() {
  if (pomoTab === "progress") return focusProgress();
  let t = timer(),
    daily = rows("session")
      .filter((s) => s.date === today())
      .reduce((n, s) => n + s.minutes, 0);
  return `<div class="focus-hide">${head("Tiempo de enfoque", "Elige qué vas a hacer y cuánto tiempo quieres dedicarle.")}<div class="segments">${button(
    "Mi sesión",
    () => {
      pomoTab = "timer";
      render();
    },
    "active",
  )}${button("Mi progreso", () => {
    pomoTab = "progress";
    render();
  })}</div></div><section class="focus-panel"><button class="focus-intention focus-hide" data-action="${act(() => timerSetup())}">${icon("edit")} ${esc(t.title || "¿En qué te quieres enfocar?")}</button><div class="clock-ring"><svg class="clock-svg" viewBox="0 0 270 270" aria-hidden="true"><circle class="clock-track" cx="135" cy="135" r="124"/><circle id="clock-progress" class="clock-progress" cx="135" cy="135" r="124"/></svg><span class="timer-phase">${t.phase === "work" ? "Tiempo de enfoque" : "Tu descanso"}</span><div class="timer" id="timer-label" role="timer" aria-label="Tiempo restante">25:00</div><span class="timer-cycle">Sesión ${t.phase === "work" ? (t.count % config.cycles) + 1 : ((Math.max(1, t.count) - 1) % config.cycles) + 1} de ${config.cycles}</span></div><div class="timer-controls">${iconButton("reset", "Reiniciar sesión", () => confirmTimerReset())}${button(t.running ? "Pausar" : "Comenzar", startPause, "primary")}${iconButton(
    "expand",
    focus ? "Salir de focus" : "Modo focus",
    () => {
      focus = !focus;
      call("focus", { on: focus });
      render();
    },
  )}</div>${
    focus
      ? button(
          "Salir de focus",
          () => {
            focus = false;
            call("focus", { on: false });
            render();
          },
          "text-button",
        )
      : ""
  }<div class="focus-hide"><div class="preset-list">${[
    [15, 3, 10, "Suave"],
    [25, 5, 15, "Clásico"],
    [50, 10, 30, "Profundo"],
  ]
    .map(
      ([w, b, l, label]) =>
        `<button class="${config.work === w ? "selected" : ""}" data-action="${act(() => preset(w, b, l))}"><strong>${w} <span style="font-size:10px">min</span></strong><small>${label}</small></button>`,
    )
    .join(
      "",
    )}</div>${button("Personalizar mi ritmo", timerOptions, "text-button")}<div class="card" style="text-align:left;margin-top:22px"><div class="row between"><span class="muted">Tu objetivo de hoy</span><span class="muted">${daily} / ${config.daily} min</span></div>${progress(daily, config.daily)}<p class="muted" style="font-size:11px;margin-top:10px">${daily >= config.daily ? "Objetivo alcanzado. También es buen momento para descansar." : "Un bloque a la vez. Cada minuto suma."}</p></div></div></section>`;
}
function confirmTimerReset() {
  const reset = () => {
    call("timerCommand", { command: "reset" });
    state = call("load");
  };
  const t = timer();
  if (t.running || t.remaining < t.duration * 60000)
    form(
      "¿Empezamos de nuevo?",
      '<p class="muted">Se reiniciará esta fase. Las sesiones incompletas no se añaden al historial.</p>',
      reset,
      "Reiniciar",
    );
  else {
    reset();
    render();
  }
}
function timerSetup(title = "", project = "", tags = "", taskId = null) {
  let t = timer();
  if (t.running) {
    toast("Pausa la sesión antes de cambiar su intención.");
    return;
  }
  form(
    "Dale una intención",
    select(
      "taskId",
      "Tarea vinculada",
      [
        ["", "Enfoque libre"],
        ...rows("task")
          .filter((x) => !x.done || x.id === (taskId ?? t.taskId))
          .map((x) => [x.id, x.title]),
      ],
      taskId ?? t.taskId ?? "",
    ) +
      field(
        "title",
        "Me voy a centrar en…",
        "text",
        title || t.title,
        'required maxlength="180"',
      ) +
      field(
        "minutes",
        "Duración en minutos",
        "number",
        t.duration,
        'required min="1" max="240"',
      ) +
      details(
        "Proyecto y etiquetas",
        select("project", "Proyecto", projects(), project || t.project) +
          field("tags", "Etiquetas", "text", tags || t.tags),
      ),
    (d) => {
      meta("timer", {
        ...t,
        title: d.title,
        taskId: d.taskId,
        project: d.project,
        tags: d.tags,
        duration: Number(d.minutes),
        remaining: Number(d.minutes) * 60000,
        phase: "work",
        running: false,
      });
    },
  );
}
function timerOptions() {
  form(
    "Encuentra tu ritmo",
    grid(
      field(
        "work",
        "Enfoque (min)",
        "number",
        config.work,
        'min="1" max="240" required',
      ),
      field(
        "shortBreak",
        "Descanso corto",
        "number",
        config.shortBreak,
        'min="1" max="120" required',
      ),
    ) +
      grid(
        field(
          "longBreak",
          "Descanso largo",
          "number",
          config.longBreak,
          'min="1" max="240" required',
        ),
        field(
          "cycles",
          "Sesiones por ciclo",
          "number",
          config.cycles,
          'min="1" max="12" required',
        ),
      ) +
      details(
        "Mis objetivos",
        grid(
          field(
            "daily",
            "Minutos al día",
            "number",
            config.daily,
            'min="1" required',
          ),
          field(
            "weekly",
            "Minutos a la semana",
            "number",
            config.weekly,
            'min="1" required',
          ),
        ),
      ) +
      details(
        "Sonido y automatización",
        check(
          "auto",
          "Comenzar la siguiente fase automáticamente",
          config.auto,
        ) +
          check("sound", "Sonido al terminar", config.sound) +
          check("vibration", "Vibración al terminar", config.vibration),
      ),
    (d) => {
      for (let k of [
        "work",
        "shortBreak",
        "longBreak",
        "cycles",
        "daily",
        "weekly",
      ])
        config[k] = Number(d[k]);
      for (let k of ["auto", "sound", "vibration"]) config[k] = d[k] === "on";
      meta("settings", config);
      let t = timer();
      if (!t.running && t.remaining === t.duration * 60000)
        meta("timer", {
          ...t,
          duration: config.work,
          remaining: config.work * 60000,
          phase: "work",
        });
      toast("Tu ritmo está guardado.");
    },
  );
}
function tickLabel() {
  let el = $("#timer-label");
  if (!el) return;
  let t = timer(),
    ms = t.running ? Math.max(0, t.end - Date.now()) : t.remaining,
    sec = Math.ceil(ms / 1000);
  el.textContent =
    String(Math.floor(sec / 60)).padStart(2, "0") +
    ":" +
    String(sec % 60).padStart(2, "0");
  let ring = $("#clock-progress");
  if (ring)
    ring.style.strokeDashoffset = String(
      779 * (1 - Math.max(0, Math.min(1, ms / (t.duration * 60000)))),
    );
}
function barChart(data) {
  const max = Math.max(1, ...data.map((d) => d.value));
  return `<div class="chart" role="img" aria-label="${esc(data.map((d) => dateLabel(d.date) + ": " + d.value).join(", "))}">${data.map((d) => `<div class="chart-column"><b>${d.value || ""}</b><i style="height:${Math.max(3, (d.value / max) * 78)}px"></i><small>${new Date(d.date + "T12:00:00").toLocaleDateString("es", { weekday: "narrow" })}</small></div>`).join("")}</div>`;
}
function focusProgress() {
  let sessions = rows("session"),
    start = add(today(), -((new Date().getDay() + 6) % 7)),
    weekly = sessions
      .filter((s) => s.date >= start && s.date <= today())
      .reduce((n, s) => n + s.minutes, 0);
  return (
    head("Tu progreso", "Sesiones, tiempo de enfoque y objetivos.") +
    `<div class="segments">${button("Mi sesión", () => {
      pomoTab = "timer";
      render();
    })}${button(
      "Mi progreso",
      () => {
        pomoTab = "progress";
        render();
      },
      "active",
    )}</div><section class="card"><div class="eyebrow">ESTA SEMANA</div><div class="large-number" style="margin-top:10px">${weekly} <span class="muted">minutos</span></div>${barChart(
      Array.from({ length: 7 }, (_, i) => {
        let d = add(today(), i - 6);
        return {
          date: d,
          value: sessions
            .filter((s) => s.date === d)
            .reduce((n, s) => n + s.minutes, 0),
        };
      }),
    )}<p class="muted">Últimos 7 días · Objetivo semanal: ${config.weekly} min</p>${progress(weekly, config.weekly)}</section>${section("Por proyecto")}<div class="list">${
      [
        ["", "Sin proyecto"],
        ...rows("project").map((p) => [
          p.id,
          p.title + (p.archived ? " · archivado" : ""),
        ]),
      ]
        .map(([id, name]) => {
          const n = sessions
            .filter((s) => s.project === id)
            .reduce((n, s) => n + s.minutes, 0);
          return n
            ? `<div class="item"><span class="item-icon">${icon("folder")}</span><span class="item-title" style="flex:1">${esc(name)}</span><span class="muted">${n} min</span></div>`
            : "";
        })
        .join("") ||
      '<div class="item muted">Aquí aparecerá tu primera sesión.</div>'
    }</div>${section("Mis sesiones")}<div class="list">${
      sessions
        .slice()
        .sort((a, b) => b.ended - a.ended)
        .map(
          (s) =>
            `<div class="item"><span class="item-icon">${icon("timer")}</span><div style="flex:1;min-width:0"><span class="item-title">${esc(s.title || "Enfoque")}</span><span class="item-meta">${dateLabel(s.date)} · ${esc(projectName(s.project))}${s.tags ? " · " + esc(s.tags) : ""}</span></div><span class="pill">${s.minutes} min</span></div>`,
        )
        .join("") ||
      '<div class="item muted">Tu primera sesión te espera.</div>'
    }</div>`
  );
}
function settings() {
  return (
    head("Ajustes", "Apariencia, avisos y copias de seguridad.") +
    menuItem(
      "chart",
      "Productempo Plus",
      "Planificador, plantillas e informes",
      plusHome,
    ) +
    section("Mi experiencia") +
    `<div class="list">${menuItem(
      "moon",
      "Apariencia",
      config.theme === "dark" ? "Tema oscuro" : "Tema claro",
      () => {
        config.theme = config.theme === "dark" ? "light" : "dark";
        meta("settings", config);
        applyTheme();
        render();
      },
    )}${menuItem("cloud", "Tus dispositivos", "Sincronización con Google Drive · Plus", () => call("driveOpen"))}${menuItem("shield", "Proteger mi enfoque", "Elegir apps y webs para mis sesiones", () => call("focusShield"))}${menuItem("timer", "Mi ritmo de enfoque", "Sesiones, descansos, objetivos y sonidos", timerOptions)}${menuItem("bell", "Recordatorios", "Notificaciones y avisos puntuales", () => sheet("Que no se te pase", `<p class="muted">Permite las notificaciones para recibir tus recordatorios. Android puede retrasar los avisos para ahorrar batería.</p><div class="spacer"></div>${menuItem("bell", "Permitir notificaciones", "Abre los ajustes de Android", () => call("notifications"))}${menuItem("clock", "Permitir alarmas precisas", "Para avisos más puntuales", () => call("exact"))}`))}</div>` +
    section("Mis datos") +
    `<div class="list">${menuItem("trash", "Papelera", "Recupera tareas, hábitos, eventos y temas", trashSheet)}${menuItem("download", "Guardar una copia", "Datos y ajustes en JSON sin cifrar", () => call("export"))}${menuItem("archive", "Restaurar una copia", "Reemplaza datos y vacía la papelera", () => call("import"))}${menuItem("reset", "Recuperar estado anterior", "Antes de la última restauración", () => call("recover"))}</div>` +
    section("Sobre tu espacio") +
    `<div class="list">${menuItem("shield", "Privacidad", "Datos, copias y permisos", () => sheet("Tus datos se quedan contigo", '<p class="detail-notes">Esta app guarda tus temas, tareas, hábitos, sesiones y agenda en tu dispositivo. Las respuestas que escribes al repasar se borran al valorar el tema o salir del repaso. Las compras Plus se gestionan a través de Google Play. No añadimos anuncios ni rastreadores publicitarios.</p><p class="detail-notes">Tú eliges dónde exportar una copia. La papelera, los borradores y las reglas de protección quedan fuera de la copia general. Puedes guardar las reglas por separado. Los archivos exportados no están cifrados. Si autorizas la sincronización con Google Drive, los datos sincronizados saldrán del teléfono. Android puede incluir los datos en su copia de seguridad del sistema según la configuración de tu teléfono.</p>'))}${menuItem("book", "Cómo moverte por la app", "Guía de las cinco secciones", helpSheet)}</div><p class="muted center" style="margin-top:30px;font-size:11px">Productempo · 5.34.0<br>Tu día, a tu ritmo.</p>`
  );
}
function helpSheet() {
  sheet(
    "Cinco espacios, una rutina",
    menuItem("home", "Hoy", "Un resumen breve y tu siguiente paso", () =>
      setPage("home"),
    ) +
      menuItem("calendar", "Plan", "Tus tareas y el tiempo para hacerlas", () =>
        setPage("tasks"),
      ) +
      menuItem("timer", "Enfoque", "Una sesión, sin distracciones", () =>
        setPage("pomo"),
      ) +
      menuItem("habit", "Hábitos", "Pequeñas acciones que se repiten", () =>
        setPage("habits"),
      ) +
      menuItem("book", "Aprender", "Tus temas y repasos, uno a uno", () =>
        setPage("reviews"),
      ),
  );
}
document.addEventListener("keydown", (e) => {
  if (e.key === "Enter" && e.target.id === "task-search") {
    query = e.target.value;
    render();
  }
});
refresh();

function reviewMenu() {
  sheet(
    "Mi biblioteca",
    menuItem("search", "Buscar un tema", "Por título, notas o categoría", searchTopics) +
      menuItem("folder", "Categorías", "Organiza tus temas", topicCategories) +
      menuItem("book", "Probar con 3 ejemplos", "Sin cambiar tus repasos", () =>
        startStudy(studyExamples, true)) +
      menuItem(
        "chart",
        "Mi progreso",
        "Repasos y planes completados",
        reviewStats,
      ),
  );
}
function topicCategories() {
  sheet(
    "Mis categorías",
    (state.categories || [])
      .map((c) =>
        menuItem("folder", c, "Cambiar nombre o eliminar categoría", () =>
          form(
            "Editar categoría",
            field("name", "Nombre", "text", c, "required") +
              check(
                "remove",
                "Eliminar solo la categoría (conservar temas)",
                false,
              ),
            (d) => {
              call(d.remove === "on" ? "deleteCategory" : "renameCategory", {
                oldName: c,
                name: d.name.trim(),
              });
              state = call("load");
            },
          ),
        ),
      )
      .join("") +
      button(
        "+ Crear categoría",
        () =>
          form(
            "Nueva categoría",
            field("name", "Nombre", "text", "", "required"),
            (d) => {
              call("addCategory", { name: d.name.trim() });
              state = call("load");
            },
          ),
        "primary full-width",
      ),
  );
}
