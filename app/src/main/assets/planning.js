"use strict";
function weekStart(date = today()) {
  return add(date, -((new Date(date + "T12:00:00").getDay() + 6) % 7));
}
function planRecord(scope, date) {
  const id = `plan-${scope}-${date}`;
  return structuredPlan(
    state.items.find((x) => x.id === id) || {
      id,
      kind: "plan",
      scope,
      date,
      goals: [],
      priorities: [],
      wins: "",
      next: "",
    },
  );
}
function structuredPlan(value) {
  return JSON.parse(JSON.stringify(value));
}
function dailyPriorities() {
  const plan = planRecord("day", today());
  const chosen = plan.priorities
    .map((id) => rows("task").find((t) => t.id === id))
    .filter(Boolean);
  return (
    section("Lo importante de hoy", "Elegir", choosePriorities) +
    (chosen.length
      ? `<div class="list priority-list">${chosen.map(taskCard).join("")}</div>`
      : `<p class="muted planning-hint">Elige hasta tres tareas para tenerlas a mano. No cambia sus fechas.</p>`)
  );
}
function choosePriorities() {
  const plan = planRecord("day", today());
  const tasks = rows("task").filter(
    (t) => !t.done || plan.priorities.includes(t.id),
  );
  if (!tasks.length) {
    sheet(
      "Lo importante de hoy",
      empty(
        "Primero, una tarea",
        "Después podrás destacarla aquí.",
        "Añadir tarea",
        () => editTask(),
      ),
    );
    return;
  }
  form(
    "Lo importante de hoy",
    `<p class="muted">Hasta tres tareas. Las demás seguirán en tu lista.</p>` +
      tasks
        .map((t, i) =>
          check("pick" + i, t.title, plan.priorities.includes(t.id)),
        )
        .join(""),
    (d) => {
      const ids = tasks
        .filter((t, i) => d["pick" + i] === "on")
        .map((t) => t.id);
      if (ids.length > 3) throw Error("Elige como máximo tres tareas.");
      save({ ...plan, priorities: ids });
    },
  );
}
function weekSheet(date = weekStart()) {
  const plan = planRecord("week", date);
  const count = plan.goals.filter((g) => g.done).length;
  sheet(
    "Mi semana",
    `<div class="calendar-header">${iconButton("back", "Semana anterior", () => weekSheet(add(date, -7)))}<strong>${esc(dateLabel(date))} — ${esc(dateLabel(add(date, 6)))}</strong>${iconButton("chevron", "Semana siguiente", () => weekSheet(add(date, 7)))}</div><p class="muted">${count} de ${plan.goals.length} objetivos completados</p>` +
      (plan.goals.length
        ? `<div class="list" style="margin-top:16px">${plan.goals
            .map(
              (g, i) =>
                `<div class="item"><button class="check-button" aria-label="${esc((g.done ? "Reabrir objetivo " : "Completar objetivo ") + g.title)}" data-action="${act(
                  () => {
                    const latest = planRecord("week", date);
                    latest.goals[i].done = !g.done;
                    save(latest);
                    weekSheet(date);
                  },
                )}"><span class="check-circle ${g.done ? "checked" : ""}">${g.done ? icon("check") : ""}</span></button><span class="item-title ${g.done ? "done" : ""}">${esc(g.title)}</span>${iconButton("edit", "Editar objetivo " + g.title, () => editGoal(date, i))}</div>`,
            )
            .join("")}</div>`
        : empty(
            "¿Qué quieres sacar adelante?",
            "Anota un resultado concreto para esta semana.",
          )) +
      button("Añadir objetivo", () => editGoal(date), "primary full-width") +
      `<div class="section-head"><h2>Del objetivo a la acción</h2></div><p class="muted">Crea tareas para los pasos concretos y reserva tiempo en la agenda.</p><div class="row">${button("Crear tarea", () => editTask(null, { date }), "secondary")}${button(
        "Ver esta semana",
        () => {
          agendaDate = date;
          agendaView = "week";
          setPage("agenda");
        },
        "quiet",
      )}</div>`,
  );
}
function editGoal(date, index = -1) {
  const plan = planRecord("week", date),
    goal = plan.goals[index];
  form(
    goal ? "Editar objetivo" : "Objetivo semanal",
    field(
      "title",
      "¿Qué quieres conseguir?",
      "text",
      goal?.title || "",
      "required maxlength=300",
    ) + (goal ? check("remove", "Eliminar este objetivo", false) : ""),
    (d) => {
      const latest = planRecord("week", date);
      if (d.remove === "on") latest.goals.splice(index, 1);
      else {
        const value = { title: d.title.trim(), done: goal?.done || false };
        if (!value.title) throw Error("Escribe un objetivo.");
        if (index < 0) latest.goals.push(value);
        else latest.goals[index] = value;
      }
      save(latest);
      // Reopen after the shared form handler finishes closing and rendering.
      setTimeout(() => weekSheet(date), 0);
    },
  );
}
function reflectionSheet(date = today()) {
  const plan = planRecord("day", date);
  const history = rows("plan")
    .filter((p) => p.scope === "day" && (p.wins || p.next))
    .sort((a, b) => b.date.localeCompare(a.date));
  sheet(
    "Cierre del día",
    `<div class="calendar-header">${iconButton("back", "Día anterior", () => reflectionSheet(add(date, -1)))}<strong>${esc(dateLabel(date))}</strong>${date < today() ? iconButton("chevron", "Día siguiente", () => reflectionSheet(add(date, 1))) : '<span style="width:48px"></span>'}</div><p class="muted">Unas líneas bastan. Estas notas son solo para ti.</p>` +
      (plan.wins || plan.next
        ? `<div class="reflection-copy"><h3>Lo que salió bien</h3><p>${esc(plan.wins || "Sin nota")}</p><h3>Para la próxima</h3><p>${esc(plan.next || "Sin nota")}</p></div>`
        : empty(
            "Todavía no hay notas",
            "Puedes escribir ahora o volver más tarde.",
            "",
            () => {},
            "book",
          )) +
      button(
        "Escribir mi cierre",
        () =>
          form(
            "Cierre del día",
            area("wins", "¿Qué salió bien?", plan.wins) +
              area(
                "next",
                "¿Qué quieres cambiar o dejar para mañana?",
                plan.next,
              ),
            (d) => {
              save({
                ...planRecord("day", date),
                wins: d.wins.trim(),
                next: d.next.trim(),
              });
              setTimeout(() => reflectionSheet(date), 0);
            },
          ),
        "primary full-width",
      ) +
      (history.length
        ? section("Mis notas anteriores") +
          `<div class="list">${history.map((p) => menuItem("book", dateLabel(p.date), p.date, () => reflectionSheet(p.date))).join("")}</div>`
        : ""),
  );
}
