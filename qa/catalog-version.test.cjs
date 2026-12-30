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

function detailPages(apps) {
  const ids = ["app","copy","sa-latest","sa-versions","sa-guide","sa-seg"];
  const dom = Object.fromEntries(ids.map(id=>[id,{innerHTML:"",querySelectorAll:()=>[]}]));
  const document = {getElementById:id=>dom[id],title:""};
  const location = {};
  const api = vm.runInNewContext(source + "\nSA", {
    window:{}, document, location, URLSearchParams,
    fetch:async url=>{
      assert.equal(url,"../data/system-apps.json");
      return {ok:true,json:async()=>({apps})};
    },
  }, {timeout:1000,codeGeneration:{strings:false,wasm:false}});
  return async (versionPage, search) => {
    for (const node of Object.values(dom)) node.innerHTML = "";
    location.search = search;
    if(versionPage) await api.versionPage();
    else await api.appPage();
    return Object.values(dom).map(node=>node.innerHTML).join("\n");
  };
}

const pkg = "example.catalog";
const own = "https://xyperota.app/system-apps/download/example.catalog/1.0.apk";
const readyRow = {version:"1.0",region:"Global",download_status:"verified",
  download_url:own,own_download_url:own,sha256:"01".repeat(32)};
const appWith = (...versions)=>({name:"Example app",package:pkg,versions});
const noDownload = html=>assert.doesNotMatch(html,/ download rel=|How to install|href="#"|>Download<|Download APK/);

test("Pending catalogue rows have no download or install prompt",async()=>{
  const render = detailPages(data.apps);
  let pending = 0, allPending = 0;
  for (const a of data.apps) {
    for(const v of a.versions) if(v.download_status==="pending_own_server"){
      const html = await render(true,query(a.package,v.version));
      assert.match(html,/Version tracked[.] APK unavailable/);
      noDownload(html);
      pending++;
    }
    if(a.versions.every(v=>v.download_status==="pending_own_server")){
      noDownload(await render(false,"?package="+encodeURIComponent(a.package)));
      allPending++;
    }
  }
  console.log(pending,"pending version screens and",allPending,"app screens checked");
});

test("A synthetic eligible record shows its exact link and instructions on both pages",async()=>{
  const render = detailPages([appWith(readyRow)]);
  for(const page of [false,true]){
    const html = await render(page, query(pkg,readyRow.version));
    assert.ok(html.includes('href="'+own+'" download rel="noopener"'));
    assert.match(html,/How to install/);
    if(page) assert.ok(html.includes(readyRow.sha256));
  }
});

test("The planned path alone, wrong path, foreign source or incomplete evidence stays unavailable",async()=>{
  const changes = [
    {download_url:null}, {own_download_url:null}, {download_status:null},
    {download_status:"pending_own_server"}, {sha256:null}, {sha256:"ab"}, {sha256:"0".repeat(64)},
    {sha256:require("node:crypto").createHash("sha256").digest("hex").toUpperCase()},
    {sha256:"z".repeat(64)}, {own_download_url:own+"?mirror"},
    ...["https://example.invalid/app.apk",own+"?other",own+"#anchor",own.replace("1.0","1.1"),
        own.replace("https:", "http:"),own.replace(pkg,"example.other")].map(url=>({download_url:url,own_download_url:url})),
  ];
  for(const change of changes){
    const render = detailPages([appWith({...readyRow,...change})]);
    for(const page of [true,false]){
      const html = await render(page,query(pkg,readyRow.version));
      assert.match(html,/APK unavailable/);
      noDownload(html);
    }
  }
});

test("Duplicate app or version evidence and ambiguous selection suppress the link",async()=>{
  const app = appWith(readyRow);
  for(const apps of [[app,app],[appWith(readyRow,readyRow)]]){
    const render = detailPages(apps);
    for(const page of [true,false]) noDownload(await render(page,query(pkg,readyRow.version)));
  }
  const render = detailPages([app]);
  noDownload(await render(false,"?package="+pkg+"&package="+pkg));
});

test("A pending regional selection does not inherit installation instructions",async()=>{
  const pending = {version:"2.0",region:"China",download_status:"pending_own_server"};
  const render = detailPages([appWith(readyRow,pending)]);
  assert.match(await render(false,"?package="+pkg+"&region=global"),/How to install/);
  noDownload(await render(false,"?package="+pkg+"&region=china"));
});
