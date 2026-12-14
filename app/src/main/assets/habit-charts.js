"use strict";
let habitChartMonth = today().slice(0, 7),
  habitChartFilter = "";
function moveHabitMonth(n) {
  const d = new Date(habitChartMonth + "-01T12:00:00");
  d.setMonth(d.getMonth() + n);
  habitChartMonth = Engine.date(d).slice(0, 7);
  render();
}
function habitAnalytics() {
  const all = rows("habit");
  if (habitChartFilter && !all.some((h) => h.id === habitChartFilter))
    habitChartFilter = "";
  const habits = all.filter((h) =>
    habitChartFilter ? h.id === habitChartFilter : !h.archived,
  );
  const data = HabitMetrics.monthly(
      habits,
      rows("log"),
      habitChartMonth,
      today(),
    ),
    t = data.total;
  const pct = t.planned ? Math.round((t.hit / t.planned) * 100) : null;
  const monthLabel = new Date(
    habitChartMonth + "-01T12:00:00",
  ).toLocaleDateString("es", { month: "long", year: "numeric" });
  return (
    head(
      "Tus hábitos, en perspectiva",
      "Cada registro actualiza estas gráficas.",
    ) +
    `<div class="planning-access">${button(
      "Volver a hábitos",
      () => {
        habitTab = "today";
        habitArchive = false;
        render();
      },
      "quiet",
    )}</div><div class="calendar-header">${iconButton("back", "Mes anterior", () => moveHabitMonth(-1))}<h2>${esc(monthLabel)}</h2>${habitChartMonth < today().slice(0, 7) ? iconButton("chevron", "Mes siguiente", () => moveHabitMonth(1)) : '<span style="width:48px"></span>'}</div>` +
    `<label for="habit-chart-filter">Mostrar</label><select id="habit-chart-filter">${[["", "Todos los hábitos activos"], ...all.map((h) => [h.id, h.title + (h.archived ? " (archivado)" : "")])].map(([v, n]) => `<option value="${esc(v)}" ${v === habitChartFilter ? "selected" : ""}>${esc(n)}</option>`).join("")}</select>` +
    (!habits.length
      ? empty(
          "Todavía no hay hábitos",
          "Crea uno para empezar a ver tu progreso.",
          "Crear hábito",
          () => editHabit(),
          "habit",
        )
      : `<section class="card habit-overview"><div class="habit-donut" style="--achieved:${t.planned ? (100 * t.hit) / t.planned : 0}%;--recorded:${t.planned ? (100 * (t.hit + t.miss)) / t.planned : 0}%" role="img" aria-label="${pct === null ? "Sin días programados" : pct + " por ciento completado"}"><span><strong>${pct === null ? "—" : pct + "%"}</strong><small>cumplimiento</small></span></div><div class="chart-legend"><p><i class="hit-key"></i>${t.hit} cumplidos</p><p><i class="miss-key"></i>${t.miss} sin alcanzar la meta</p><p><i class="missing-key"></i>${t.missing} sin registrar</p></div></section><p class="muted">Sobre ${t.planned} ocasiones programadas hasta hoy. No se cuentan días futuros ni descansos. Se usan los días y la meta actuales de cada hábito.</p>` +
        `<section class="card"><h2>Hábitos cumplidos por día</h2><p class="muted">La línea sube o baja según los hábitos completados.</p>${habitLine(data.days)}<p class="muted">Sin registro se muestran 0 cumplidos. Un hueco indica que no había hábitos programados.</p></section>` +
        `<section class="card"><h2>Progreso por hábito</h2>${data.perHabit.map((r) => `<div class="habit-progress-row"><div><strong>${esc(r.habit.title)}</strong><span>${r.hit} / ${r.planned}${r.planned ? " · " + Math.round((r.hit / r.planned) * 100) + "%" : ""}</span></div>${progress(r.hit, r.planned || 1)}</div>`).join("")}</section>` +
        details(
          "Ver y corregir registros",
          `<p class="muted">Toca un día para editar los valores. Cumplidos / programados.</p><div class="habit-day-grid">${data.days.map((d) => `<button ${d.future || !d.planned ? "disabled" : ""} aria-label="${esc("Registros del " + d.date)}" data-action="${act(() => habitChartDay(d.date, habits))}"><strong>${Number(d.date.slice(-2))}</strong><small>${d.future ? "Próximo" : !d.planned ? "Descanso" : d.hit + " / " + d.planned}</small></button>`).join("")}</div>`,
        ))
  );
}
function habitLine(days) {
  const max = Math.max(1, ...days.map((d) => d.planned)),
    w = 340,
    h = 170,
    left = 28,
    top = 12,
    bottom = 140;
  const x = (i) => left + (i * (w - left - 10)) / (days.length - 1),
    y = (n) => bottom - (n * (bottom - top)) / max;
  let path = "",
    open = false;
  const dots = [];
  days.forEach((d, i) => {
    if (d.future || !d.planned) {
      open = false;
      return;
    }
    path += (open ? " L" : " M") + x(i).toFixed(2) + " " + y(d.hit).toFixed(2);
    open = true;
    dots.push(
      `<circle cx="${x(i)}" cy="${y(d.hit)}" r="2.5"><title>${d.date}: ${d.hit} de ${d.planned}; ${d.missing} sin registrar</title></circle>`,
    );
  });
  return `<svg class="habit-line" viewBox="0 0 ${w} ${h}" role="img" aria-label="Evolución diaria de hábitos cumplidos. Valores disponibles en Ver y corregir registros.">${[0, max].map((n) => `<line x1="${left}" x2="${w - 10}" y1="${y(n)}" y2="${y(n)}" class="chart-grid"/><text x="18" y="${y(n) + 4}" text-anchor="end">${n}</text>`).join("")}<path d="${path}" class="chart-path"/>${dots.join("")}${[0, Math.floor((days.length - 1) / 2), days.length - 1].map((i) => `<text x="${x(i)}" y="163" text-anchor="middle">${i + 1}</text>`).join("")}</svg>`;
}
function habitChartDay(date, habits) {
  sheet(
    dateLabel(date),
    habits
      .filter((h) => scheduled(h, date))
      .map((h) => {
        const log = rows("log").find(
          (l) => l.habit === h.id && l.date === date,
        );
        return menuItem(
          "habit",
          h.title,
          log
            ? `${log.value} ${Engine.habitRule(h, date).unit} · ${success(h, log) ? "Cumplido" : "Meta no alcanzada"}`
            : "Sin registrar",
          () => logHabit(h, date),
        );
      })
      .join(""),
  );
}
document.addEventListener("change", (e) => {
  if (e.target.id === "habit-chart-filter") {
    habitChartFilter = e.target.value;
    render();
  }
});
