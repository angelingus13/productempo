"use strict";

let reviewTab = "due";
let reviewQuery = "";
let reviewCategory = "";
let studyLimit = 0;
let studyRun = null;
let lastStudyReceipt = null;

// A restored library may legitimately reuse IDs from a different device.
function resetStudy() {
  lastStudyReceipt = null;
  reviewQuery = reviewCategory = "";
  reviewTab = "due";
  studyLimit = 0;
  studyRun = null;
}

function currentStudyTopics() {
  const { queue, results, demo, practice } = studyRun;
  if (demo) return true;
  const live = new Map(state.topics.map((t) => [t.id, t]));
  return queue.every((t, i) => {
    const item = live.get(t.id);
    if (!item || item.createdAt !== t.createdAt || item.title !== t.title ||
        item.notes !== t.notes || item.category !== t.category) return false;
    if (practice || i < results.length) return true;
    return item.completedCount === t.completedCount && item.active === t.active &&
      item.step === t.step && item.nextDue === t.nextDue && item.intervals === t.intervals;
  });
}

const studyGrades = [
  ["again", "Otra vez"],
  ["hard", "Me ha costado"],
  ["good", "Lo recuerdo"],
  ["easy", "Muy fácil"],
];
const studyExamples = [
  {
    id: -1,
    category: "Biología",
    title: "¿Por qué las hojas son verdes?",
    notes: "La clorofila absorbe sobre todo luz roja y azul. Parte de la luz verde se refleja o atraviesa la hoja y llega a nuestros ojos.",
  },
  {
    id: -2,
    category: "Lengua",
    title: "¿Qué es una anáfora?",
    notes: "En retórica, es repetir palabras al inicio de frases o versos sucesivos. Por ejemplo, «Aquí leemos, aquí pensamos, aquí aprendemos».",
  },
  {
    id: -3,
    category: "Matemáticas",
    title: "¿Cuánto es el 15 % de 80?",
    notes: "El 10 % son 8 y el 5 % son 4. Al sumarlos obtenemos 12.",
  },
];

function searchTopics() {
  const categories = new Set([
    ...(state.categories || []),
    ...state.topics.map((t) => t.category).filter(Boolean),
  ]);
  form(
    "Buscar en mi biblioteca",
    field("query", "Buscar", "search", reviewQuery, 'maxlength="180"') +
      select("category", "Categoría", [
        ["", "Todas"],
        ...Array.from(categories, (c) => [c, c]),
      ], reviewCategory),
    (d) => {
      reviewQuery = d.query.trim();
      reviewCategory = d.category;
      if (reviewTab !== "finished") reviewTab = "all";
      window.scrollTo(0, 0);
    },
    "Buscar",
  );
}

function studyOptions(options, current, label, apply) {
  return `<div role="group" aria-label="${label}" class="study-options">${options
    .map(([value, name]) => {
      const key = act(() => {
        apply(value);
        render();
        const group = document.querySelector(`.study-options[aria-label="${label}"]`);
        group?.querySelector('[aria-pressed="true"]')?.focus({ preventScroll: true });
      });
      return `<button type="button" aria-pressed="${value === current}" data-action="${key}">${name}</button>`;
    }).join("")}</div>`;
}

function studyWeek(topics, day) {
  const week = StudyQueue.forecast(topics, day);
  const max = Math.max(1, ...week.map((d) => d.count));
  return `<ol class="study-week" aria-label="Próximos siete días. Hoy incluye los atrasados.">${week
    .map(({ date, count }, i) => {
      const d = new Date(date + "T12:00:00");
      const weekday = d.toLocaleDateString("es", { weekday: "short" }).replace(".", "");
      const full = d.toLocaleDateString("es", { weekday: "long", day: "numeric", month: "long" });
      return `<li>
        <span class="study-sr">${full}, ${count} ${count === 1 ? "tema" : "temas"}</span>
        <strong aria-hidden="true">${count}</strong>
        <span class="study-track" aria-hidden="true"><i style="height:${100 * count / max}%"></i></span>
        <span aria-hidden="true">${i ? weekday : "Hoy"}</span>
      </li>`;
    }).join("")}</ol>`;
}

