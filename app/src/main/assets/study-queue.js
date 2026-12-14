/* Review sessions use local calendar dates, just like the native topic editor. */
(function () {
  "use strict";
  const titles = new Intl.Collator("es", { sensitivity: "base", numeric: true });

  function localDay(date) {
    const month = String(date.getMonth() + 1).padStart(2, "0");
    const day = String(date.getDate()).padStart(2, "0");
    return date.getFullYear() + "-" + month + "-" + day;
  }

  function validDay(value) {
    return (
      /^\d{4}-\d{2}-\d{2}$/.test(value) &&
      localDay(new Date(value + "T12:00:00")) === value
    );
  }

  function scheduledTopics(topics, finished = false) {
    const seen = new Set();
    return topics.filter((topic) => {
      if (
        !(finished ? [false, 0] : [true, 1]).includes(topic?.active) ||
        topic.id == null ||
        !validDay(topic.nextDue)
      )
        return false;
      const id = String(topic.id);
      if (!id || seen.has(id)) return false;
      seen.add(id);
      return true;
    });
  }

  function normalize(text) {
    return (text || "")
      .normalize("NFD")
      .replace(/[\u0300-\u036f\s]/g, "")
      .toLowerCase();
  }

  function select(
    topics,
    { today, category = "", query = "", scope = "due", limit = 0 },
  ) {
    const needle = normalize(query);
    const queue = scheduledTopics(topics, scope === "finished").filter((topic) => {
      if (category && topic.category !== category) return false;
      if (scope === "due" && topic.nextDue > today) return false;
      if (scope === "upcoming" && topic.nextDue <= today) return false;
      return (
        !needle ||
        [topic.title, topic.category, topic.notes].some((text) =>
          normalize(text).includes(needle),
        )
      );
    });
    queue.sort((a, b) => {
      if (a.nextDue === b.nextDue) return titles.compare(a.title, b.title);
      return a.nextDue < b.nextDue ? -1 : 1;
    });
    return limit > 0 ? queue.slice(0, limit) : queue;
  }

  function stats(topics, today) {
    const active = scheduledTopics(topics);
    const counts = { overdue: 0, dueToday: 0, upcoming: 0, total: active.length };
    for (const { nextDue } of active) {
      if (nextDue < today) counts.overdue++;
      else if (nextDue === today) counts.dueToday++;
      else counts.upcoming++;
    }
    return counts;
  }

  function forecast(topics, today, days = 7) {
    const counts = new Map();
    for (const { nextDue } of scheduledTopics(topics)) {
      const date = nextDue < today ? today : nextDue;
      counts.set(date, (counts.get(date) || 0) + 1);
    }
    // Advance the calendar at local noon across changes in daylight saving time.
    const cursor = new Date(today + "T12:00:00");
    return Array.from({ length: days }, () => {
      const date = localDay(cursor);
      cursor.setDate(cursor.getDate() + 1);
      return { date, count: counts.get(date) || 0 };
    });
  }

  const api = { select, stats, forecast };
  if (typeof module !== "undefined") module.exports = api;
  if (typeof window !== "undefined") window.StudyQueue = api;
})();
