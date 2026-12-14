/* Pure local-calendar functions: no UTC date truncation or fixed-length day arithmetic. */
(function (root) {
  const date = (d) => {
    let x = d instanceof Date ? d : new Date(d + "T12:00:00");
    return (
      x.getFullYear() +
      "-" +
      String(x.getMonth() + 1).padStart(2, "0") +
      "-" +
      String(x.getDate()).padStart(2, "0")
    );
  };
  const add = (d, n) => {
    let x = new Date(d + "T12:00:00");
    x.setDate(x.getDate() + n);
    return date(x);
  };
  const today = () => date(new Date());
  function next(d, rule) {
    if (!d || !rule || rule === "none") return "";
    let x = new Date(d + "T12:00:00");
    if (rule === "monthly") {
      let day = x.getDate();
      x.setDate(1);
      x.setMonth(x.getMonth() + 1);
      let last = new Date(x.getFullYear(), x.getMonth() + 1, 0).getDate();
      x.setDate(Math.min(day, last));
      return date(x);
    }
    return add(d, rule === "weekly" ? 7 : Math.max(1, Number(rule) || 1));
  }
  function occurs(e, d) {
    if (!e.date || d < e.date) return false;
    if (d === e.date) return true;
    if (!e.repeat || e.repeat === "none") return false;
    if (e.until && d > e.until) return false;
    if (e.repeat === "monthly") {
      let a = new Date(e.date + "T12:00:00"),
        b = new Date(d + "T12:00:00"),
        last = new Date(b.getFullYear(), b.getMonth() + 1, 0).getDate();
      return b.getDate() === Math.min(a.getDate(), last);
    }
    let x = e.date;
    for (let i = 0; i < 40000 && x < d; i++) x = next(x, e.repeat);
    return x === d;
  }
  function habitRule(h, d) {
    if (!h.ruleHistory?.length) return h;
    let lo = 0,
      hi = h.ruleHistory.length - 1;
    while (lo < hi) {
      const mid = Math.ceil((lo + hi) / 2);
      if (h.ruleHistory[mid].from <= d) lo = mid;
      else hi = mid - 1;
    }
    const rule = h.ruleHistory[lo];
    return { ...h, ...rule };
  }
  function habitStart(h) {
    return [h.start, ...(h.ruleHistory || []).map((r) => r.start)].sort()[0];
  }
  function scheduled(h, d) {
    h = habitRule(h, d);
    if (d < h.start) return false;
    let dow = new Date(d + "T12:00:00").getDay();
    return !h.days || h.days.includes(String(dow));
  }
  function success(h, log) {
    h = habitRule(h, log?.date || today());
    return (
      !!log &&
      (h.negative
        ? Number(log.value) <= Number(h.target)
        : Number(log.value) >= Number(h.target))
    );
  }
  function streak(h, logs, now = today()) {
    const byDate = new Map(
      logs.filter((x) => x.habit === h.id).map((x) => [x.date, x]),
    );
    const start = habitStart(h);
    let d = now,
      n = 0,
      first = true;
    for (let i = 0; i < 10000 && d >= start; i++, d = add(d, -1)) {
      if (!scheduled(h, d)) continue;
      const l = byDate.get(d);
      if (success(h, l)) {
        n++;
        first = false;
      } else if (first && d === now) {
        first = false;
        continue;
      } else break;
    }
    return n;
  }
  const api = {
    date,
    add,
    today,
    next,
    occurs,
    scheduled,
    success,
    streak,
    habitRule,
    habitStart,
  };
  if (typeof module !== "undefined") module.exports = api;
  root.Engine = api;
})(typeof globalThis !== "undefined" ? globalThis : this);
