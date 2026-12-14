"use strict";
let activeQuickDraft = null;
let formBaseline = "",
  discardContinuation = null,
  workspaceQuery = "";
function formFingerprint() {
  return JSON.stringify([...new FormData($("#form"))]);
}
function formHasChanges() {
  return !!formBaseline && formFingerprint() !== formBaseline;
}
function requestFormClose(after = () => {}) {
  if (!formHasChanges()) {
    $("#dialog").close();
    after();
    return;
  }
  discardContinuation = after;
  $("#discard-dialog").showModal();
}
$("#cancel").onclick = () => requestFormClose();
$("#dialog").addEventListener("cancel", (e) => {
  e.preventDefault();
  requestFormClose();
});
$("#keep-editing").onclick = () => {
  $("#discard-dialog").close();
  discardContinuation = null;
};
$("#discard-editing").onclick = () => {
  try {
    finishEditorDraft();
  } catch (err) {
    toast(err.message);
    return;
  }
  if (activeQuickDraft) {
    try {
      call("quickDraft", { operation: "clear" });
      activeQuickDraft = null;
    } catch (err) {
      toast(err.message);
      return;
    }
  }
  const after = discardContinuation;
  discardContinuation = null;
  formBaseline = "";
  $("#discard-dialog").close();
  $("#dialog").close();
  after?.();
};
$("#quick-button").onclick = () => quickActions();
function quickActions() {
  const draft = call("quickDraft");
  sheet(
    "A mano",
    menuItem(
      "plus",
      draft.id ? "Continuar mi borrador" : "Anotar una tarea",
      draft.id
        ? draft.title || "Tarea sin terminar"
        : "Guárdala ahora; organízala después",
      quickCapture,
    ) +
      editorDraftMenu() +
      menuItem(
        "search",
        "Buscar en Productempo",
        "Tareas, hábitos, agenda, temas y proyectos",
        () => setPage("search"),
      ) +
      menuItem(
        "calendar",
        "Añadir un bloque",
        "Reserva tiempo en tu agenda",
        () => editEvent(),
      ) +
      menuItem("book", "Añadir un tema", "Guárdalo para repasar", () =>
        editTopic(),
      ),
  );
}
function quickCapture() {
  const draft = call("quickDraft");
  form(
    "Anotar una tarea",
    field(
      "title",
      "¿Qué no quieres olvidar?",
      "text",
      draft.title || "",
      'required maxlength="180" autofocus',
    ) +
      select(
        "when",
        "Cuándo",
        [
          ["", "Sin fecha"],
          [today(), "Hoy"],
          [add(today(), 1), "Mañana"],
          ...(draft.when && ![today(), add(today(), 1)].includes(draft.when)
            ? [[draft.when, dateLabel(draft.when)]]
            : []),
        ],
        draft.when || "",
      ) +
      `<p id="draft-status" class="muted" role="status">${draft.id ? "Borrador recuperado en este dispositivo." : "Tu borrador se conservará en este dispositivo."}</p><p class="muted">Se guardará en Entrada. Podrás añadir detalles cuando lo necesites.</p>`,
    (d) => {
      if (!d.title.trim()) throw Error("Escribe una tarea.");
      save({
        ...fresh("task"),
        id: activeQuickDraft,
        title: d.title.trim(),
        date: d.when,
        priority: 2,
        project: "",
        subtasks: [],
        repeat: "none",
        notes: "",
        tags: "",
      });
      call("quickDraft", { operation: "clear" });
      toast("Guardada en Entrada");
    },
    "Guardar tarea",
  );
  activeQuickDraft = draft.id || "quick-" + uid();
  // A recovered draft is still unsaved; closing must offer an explicit discard.
  if (draft.id) formBaseline = "recovered-draft";
}
function persistQuickDraft() {
  if (!activeQuickDraft || !$("#dialog").open) return;
  const values = Object.fromEntries(new FormData($("#form")));
  try {
    call("quickDraft", {
      operation: "write",
      id: activeQuickDraft,
      title: values.title,
      when: values.when,
    });
    $("#draft-status").textContent = "Borrador guardado en este dispositivo.";
  } catch (err) {
    $("#draft-status").textContent =
      "No se ha podido conservar el borrador: " + err.message;
  }
}
$("#form").addEventListener("input", persistQuickDraft);
$("#form").addEventListener("change", persistQuickDraft);

