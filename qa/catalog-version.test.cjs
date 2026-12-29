// node --test qa/catalog-version.test.cjs. Local files and a DOM stub only.
const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const read = file => fs.readFileSync(path.join(__dirname, "..", file), "utf8");
const source = read("system-apps/system-apps.js");
const data = JSON.parse(read("data/system-apps.json"));
const feed = JSON.parse(read("system-apps/feed.json"));
const query = (pkg, version) => "?" + new URLSearchParams({package:pkg, version});
const first = data.apps.find(a => a.versions.length);
const version = first.versions[0].version;
function page(response = () => ({ok:true, json:async () => data})) {
  const dom = {app:{}, copy:{}};
  const document = {getElementById:id => dom[id], title:""};
  const location = {};
  const api = vm.runInNewContext(source + "\nSA", {
    window:{}, location, document, URLSearchParams,
    fetch:async url => {
      assert.equal(url, "../data/system-apps.json");
      return response();
    },
  }, {timeout:1000, codeGeneration:{strings:false, wasm:false}});
  return async search => {
    location.search = search;
    dom.app.innerHTML = "";
    await api.versionPage();
    return {title:document.title, html:dom.app.innerHTML};
  };
}

test("All known versions keep their package and version together", async () => {
  const render = page();
  let count = 0;
  for (const app of data.apps) for (const v of app.versions) {
    const result = await render(query(app.package, v.version));
    assert.equal(result.title, app.name + " " + v.version + " APK — XyperOTA");
    assert.ok(result.html.includes(app.package));
    if (!v.download_url) assert.doesNotMatch(result.html, / download rel=/);
    count++;
  }
  assert.ok(count > 0);
  console.log(count, "catalogue links checked");
});

test("Feed links resolve against the catalogue", async () => {
  const render = page();
  assert.ok(feed.items.length > 0);
  for (const item of feed.items) {
    const url = new URL(item.page_url);
    const result = await render(url.search);
    assert.ok(result.html.includes(item.package));
    assert.ok(result.title.endsWith(" " + item.version + " APK — XyperOTA"));
  }
  console.log(feed.items.length, "feed links checked");
});

test("Absent and ambiguous selections do not claim a tracked release", async () => {
  const render = page();
  const proper = query(first.package, version);
  const invalid = [
    query("example.unlisted", version), query(first.package, "example.unlisted"),
    proper + "&version=other", proper + "&package=other",
    query(first.package, "   "), "?version=unknown", "",
  ];
  for (const search of invalid) {
    const result = await render(search);
    assert.match(result.html, /Version not found/);
    assert.doesNotMatch(result.html, /tracked from|download|Universal \/ China/i);
  }
});

test("Duplicate package or version rows cannot select an arbitrary release", async () => {
  const duplicate = {...first, versions:[first.versions[0], first.versions[0]]};
  for (const apps of [[first, first], [duplicate]]) {
    const result = await page(() => ({ok:true,json:async () => ({apps})}))(query(first.package,version));
    assert.match(result.html, /Version not found/);
  }
});

test("Failed reads do not generate records or poison a retry", async () => {
  for (const bad of [() => { throw Error("offline"); }, () => ({ok:false,json:async () => data}),
                    () => ({ok:true,json:async () => ({})})]) {
    let attempts = 0;
    const render = page(() => ++attempts === 1 ? bad() : {ok:true,json:async () => data});
    const search = query(first.package, version);
    assert.match((await render(search)).html, /Catalogue unavailable/);
    assert.ok((await render(search)).title.includes(version));
  }
});