function studyPlan(topics, day, due) {
  const { overdue, dueToday } = StudyQueue.stats(topics, day);
  const count = due.length;
  const planned = studyLimit ? due.slice(0, studyLimit) : due;
  const note = overdue
    ? `${overdue} ${overdue === 1 ? "atrasado" : "atrasados"} · ${dueToday} para hoy`
    : count ? "Todos para hoy" : `Siguiente repaso · ${dateLabel(topics[0].nextDue)}`;
  return `<section class="study-plan">
    <div class="study-total"><strong>${count}</strong>
      <div><h2>${count === 0 ? "Todo al día" : count === 1 ? "tema pendiente" : "temas pendientes"}</h2><p>${note}</p></div>
    </div>
    ${studyWeek(topics, day)}
    ${count > 5 ? `<div class="study-size"><span>Por sesión</span>${studyOptions(
      [[5, "5"], [10, "10"], [20, "20"], [0, "Sin límite"]],
      studyLimit, "Límite de temas", (v) => { studyLimit = v; },
    )}</div>` : ""}
    ${count ? `<button type="button" class="primary study-start" aria-label="Comenzar repaso" aria-describedby="study-size" data-action="${act(() => startStudy(planned))}">
       Comenzar repaso <span id="study-size">${planned.length} ${planned.length === 1 ? "tema" : "temas"} ${icon("arrow")}</span></button>` : ""}
  </section>`;
}

function reviews() {
  if (studyRun) return studySession();
  const day = today();
  const filters = { today: day, category: reviewCategory, query: reviewQuery, scope: "all" };
  const topics = StudyQueue.select(state.topics, filters);
  const due = topics.filter((t) => t.nextDue <= day);
  const filter = [reviewCategory, reviewQuery].filter(Boolean).join(" · ");
  const top = `<div class="study-head"><h1>Aprender</h1>
    <div class="row">
      ${iconButton("search", "Buscar un tema", searchTopics)}
      ${iconButton("more", "Opciones de biblioteca", reviewMenu)}
    </div></div>`;
  const clear = filter ? `<div class="study-filter"><span>${esc(filter)}</span>
    ${button("Quitar filtro", () => {
      reviewQuery = reviewCategory = "";
      render();
    }, "text-button")}</div>` : "";
  const addTopic = button("+ Tema", () => editTopic(), "secondary");
  if (!state.topics.length && !filter) {
    return top + `<section class="study-intro">
      <div class="study-illustration" aria-hidden="true">
        <svg viewBox="0 0 300 116" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round">
          <path d="M37 91h219m-222 0h-9m237 0h13M68 79h159v12H68a6 6 0 1 1 0-12Z" fill="var(--panel)"/>
          <path d="m83 67 132-6 1 12-132 6q-8-6-1-12Z" fill="var(--accent)"/>
          <path d="M150 61Q113 34 61 48V33q55-12 89 18 42-32 89-20v17q-49-9-89 13Z" fill="var(--panel)"/>
          <path d="M150 58Q122 24 72 26V15q51-5 78 35 41-47 77-37v11q-40 1-77 34Z" fill="var(--panel)"/>
          <path d="m199 79 1 22 6-5 6 4-1-21Z" fill="var(--accent)"/>
          <path d="M44 21v16m-8-8h16m200 25v12m-6-6h12M148 9v9m-17-5 6 7m27-7-6 7" stroke="var(--accent)"/>
        </svg>
      </div>
      <h2>¿Qué recuerdas sin mirar?</h2>
      <p>Escribe una pregunta y guarda la respuesta en tus notas. En cada repaso, intenta responder de memoria antes de abrirlas.</p>
      ${button("Probar con 3 ejemplos", () => startStudy(studyExamples, true), "primary full-width")}
      <p class="muted">La prueba no modifica tu biblioteca.</p>
    </section>
    <div class="study-head"><h2>Mi biblioteca</h2>${addTopic}</div>
    <p class="muted">Añade tu primer tema para programar los repasos.</p>`;
  }
  const list = reviewTab === "due" ? due : reviewTab === "all" ? topics :
    StudyQueue.select(state.topics, { ...filters, scope: "finished" });
  const tabs = studyOptions(
    [["due", "Para hoy"], ["all", "Todos"], ["finished", "Completados"]],
    reviewTab, "Ver temas", (v) => { reviewTab = v; },
  );
  const fallback = filter ? "No hay coincidencias en esta vista." :
    reviewTab === "finished" ? "Aquí verás los planes completados." :
    reviewTab === "due" ? "No te quedan repasos para hoy." : "No tienes temas activos.";
  return top + clear + (topics.length ? studyPlan(topics, day, due) : "") +
    `<div class="study-head"><h2>Mi biblioteca</h2>${addTopic}</div>
     ${tabs}
     ${list.length ? `<div class="list study-list">${list.map((t) => menuItem(
       "book", t.title, `${t.category || "Sin categoría"} · ${t.active ? dateLabel(t.nextDue) : "Completado"}`, () => topicDetail(t),
     )).join("")}</div>` : `<p class="muted study-empty">${fallback}</p>`}`;
}

