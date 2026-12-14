/* One definition of monthly habit metrics, shared by charts and tests. */
(function (root) {
  const engine =
    typeof module !== "undefined" ? require("./engine.js") : root.Engine;
  function monthly(habits, logs, month, now) {
    const first = month + "-01",
      last = engine.date(
        new Date(Number(month.slice(0, 4)), Number(month.slice(5)), 0, 12),
      );
    const index = new Map(logs.map((l) => [l.habit + "|" + l.date, l]));
    const perHabit = habits.map((h) => ({
      habit: h,
      planned: 0,
      hit: 0,
      miss: 0,
      missing: 0,
    }));
    const days = [];
    for (let date = first; date <= last; date = engine.add(date, 1)) {
      const day = {
        date,
        planned: 0,
        hit: 0,
        miss: 0,
        missing: 0,
        future: date > now,
      };
      if (!day.future)
        for (const row of perHabit) {
          if (!engine.scheduled(row.habit, date)) continue;
          const log = index.get(row.habit.id + "|" + date);
          const status = !log
            ? "missing"
            : engine.success(row.habit, log)
              ? "hit"
              : "miss";
          row.planned++;
          row[status]++;
          day.planned++;
          day[status]++;
        }
      days.push(day);
    }
    const total = { planned: 0, hit: 0, miss: 0, missing: 0 };
    for (const d of days)
      for (const key of Object.keys(total)) total[key] += d[key];
    return { days, perHabit, total };
  }
  if (typeof module !== "undefined") module.exports = { monthly };
  root.HabitMetrics = { monthly };
})(typeof globalThis !== "undefined" ? globalThis : this);