function normalized(value) {
  return String(value || "")
    .normalize("NFD")
    .replace(/[\u0300-\u036f]/g, "")
    .toLowerCase();
}
function workspaceMatches(data, text) {
  const tokens = normalized(text).trim().split(/\s+/).filter(Boolean);
  if (!tokens.length) return [];
  const records = [
    ...data.items.filter((x) =>
      ["task", "habit", "event", "project"].includes(x.kind),
    ),
    ...data.topics.map((t) => ({ ...t, kind: "topic" })),
  ];
  return records
    .filter((item) => {
      const haystack = normalized(
        [item.title, item.notes, item.tags, item.category].join(" "),
      );
      return tokens.every((token) => haystack.includes(token));
    })
    .sort(
      (a, b) =>
        Number(normalized(b.title).includes(normalized(text))) -
        Number(normalized(a.title).includes(normalized(text))),
    );
}
function searchWorkspace() {
  const matches = workspaceMatches(state, workspaceQuery),
    labels = {
      task: "Tarea",
      habit: "Hábito",
      event: "Agenda",
      project: "Proyecto",
      topic: "Repaso",
    },
    icons = {
      task: "plan",
      habit: "habit",
      event: "calendar",
      project: "folder",
      topic: "book",
    };
  return (
    head(
      "Encuentra lo que necesitas",
      "Una búsqueda para toda tu organización.",
    ) +
    `<div class="toolbar"><input id="workspace-search" type="search" aria-label="Buscar en toda la app" placeholder="Título, etiqueta o nota…" value="${esc(workspaceQuery)}">${iconButton(
      "search",
      "Buscar ahora",
      () => {
        workspaceQuery = $("#workspace-search").value;
        render();
      },
    )}</div>` +
    (!workspaceQuery.trim()
      ? empty(
          "Todo está a una búsqueda",
          "También se incluyen tareas completadas y hábitos archivados.",
          "",
          () => {},
          "search",
        )
      : `<p class="muted" style="margin:18px 0">${matches.length} ${matches.length === 1 ? "resultado" : "resultados"}${matches.length > 100 ? " · mostrando los primeros 100" : ""}</p>` +
        (matches.length
          ? `<div class="list">${matches
              .slice(0, 100)
              .map((item) =>
                menuItem(
                  icons[item.kind],
                  item.title,
                  labels[item.kind] +
                    (item.done
                      ? " · completada"
                      : item.archived
                        ? " · archivado"
                        : "") +
                    (item.date ? " · " + dateLabel(item.date) : ""),
                  () => openWorkspaceResult(item),
                ),
              )
              .join("")}</div>`
          : empty(
              "No hay coincidencias",
              "Prueba con otra palabra o con parte del título.",
              "",
              () => {},
              "search",
            )))
  );
}
function openWorkspaceResult(item) {
  if (item.kind === "task") taskDetail(item);
  else if (item.kind === "habit") habitDetail(item);
  else if (item.kind === "event") eventDetail(item);
  else if (item.kind === "topic") topicDetail(item);
  else {
    query = "";
    taskFilter = "project:" + item.id;
    setPage("tasks");
  }
}
document.addEventListener("keydown", (e) => {
  if (e.target.id === "workspace-search" && e.key === "Enter") {
    e.preventDefault();
    workspaceQuery = e.target.value;
    render();
  }
});

