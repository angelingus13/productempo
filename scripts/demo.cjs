"use strict";

// Package the same study view as Android, with an empty read-only bridge.
// This file is only for browser previews. It is never bundled in the APK.
const { readFileSync, mkdirSync, writeFileSync } = require("node:fs");
const path = require("node:path");
const { createHash } = require("node:crypto");
const assets = path.resolve(__dirname, "../app/src/main/assets");
const read = (file) => readFileSync(path.join(assets, file), "utf8").replace(/\r\n/g, "\n");
const dir = path.resolve(__dirname, "../dist");

const setup = `
  page = "reviews";
  window.Native = {
    call(action) {
      if (action === "load") return JSON.stringify({
        items: [], topics: [], history: [], categories: [],
        meta: { settings: { theme: document.body.classList.contains("dark") ? "dark" : "light" } }
      });
      if (action === "chrome") return "{}";
      throw new Error("Esta función solo está disponible en Android.");
    },
  };
`;
const theme = `
  const switchTheme = document.getElementById("settings-button");
  switchTheme.className = "secondary";
  switchTheme.removeAttribute("aria-label");
  switchTheme.onclick = () => {
    const dark = document.body.classList.toggle("dark");
    switchTheme.textContent = dark ? "Modo claro" : "Modo oscuro";
  };
  switchTheme.textContent = "Modo oscuro";
  if (matchMedia("(prefers-color-scheme: dark)").matches) switchTheme.click();
`;
const css = `
  #nav, #quick-button, .study-head .row, .study-intro ~ * { display: none; }
  .app-header, main { max-width: 555px; }
  .app-header { border-bottom: 1px solid var(--line); }
  main { padding-bottom: 40px; }
  .study-head { justify-content: center; margin: 20px 0; }
  .study-intro { padding-block: 36px; }
  #settings-button { font-size: .8125rem; }
`;
const scripts = [
  read("engine.js"), read("app.js"), read("workspace.js"), read("study-queue.js"),
  read("study.js"), setup, read("views.js"), theme,
].map((s) => s.replace(/<\/script/gi, "<\\/script"));
const hashes = scripts.map((s) =>
  "'sha256-" + createHash("sha256").update(s).digest("base64") + "'",
);
const html = read("index.html")
  .replace("<title>Productempo</title>", "<title>Productempo · Demo de repaso</title>")
  .replace("Agenda · enfoque · hábitos", "Android · Demo sin conexión")
  .replace("script-src 'self'", "script-src " + hashes.join(" "))
  .replace(/<link rel="stylesheet".*?\/>/g, "")
  .replace("</head>", () => `<style>${read("style.css")}\n${read("study.css")}\n${css}</style></head>`)
  .replace(/<script src=.*?<\/script>/g, "")
  .replace("</body>", () => scripts.map((s) => `<script>${s}</script>`).join("\n") + "</body>");
mkdirSync(dir, { recursive: true });
writeFileSync(path.join(dir, "productempo.html"), html);
console.log("Demo de Aprender disponible en dist/productempo.html");
