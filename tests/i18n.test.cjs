// Localization guards: the English catalogue is the source and the key set. Other catalogues
// (Indonesian, planned) must translate every key without changing placeholders. Migrated screens
// must not carry hardcoded UI text. See docs/i18n.md.
"use strict";
const { test } = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");

const root = path.join(__dirname, "..");
const EN = path.join(root, "app/src/main/res/values/strings.xml");

function read(file) {
  return fs.readFileSync(file, "utf8");
}

/** name -> raw XML body, for <string> and each <plurals> item. */
function catalog(xml) {
  const strings = new Map();
  const plurals = new Map();
  for (const m of xml.matchAll(/<string name="([^"]+)"(?:\s[^>]*)?>([\s\S]*?)<\/string>/g)) {
    strings.set(m[1], m[2]);
  }
  for (const m of xml.matchAll(/<plurals name="([^"]+)">([\s\S]*?)<\/plurals>/g)) {
    const items = new Map();
    for (const i of m[2].matchAll(/<item quantity="([^"]+)">([\s\S]*?)<\/item>/g)) items.set(i[1], i[2]);
    plurals.set(m[1], items);
  }
  return { strings, plurals };
}

/** Stable argument positions and conversion types, independent of sentence order. */
function placeholders(body) {
  const tokens = body.matchAll(/%%|%(?:(\d+)\$)?[-#+ 0,(]*\d*(?:\.\d+)?([tT][a-zA-Z]|[a-zA-Z])/g);
  const signature = [];
  for (const [token, position, conversion] of tokens) {
    if (token === "%%") continue;
    assert.ok(position, `format token ${token} needs an argument position`);
    signature.push(`${position}:${conversion}`);
  }
  return signature.sort();
}

function assertPluralCatalog(source, translation, locale) {
  const categories = new Intl.PluralRules(locale).resolvedOptions().pluralCategories;
  assert.deepEqual([...translation.keys()].sort(), [...source.keys()].sort());
  for (const [key, forms] of translation) {
    assert.ok(forms.has("other"), `${key} needs an other form`);
    const sourceForms = source.get(key);
    for (const [quantity, body] of forms) {
      assert.ok(categories.includes(quantity), `${key}.${quantity} is not a plural category for ${locale}`);
      assert.ok(body.trim().length > 0, `${key}.${quantity} is empty`);
      assert.deepEqual(placeholders(body), placeholders(sourceForms.get(quantity) ?? sourceForms.get("other")),
        `${key}.${quantity} changed its placeholders`);
    }
  }
}

test("format guards track argument types and allow reordering", () => {
  assert.deepEqual(placeholders("%2$d de %1$s %%"), placeholders("%1$s (%2$d%%)"));
  assert.notDeepEqual(placeholders("%1$d"), placeholders("%1$s"));
  assert.throws(() => placeholders("%d"), /needs an argument position/);
});

test("plural guards allow locale-specific forms and require a fallback", () => {
  const en = catalog('<plurals name="count"><item quantity="one">%1$d item</item><item quantity="other">%1$d items</item></plurals>').plurals;
  const pl = catalog('<plurals name="count"><item quantity="few">%1$d rzeczy</item><item quantity="other">%1$d rzeczy</item></plurals>').plurals;
  assert.doesNotThrow(() => assertPluralCatalog(en, pl, "pl"));
  assert.throws(() => assertPluralCatalog(en, pl, "en"), /not a plural category/);
  pl.get("count").set("few", "%1$s rzeczy");
  assert.throws(() => assertPluralCatalog(en, pl, "pl"), /changed its placeholders/);
  pl.get("count").delete("other");
  assert.throws(() => assertPluralCatalog(en, pl, "pl"), /needs an other form/);
});

test("navigation uses the target activity as the selected tab identity", () => {
  const sourceDir = path.join(root, "app/src/main/java/dev/plhome");
  assert.match(read(path.join(sourceDir, "MobileUi.kt")), /val on = target == selected/);
  for (const activity of ["MainActivity", "AppsActivity", "SettingsActivity"]) {
    assert.ok(read(path.join(sourceDir, `${activity}.kt`)).includes(`design.page(${activity}::class.java,`));
  }
});

test("language preference only offers shipped catalogues", () => {
  const core = read(path.join(root, "app/src/main/java/dev/plhome/LocaleCore.kt"));
  const config = read(path.join(root, "app/src/main/java/dev/plhome/Config.kt"));
  assert.match(core, /val offered = listOf\(ENGLISH\)/);
  assert.match(core, /const val DEFAULT = ENGLISH/);
  assert.match(config, /prefs\.getString\("language", LocaleCore\.DEFAULT\)/);
  assert.ok(!fs.existsSync(path.join(root, "app/src/main/res/values-pt-rBR")), "Portuguese catalogue must stay removed");
});

test("migrated screens carry no hardcoded UI text", () => {
  const migrated = fs.readFileSync(path.join(root, "tests/i18n-migrated.txt"), "utf8")
    .split("\n").map((line) => line.trim()).filter((line) => line && !line.startsWith("#"));
  const hardcoded = [
    /\bdesign\.text\(\s*"[^"]/,
    /\bdesign\.button\(\s*"[^"]/,
    /\bdesign\.banner\([^,]+,[^,]+,\s*"[^"]/,
    /\bdesign\.listRow\([^,]+,\s*"[^"]/,
    /\bdesign\.switchRow\([^,]+,\s*"[^"]/,
    /\bdesign\.group\([^,]+,\s*"[^"]/,
    /\bdesign\.header\(\s*"[^"]/,
    /\bdesign\.state\([^,]+,\s*"[^"]/,
    /\bdesign\.actionTile\([^,]+,\s*"[^"]/,
    /\bdesign\.gaugeTile\([^,]+,\s*"[^"]/,
    /\bdesign\.snackbar\(\s*"[^"]/,
    /\bdesign\.sheet\(\s*"[^"]/,
    /\bdesign\.confirm\(\s*"[^"]/,
    /\bdesign\.choose\(\s*"[A-Za-z]/,
    /\bdesign\.page\(\s*"[A-Za-z]/,
    /\bdesign\.pill\(\s*"[A-Za-z]/,
    /\bdesign\.segmented\(\s*listOf\(\s*"[A-Za-z]/,
    /\bdesign\.field\([^,]+,\s*"[A-Za-z]/,
    /\bsetText\(\s*"[A-Za-z]/,
    /\bsetTitle\(\s*"[A-Za-z]/,
    /\bcontentDescription\s*=\s*"[A-Za-z]/,
  ];
  for (const file of migrated) {
    const source = read(path.join(root, file));
    for (const pattern of hardcoded) {
      const hit = source.match(pattern);
      assert.equal(hit, null, `${file} still has hardcoded UI text: ${hit && hit[0]}`);
    }
  }
});


test("website is English only: no Portuguese routes or language switcher", () => {
  assert.ok(!fs.existsSync(path.join(root, "site/pt-br")), "site/pt-br must stay removed");
  for (const file of ["site/index.html", "site/faq/index.html"]) {
    const html = read(path.join(root, file));
    assert.ok(html.includes('<html lang="en"'), `${file} has wrong document language`);
    assert.doesNotMatch(html, /hreflang="pt/i, `${file} still declares a Portuguese alternate`);
    assert.doesNotMatch(html, /pt-br|Português/i, `${file} still links Portuguese`);
  }
});