function trashSheet() {
  const entries = call("trashList").items || [];
  const kinds = {
    task: "Tarea",
    habit: "Hábito",
    event: "Evento",
    topic: "Tema de estudio",
  };
  sheet(
    "Papelera",
    `<p class="muted">Tareas, hábitos, eventos y temas eliminados en este dispositivo. No se vacía automáticamente ni se incluye en las copias exportadas. Restaurar una copia reemplaza también este estado.</p><div class="spacer"></div>` +
      (entries.length
        ? entries
            .slice()
            .reverse()
            .map((entry) =>
              menuItem(
                "trash",
                entry.item.title,
                `${kinds[entry.item.kind]} · ${new Date(entry.deletedAt).toLocaleDateString("es")}`,
                () => trashDetail(entry),
              ),
            )
            .join("")
        : empty(
            "La papelera está vacía",
            "Aquí podrás recuperar lo que elimines.",
          )),
  );
}
function trashDetail(entry) {
  const item = entry.item;
  sheet(
    item.title,
    `<p class="detail-notes">Al recuperarlo, volverá a su sección con sus datos originales.</p><div class="spacer"></div>` +
      button(
        "Recuperar",
        () => {
          call("trashRestore", { id: item.id });
          state = call("load");
          render();
          trashSheet();
          toast("Registro recuperado");
        },
        "primary full-width",
      ) +
      menuItem(
        "trash",
        "Eliminar definitivamente",
        "No podrás recuperarlo desde la papelera",
        () =>
          form(
            "Eliminar definitivamente",
            `<p class="detail-notes">Se eliminará ${esc(item.title)} de la papelera. Esta acción no se puede deshacer.</p>`,
            () => {
              call("trashPurge", { id: item.id });
              toast("Eliminado de la papelera");
            },
            "Eliminar definitivamente",
          ),
        "danger",
      ),
  );
}

function firstHome() {
  const draft = call("quickDraft");
  return (
    editorDraftMenu() +
    `<div class="first-home"><div class="page-head"><div class="eyebrow">TU ESPACIO PERSONAL</div><h1>Un sitio para organizar tu día.</h1><p>Empieza por lo que necesitas ahora. El resto estará aquí cuando te haga falta.</p></div><section class="first-step"><span class="item-icon">${icon("plan")}</span><h2>${draft.id ? "Tienes una idea a medias" : "Saca una tarea de tu cabeza"}</h2><p>${draft.id ? esc(draft.title || "Tu borrador sigue guardado en este dispositivo.") : "Anótala en una línea. Puedes decidir cuándo hacerla después."}</p>${button(draft.id ? "Continuar mi borrador" : "Anotar mi primera tarea", quickCapture, "primary full-width")}</section><div class="first-alternatives">${menuItem("habit", "Cuidar un hábito", "Elige algo que quieras repetir", () => editHabit())}${menuItem("book", "Preparar un repaso", "Guarda un tema para aprenderlo con tiempo", () => editTopic())}${menuItem("timer", "Concentrarme un rato", "Prepara una sesión a tu ritmo", () => setPage("pomo"))}</div><div class="first-footer"><p>Tus datos se guardan en este dispositivo.</p>${button("Ya tengo una copia: restaurar", () => call("import"), "text-button")}</div></div>`
  );
}