function startStudy(topics, demo = false, practice = false) {
  if (!topics.length) return;
  if (studyRun && studyRun.results.length < studyRun.queue.length) {
    setPage("reviews");
    toast("Termina el repaso en curso o pulsa Salir para iniciar otro.");
    return;
  }
  studyRun = {
    demo, practice,
    queue: topics.slice(),
    results: [],
    revealed: false,
    draft: "",
    undoToken: null,
  };
  setPage("reviews");
}

// A typed answer never becomes an editor draft or part of the native payload.
$("#app").addEventListener("input", (event) => {
  if (event.target.id === "recall-input" && studyRun) {
    studyRun.draft = event.target.value;
  }
});

function leaveStudy() {
  function exit() {
    studyRun = null;
    setPage("reviews");
  }
  if (!studyRun?.draft.trim()) return exit();
  sheet("¿Salir del repaso?",
    `<p class="muted">Se borrará tu respuesta actual. Las valoraciones ya guardadas se conservarán.</p>
     <div class="stack study-buttons">${button("Seguir repasando", () => $("#sheet").close(), "primary")}
       ${button("Salir y borrar respuesta", exit, "danger")}</div>`);
}

function studyUndo() {
  if (!studyRun.undoToken) return "";
  return button("Deshacer última valoración", undoStudyGrade, "text-button");
}

function studySession() {
  if (!currentStudyTopics()) {
    resetStudy();
    return head("La biblioteca ha cambiado", "Abre la biblioteca para empezar con los datos actuales.") +
      button("Volver a mis temas", leaveStudy, "primary");
  }
  const { queue, results, revealed, draft, demo, practice } = studyRun;
  const index = results.length;
  if (index === queue.length) return studySummary();
  const t = queue[index];
  const mode = demo ? "Ejemplo" : practice ? "Práctica" : "Tema";
  const answer = revealed
    ? `${draft.trim() ? `<div class="study-block"><h2>Tu respuesta</h2><p>${esc(draft)}</p></div>` : ""}
       <div class="study-block study-notes"><h2>Mis notas</h2><p>${esc(t.notes || "No hay notas. Valora cuánto has podido recordar.")}</p></div>`
    : `<label for="recall-input">Tu respuesta <span class="muted">(opcional)</span></label>
       <textarea autocomplete="off" spellcheck="false" maxlength="4000" id="recall-input"
         aria-describedby="recall-hint" placeholder="Escribe lo que recuerdes…">${esc(draft)}</textarea>
       <p id="recall-hint" class="muted">La respuesta se borra al valorar el tema o salir del repaso.</p>`;
  return `<section class="study-session">
    <div class="study-toolbar">
      ${button("Salir", leaveStudy, "quiet")}
      <strong>${mode} ${index + 1} de ${queue.length}</strong>
    </div>
    <div class="study-progress" aria-hidden="true"><i style="width:${100 * (index + 1) / queue.length}%"></i></div>
    ${demo || practice ? '<p class="study-notice">Práctica sin cambios en tu calendario.</p>' : ""}
    <div class="study-card">
      <div class="study-category">${icon("book")} ${esc(t.category || "Repaso")}</div>
      <h1>${esc(t.title)}</h1>
      ${answer}
    </div>
    ${revealed ? `<h2 class="study-rate">¿Cómo te ha ido?</h2>
      <div class="rating-grid">${studyGrades.map(([grade, label]) =>
        button(label, () => gradeReview(t, grade), grade === "good" ? "primary" : "")).join("")}</div>`
      : button("Mostrar mis notas", () => {
          studyRun.revealed = true;
          setPage("reviews");
        }, "primary full-width")}
    <div class="center">${studyUndo()}</div>
  </section>`;
}

