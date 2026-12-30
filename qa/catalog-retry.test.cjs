// The same directory, app and version entry points used by the pages. No network.
const {test} = require("node:test");
const assert = require("node:assert/strict");
const fs = require("node:fs");
const path = require("node:path");
const vm = require("node:vm");
const read = p => fs.readFileSync(path.join(__dirname, "..", p), "utf8");
const script = read("system-apps/system-apps.js");
const data = JSON.parse(read("data/system-apps.json"));
const app = data.apps.find(a => a.versions.some(v => v.download_status === "pending_own_server"));
const version = app.versions.find(v => v.download_status === "pending_own_server").version;
const search = "?" + new URLSearchParams({package:app.package, version, region:"all"});
const success = json => ({ok:true, json:async () => json});
const views = ["list","appPage","versionPage"];

function fixture(view, responses) {
  let calls = 0;
  const ids = ["app","copy","sa-latest","sa-versions","sa-guide","sa-seg","count","grid","q","cat",
               "sort","updated","region-seg","sa-retry"];
  const nodes = Object.fromEntries(ids.map(k => [k, {
    innerHTML:"", textContent:"", value:"", listeners:[], querySelectorAll:()=>[],
    insertAdjacentHTML(_, value) { this.innerHTML += value; },
    addEventListener(type, fn) { this.listeners.push([type,fn]); }
  }]));
  const page = {list:"index",appPage:"app",versionPage:"version"}[view];
  const html = read("system-apps/"+page+".html");
  assert.ok(html.includes('src="system-apps.js"'));
  assert.ok(html.includes('DOMContentLoaded",()=>SA.' + view + '()'));
  const required = view==="list" ? ["grid","q","cat","sort","count","region-seg","updated"] : ["app"];
  for(const id of required) assert.ok(html.includes('id="'+id+'"'));
  const target = view === "list" ? nodes.grid : nodes.app;
  target.innerHTML = "<p>Loading…</p>";
  const document = {title:"System apps", getElementById:k=>nodes[k]};
  const requests = [];
  const api = vm.runInNewContext(script+"\nSA", {
    document,window:{},location:{search},URLSearchParams,
    AbortSignal:{timeout:ms=>({limit:ms})},
    fetch:async (url, options)=>{
      const n = calls++;
      requests.push({url,options});
      return responses[n]();
    },
  }, {timeout:1000, codeGeneration:{strings:false, wasm:false}});
  return {render:api[view], target, nodes, requests};
}

function unavailable(f) {
  assert.match(f.target.innerHTML,/Catalogue unavailable/);
  assert.match(f.target.innerHTML,/role="alert"/);
  assert.match(f.target.innerHTML,/id="sa-retry"/);
  assert.doesNotMatch(f.target.innerHTML,/ install|download rel=|Loading|internal error|example.invalid/i);
  assert.equal(typeof f.nodes["sa-retry"].onclick,"function");
}

function recovered(f,view) {
  assert.doesNotMatch(f.target.innerHTML,/Catalogue unavailable|Loading|sa-retry| download rel=/);
  if(view==="list") {
    assert.ok(f.target.innerHTML.includes(app.package));
    assert.equal(f.nodes.count.textContent,data.apps.length+" system apps");
    for (const id of ["q","cat","sort"]) assert.equal(f.nodes[id].listeners.length,1);
  } else {
    assert.ok(f.target.innerHTML.includes(app.package));
    if(view==="versionPage") assert.ok(f.target.innerHTML.includes(version));
    else assert.ok(f.nodes["sa-versions"].innerHTML.includes(version));
  }
}

for (const view of views) {
  test(view+" recovers from an offline, HTTP, JSON or invalid catalogue response",async()=>{
    const failures = [
      ()=>{throw Error("internal error https://example.invalid");}, ()=>({ok:false}),
      ()=>({ok:true,json:async()=>{throw SyntaxError("bad JSON");}}),
      ()=>success({}), ()=>success({apps:[null]}), ()=>success({apps:[{...app,versions:[null]}]}),
      ()=>success({apps:[{...app,versions:[{version,changelog:"invalid"}]}]}),
    ];
    for(const bad of failures) {
      const f=fixture(view,[bad,()=>success(data)]);
      await f.render();
      unavailable(f);
      await f.nodes["sa-retry"].onclick();
      recovered(f,view);
      assert.equal(f.requests.length,2);
      assert.ok(f.requests.every(r=>r.url==="../data/system-apps.json" && r.options.signal.limit===15000 && r.options.cache==="no-cache"));
    }
  });
  test(view+" coalesces repeated clicks during a retry",async()=>{
    let release;
    const next = new Promise(resolve=>{release=resolve;});
    const f=fixture(view,[()=>({ok:false}),()=>next]);
    await f.render();
    unavailable(f);
    const retry = f.nodes["sa-retry"].onclick;
    const result=retry();
    assert.equal(f.nodes["sa-retry"].disabled,true);
    await retry();
    assert.equal(f.requests.length,2);
    release(success(data));
    await result;
    recovered(f,view);
  });
}

test("Search and category filters still work after a failed directory request",async()=>{
  const f=fixture("list",[()=>({ok:false}),()=>success(data)]);
  await f.render();
  unavailable(f);
  f.nodes.q.value=app.package;
  await f.nodes["sa-retry"].onclick();
  assert.ok(f.nodes.grid.innerHTML.includes(app.package));
  f.nodes.q.value="no-such-package-here";
  f.nodes.q.listeners[0][1]();
  assert.match(f.nodes.grid.innerHTML,/No system app matches/);
  f.nodes.q.value="";
  f.nodes.cat.value=app.category;
  f.nodes.cat.listeners[0][1]();
  const expected=data.apps.filter(a=>a.category===app.category).length;
  assert.equal(f.nodes.count.textContent,expected+" system apps");
  assert.equal(f.requests.length,2);
});