let activeEditorDraft = null;
function editorDrafts() {
  return Object.values(call("editorDrafts").drafts || {});
}
function editorDraftMenu() {
  const count = editorDrafts().length;
  return count
    ? menuItem(
        "plan",
        `Continuar borradores (${count})`,
        "Ideas y cambios que aún no has guardado",
        showEditorDrafts,
      )
    : "";
}
function showEditorDrafts() {
  const drafts = editorDrafts().sort((a, b) => b.updated - a.updated);
  sheet(
    "Tus borradores",
    `<p class="muted">Solo en este dispositivo. No se incluyen en las copias exportadas.</p>` +
      drafts
        .map((d) =>
          menuItem(
            d.seed.kind === "habit" ? "habit" : "plan",
            new Map(d.fields).get("title") || "Sin título",
            {
              task: "Tarea",
              habit: "Hábito",
              event: "Bloque de agenda",
              topic: "Tema de estudio",
            }[d.seed.kind],
            () => resumeEditorDraft(d),
          ),
        )
        .join("") +
      (!drafts.length ? "<p>No tienes borradores pendientes.</p>" : ""),
  );
}
function resumeEditorDraft(d) {
  if (d.seed.kind === "task") editTask(d.base, d.seed);
  else if (d.seed.kind === "habit") editHabit(d.base, d.seed);
  else if (d.seed.kind === "topic")
    editTopic(d.base, { ...d.seed, draftId: d.seed.id });
  else editEvent(d.base, d.seed);
}
function beginEditorDraft(seed, base) {
  const existing = editorDrafts().find((d) => d.seed.id === seed.id);
  activeEditorDraft = existing || {
    seed: JSON.parse(JSON.stringify(seed)),
    base: base ? JSON.parse(JSON.stringify(base)) : null,
    fields: [],
    updated: Date.now(),
  };
  const status = document.createElement("p");
  status.id = "editor-draft-status";
  status.className = "muted";
  status.setAttribute("role", "status");
  status.textContent = existing
    ? "Borrador recuperado. Revisa los cambios antes de guardar."
    : "Tus cambios se conservarán como borrador en este dispositivo.";
  $("#fields").append(status);
  if (existing) {
    const values = new Map(existing.fields);
    for (const input of $("#form").elements) {
      if (!input.name) continue;
      if (input.type === "checkbox" || input.type === "radio")
        input.checked =
          values.has(input.name) && values.get(input.name) === input.value;
      else if (values.has(input.name)) {
        const value = values.get(input.name);
        if (
          input.tagName === "SELECT" &&
          ![...input.options].some((o) => o.value === value)
        )
          input.add(new Option(value + " (revisar)", value));
        input.value = value;
      }
    }
    formBaseline = "recovered-editor";
  }
}
function persistEditorDraft() {
  if (!activeEditorDraft || !$("#dialog").open) return;
  activeEditorDraft.fields = [...new FormData($("#form"))];
  activeEditorDraft.updated = Date.now();
  const status = $("#editor-draft-status");
  try {
    call("editorDrafts", {
      operation: "write",
      id: activeEditorDraft.seed.id,
      draft: activeEditorDraft,
    });
    status.textContent = "Borrador guardado en este dispositivo.";
  } catch (err) {
    status.textContent = "No se pudo guardar el borrador: " + err.message;
  }
}
function finishEditorDraft() {
  if (!activeEditorDraft) return;
  call("editorDrafts", { operation: "clear", id: activeEditorDraft.seed.id });
  activeEditorDraft = null;
}
$("#form").addEventListener("input", persistEditorDraft);
$("#form").addEventListener("change", persistEditorDraft);

function copyEditorDraft() {
  const previous = activeEditorDraft;
  const draft = JSON.parse(JSON.stringify(previous));
  draft.seed.id = draft.seed.kind === "topic" ? "topic-new:" + uid() : uid();
  if (draft.seed.kind === "topic") draft.seed.topicId = 0;
  draft.seed.created = Date.now();
  draft.base = null;
  delete draft.seed.ruleHistory;
  delete draft.seed.completed;
  delete draft.seed.done;
  if (draft.seed.subtasks)
    draft.seed.subtasks = draft.seed.subtasks.map((s) => ({
      ...s,
      done: false,
    }));
  draft.fields = [...new FormData($("#form"))];
  draft.updated = Date.now();
  try {
    call("editorDrafts", { operation: "write", id: draft.seed.id, draft });
    // Keep the original draft until the independent copy is durably stored.
    call("editorDrafts", { operation: "clear", id: previous.seed.id });
    resumeEditorDraft(draft);
    $("#editor-draft-status").textContent =
      "Copia nueva: revisa y guarda. El original no se modificará.";
  } catch (err) {
    $("#error").textContent = err.message;
  }
}