function updateStudy(result) {
  studyRun.draft = "";
  studyRun.revealed = false;
  // A refresh failure must not make a committed grade actionable again.
  if (!studyRun.demo && !studyRun.practice) {
    try {
      state = call("load");
    } catch (error) {
      toast(error.message);
    }
  }
  setPage("reviews");
  if (result.reminderWarning) toast(result.reminderWarning);
}

function gradeReview(topic, grade) {
  const { demo, practice, results } = studyRun;
  const result = demo || practice ? { undoToken: "practice" } :
    call("review", { id: topic.id, grade });
  results.push({ grade, nextDue: result.nextDue, active: result.active });
  studyRun.undoToken = result.undoToken;
  if (!demo && !practice) {
    lastStudyReceipt = result.undoToken ? { id: topic.id, undoToken: result.undoToken } : null;
  }
  updateStudy(result);
}

function undoStudyGrade() {
  const { queue, results, demo, practice, undoToken } = studyRun;
  if (!undoToken || !results.length) return;
  if (studyRun.draft.trim()) {
    sheet("¿Volver al tema anterior?",
      `<p>Al deshacer se borrará la respuesta que estás escribiendo.</p>
       <div class="stack study-buttons">
         ${button("Seguir escribiendo", () => $("#sheet").close(), "primary")}
         ${button("Borrar y deshacer", undo, "danger")}
       </div>`);
  } else undo();

  function undo() {
    $("#sheet").close();
    const id = queue[results.length - 1].id;
    const result = demo || practice ? {} : call("undoReview", { id, undoToken });
    if (!demo && !practice) lastStudyReceipt = null;
    results.pop();
    studyRun.undoToken = null;
    updateStudy(result);
  }
}

function studySummary() {
  const { queue, results, demo, practice } = studyRun;
  const difficult = queue.filter((_, i) => ["again", "hard"].includes(results[i].grade));
  const nextDates = results.filter((r) => r.active && r.nextDue).map((r) => r.nextDue).sort();
  const note = demo || practice ? "Práctica terminada. Tu calendario sigue igual." :
    nextDates.length ? `Próximo repaso de esta sesión · ${dateLabel(nextDates[0])}` :
    "Tus valoraciones se han guardado.";
  const recap = studyGrades.map(([grade, label]) => {
    const n = results.filter((r) => r.grade === grade).length;
    return `<li><span>${label}</span>
      <span class="study-progress" aria-hidden="true"><i style="width:${100 * n / results.length}%"></i></span>
      <strong>${n}</strong></li>`;
  }).join("");
  return `<section class="study-summary">
    <h1>Repaso terminado</h1>
    <div class="study-card">
      <div class="study-total"><strong>${results.length}</strong><p>${results.length === 1 ? "repaso completado en esta sesión" : "repasos completados en esta sesión"}</p></div>
      <ul>${recap}</ul>
      <p class="muted">${note}</p>
    </div>
    ${difficult.length && !practice ? `<div class="study-repeat">
      ${button(`Practicar de nuevo (${difficult.length})`, () => startStudy(difficult, demo, true), "primary full-width")}
      <p class="muted">Repite los temas que más te costaron sin cambiar sus fechas.</p></div>` : ""}
    ${button("Volver a mis temas", leaveStudy, difficult.length && !practice ? "secondary full-width" : "primary full-width")}
    <div class="center">${studyUndo()}</div>
  </section>`;
}
