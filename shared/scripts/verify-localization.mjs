#!/usr/bin/env node

/**
 * Falha cedo quando um idioma suportado perde uma chave, uma tradução fica
 * vazia ou uma cópia visível é introduzida diretamente em SwiftUI.
 *
 * Uso: node scripts/verify-localization.mjs
 */
import { execFileSync } from "node:child_process";
import { existsSync, readFileSync, readdirSync, statSync } from "node:fs";
import { join, relative } from "node:path";

const root = process.cwd();
const iosRoot = existsSync(join(root, "apps/ios")) ? join(root, "apps/ios") : root;
const resources = join(iosRoot, "Sources/NolaggyApp/Resources");
const sourceRoot = join(iosRoot, "Sources");
const locales = ["pt-BR", "en", "es"];
// Marcas e símbolos não são cópia traduzível; os demais textos de interface
// precisam ser chaves presentes nos três catálogos.
const allowedVisibleLiterals = new Set(["LagCheck", "Lagcheck", "lagcheck.signallq.com", "ms", "APP CLIP", "Metacritic", "•", "·", "—", ": ", ". ", ", "]);

function stringsFor(locale, directory) {
  const path = join(directory, `${locale}.lproj/Localizable.strings`);
  const json = execFileSync("plutil", ["-convert", "json", "-o", "-", path], { encoding: "utf8" });
  return JSON.parse(json);
}

function swiftFiles(directory) {
  return readdirSync(directory, { withFileTypes: true }).flatMap((entry) => {
    const path = join(directory, entry.name);
    if (entry.isDirectory()) return swiftFiles(path);
    return entry.isFile() && path.endsWith(".swift") ? [path] : [];
  });
}

const failures = [];

function placeholders(value) {
  // Compare argumentos pelo índice para aceitar reordenação explícita (%2$@).
  let next = 1;
  return [...value.replaceAll("%%", "").matchAll(/%(?:(\d+)\$)?[-+0-9.]*([lh]*[diuoxXfFeEgGcs@])/g)]
    .map(([, position, type]) => (position || next++) + ":" + type).sort().join(",");
}

function validate(directory, target) {
  const catalogs = Object.fromEntries(locales.map((locale) => [locale, stringsFor(locale, directory)]));
  const base = catalogs["pt-BR"];
  const allKeys = new Set(Object.values(catalogs).flatMap(Object.keys));
  for (const locale of locales) {
    for (const key of allKeys) {
      const value = catalogs[locale][key];
      const where = target + " " + locale + ": " + key;
      if (value === undefined) failures.push(where + " ausente");
      else if (!value.trim()) failures.push(where + " vazia");
      else if (base[key] && placeholders(value) !== placeholders(base[key])) {
        failures.push(where + " com argumentos diferentes de pt-BR");
      }
    }
  }
  return allKeys;
}

const baseKeys = validate(resources, "app");
const widgetRoot = join(sourceRoot, "LagCheckWidget");
const widgetKeys = validate(widgetRoot, "widget");
const clipRoot = join(sourceRoot, "LagCheckClip");
const clipKeys = validate(clipRoot, "App Clip");
const literalPattern = /(?:Text|Label)\(\s*"([^"\\]+)"|accessibility(?:Label|Hint)\(Text\(\s*"([^"\\]+)"/g;

for (const path of swiftFiles(sourceRoot)) {
  const isWidget = path.startsWith(widgetRoot + "/");
  const knownKeys = isWidget ? widgetKeys : path.startsWith(clipRoot + "/") ? clipKeys : baseKeys;
  const lines = readFileSync(path, "utf8").split("\n");
  lines.forEach((line, index) => {
    const lookups = /\b(?:ClipLocalization\.(?:string|format)|WidgetLocalization\.(?:string|format)|AppLocalization\.(?:string|format)|LocalizedStringKey|localizedString)\(\s*"([^"\\]+)"/g;
    for (const [, key] of line.matchAll(lookups)) {
      if (!knownKeys.has(key)) failures.push(relative(root, path) + ":" + (index + 1) + ": chave ausente " + key);
    }
    for (const match of line.matchAll(literalPattern)) {
      const literal = match[1] ?? match[2];
      if (!knownKeys.has(literal) && !allowedVisibleLiterals.has(literal)) {
        failures.push(`${relative(root, path)}:${index + 1}: cópia visível fora do catálogo: "${literal}"`);
      }
    }
  });
}

if (failures.length) {
  console.error("Falha na validação de localização:\n" + failures.map((failure) => `- ${failure}`).join("\n"));
  process.exit(1);
}

console.log(`Localização válida: ${baseKeys.size} chaves no app, ${widgetKeys.size} no widget e ${clipKeys.size} no App Clip em ${locales.join(", ")}.`);
