"use strict";
let plusSheetOpen = false;
function plusStatus() {
  return call("plusStatus");
}
function plusChanged() {
  if (
    plusSheetOpen &&
    $("#sheet").open &&
    $("#sheet-title")?.textContent === "Productempo Plus"
  )
    plusHome();
}
function plusGate(fn) {
  if (plusStatus().active) fn();
  else plusHome();
}
function plusHome() {
  const s = plusStatus();
  plusSheetOpen = true;
  sheet(
    "Productempo Plus",
    `<div class="plus-intro"><span class="tag">${s.preview ? "Vista previa de desarrollo" : s.owned ? "Plus activo" : "Pago único"}</span><h3>Menos preparación.<br>Más tiempo para hacerlo.</h3><p>Automatiza la organización y entiende mejor tu tiempo. Todo lo que ya usas sigue siendo gratis.</p></div>` +
      `<div class="list">${menuItem("calendar", "Planificar mis tareas", "Busca huecos en tu agenda y revisa la propuesta", () => plusGate(autoPlanForm))}${menuItem("folder", "Mis plantillas", "Convierte una lista habitual en tareas con fecha", () => plusGate(templateLibrary))}${menuItem("chart", "Informe de enfoque", "Compara dos semanas y guarda un PDF", () => plusGate(plusReport))}</div>` +
      `<div class="card"><h3>Gratis, sin recortes</h3><p class="muted">Tareas, agenda, Pomodoro, hábitos y gráficas, repasos, objetivos semanales, notas y copias de seguridad. Sin anuncios.</p></div><p class="muted" role="status">${esc(s.message || "Compras aún no disponibles.")}</p>` +
      (s.canBuy
        ? button(
            "Activar Plus · " + s.price,
            () => call("plusBuy"),
            "primary full-width",
          )
        : "") +
      button("Restaurar compras", () => call("plusRestore"), "text-button") +
      (s.debug
        ? `<div class="card"><p class="muted">Solo en esta compilación de desarrollo. No es una compra ni una prueba con cobro.</p>${button(
            s.preview ? "Desactivar vista previa" : "Probar Plus sin pagar",
            () => {
              call("plusPreview", { on: !s.preview });
              plusHome();
            },
            "secondary full-width",
          )}</div>`
        : ""),
  );
}
function autoPlanForm() {
  const tasks = rows("task")
    .filter((t) => !t.done)
    .sort(
      (a, b) =>
        a.priority - b.priority ||
        (a.date || "9999").localeCompare(b.date || "9999"),
    )
    .slice(0, 50);
  if (!tasks.length) {
    sheet(
      "Planificador Plus",
      empty(
        "Primero, añade una tarea",
        "El planificador necesita tareas pendientes.",
        "Crear tarea",
        () => editTask(),
      ),
    );
    return;
  }
  form(
    "Planificar mis tareas",
    field(
      "date",
      "Día del plan",
      "date",
      today(),
      `required min="${today()}"`,
    ) +
      grid(
        field("start", "Desde", "time", "09:00", "required"),
        field("end", "Hasta", "time", "18:00", "required"),
      ) +
      field(
        "gap",
        "Descanso entre bloques (min)",
        "number",
        5,
        'required min="0" max="60"',
      ) +
      `<p class="muted">Se respeta la agenda existente. Hoy se usará solo el tiempo que queda. Selecciona tareas y estima su duración; se colocan en este orden.</p>` +
      tasks
        .map(
          (t, i) =>
            `<div class="plus-task">${check("pick" + i, t.title, false)}${field("duration" + i, "Minutos para " + t.title, "number", 25, 'required min="5" max="240"')}</div>`,
        )
        .join(""),
    (d) => {
      const request = {
        date: d.date,
        start: d.start,
        end: d.end,
        gap: Number(d.gap),
        tasks: tasks
          .filter((t, i) => d["pick" + i] === "on")
          .map((t) => ({
            id: t.id,
            minutes: Number(d["duration" + tasks.indexOf(t)]),
          })),
      };
      const plan = call("plusPlan", request);
      setTimeout(() => planPreview(request, plan), 0);
    },
    "Ver propuesta",
  );
}
function planPreview(request, plan) {
  sheet(
    "Tu propuesta",
    `<p class="muted">${esc(request.date)} · ${plan.blocks.length} bloques. Las fechas de las tareas no cambian.</p>` +
      (plan.blocks.length
        ? `<div class="list">${plan.blocks.map((b) => `<div class="item"><strong class="plan-time">${esc(b.start)}<br>${esc(b.end)}</strong><span>${esc(b.title)}</span></div>`).join("")}</div>`
        : empty(
            "No hay bloques que guardar",
            "Amplía el horario o reduce la selección.",
          )) +
      (plan.unplaced.length
        ? `<h3 style="margin-top:20px">Fuera del plan</h3>${plan.unplaced.map((t) => `<p class="detail-notes">${esc(t.title)}: ${esc(t.reason)}</p>`).join("")}`
        : "") +
      (plan.blocks.length
        ? button(
            "Guardar bloques en mi agenda",
            () => {
              const result = call("plusApply", {
                ...request,
                preview: plan.blocks,
              });
              state = call("load");
              agendaDate = request.date;
              agendaView = "day";
              setPage("agenda");
              toast(result.count + " bloques guardados");
            },
            "primary full-width",
          )
        : "") +
      button("Cambiar propuesta", autoPlanForm, "quiet"),
  );
}
function templateLibrary() {
  sheet(
    "Mis plantillas",
    `<p class="muted">Guarda los pasos que repites al estudiar, trabajar o preparar algo. Cada uso crea tareas independientes.</p>` +
      (rows("template").length
        ? `<div class="list">${rows("template")
            .map((t) =>
              menuItem("folder", t.title, t.steps.length + " tareas", () =>
                templateDetail(t),
              ),
            )
            .join("")}</div>`
        : empty(
            "Tu primera plantilla",
            "Por ejemplo: preparar un examen o revisar la semana.",
          )) +
      button("Crear plantilla", () => editTemplate(), "primary full-width"),
  );
}
function editTemplate(old) {
  form(
    old ? "Editar plantilla" : "Nueva plantilla",
    field(
      "title",
      "Nombre de la plantilla",
      "text",
      old?.title || "",
      'required maxlength="180"',
    ) + area("steps", "Una tarea por línea", old?.steps.join("\n") || ""),
    (d) => {
      const steps = d.steps
        .split("\n")
        .map((x) => x.trim())
        .filter(Boolean);
      if (!steps.length || steps.length > 100)
        throw Error("Escribe entre 1 y 100 tareas.");
      save({
        ...old,
        ...(!old ? fresh("template") : {}),
        title: d.title.trim(),
        steps,
      });
      setTimeout(templateLibrary, 0);
    },
  );
}
function templateDetail(t) {
  sheet(
    t.title,
    `<ol class="detail-notes">${t.steps.map((s) => `<li>${esc(s)}</li>`).join("")}</ol>` +
      button(
        "Crear tareas desde esta plantilla",
        () => {
          const token = uid();
          form(
            "Usar plantilla",
            field("date", "Fecha de las tareas", "date", today(), "required"),
            (d) => {
              const result = call("plusTemplate", {
                id: t.id,
                date: d.date,
                token,
              });
              state = call("load");
              toast(result.count + " tareas creadas");
            },
            "Crear tareas",
          );
        },
        "primary full-width",
      ) +
      menuItem(
        "edit",
        "Editar plantilla",
        "No modifica tareas creadas anteriormente",
        () => editTemplate(t),
      ) +
      menuItem(
        "trash",
        "Eliminar plantilla",
        "Las tareas ya creadas se conservan",
        () =>
          form(
            "Eliminar plantilla",
            `<p>Se eliminará ${esc(t.title)}. Las tareas existentes se conservan.</p>`,
            () => {
              call("delete", { id: t.id });
              state = call("load");
              setTimeout(templateLibrary, 0);
            },
            "Eliminar",
          ),
        "danger",
      ),
  );
}
function plusReport() {
  const report = call("plusReport"),
    delta = report.current - report.previous;
  sheet(
    "Informe de enfoque",
    `<p class="muted">${esc(report.start)} — ${esc(report.end)}. Solo sesiones completadas.</p><div class="stats-strip"><div class="stat"><strong>${report.current}</strong><span class="label">min · últimos 7 días</span></div><div class="stat"><strong>${report.previous}</strong><span class="label">min · 7 anteriores</span></div><div class="stat"><strong>${report.sessions}</strong><span class="label">sesiones recientes</span></div></div><p class="detail-notes">${delta === 0 ? "El mismo tiempo registrado en ambos periodos." : Math.abs(delta) + " minutos " + (delta > 0 ? "más" : "menos") + " que en los siete días anteriores."}</p>${barChart(report.days)}<p class="muted">Son datos para organizarte, no una puntuación de productividad. Las pausas y sesiones incompletas no se suman.</p>` +
      button(
        "Guardar informe PDF",
        () => call("plusPdf"),
        "primary full-width",
      ),
  );
}
