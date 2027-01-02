/** Offline tests for the generated page. No APK download, network, signing or install. */
'use strict';
const assert = require('node:assert/strict');
const {createHash, webcrypto} = require('node:crypto');
const {readFileSync} = require('node:fs');
const vm = require('node:vm');
const html = readFileSync('XyperOTA-Offline-Check.html','utf8');
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)];
assert.equal(scripts.length, 1);
const script = scripts[0][1];
const pin = createHash('sha256').update(script).digest('base64');
assert.ok(html.includes("script-src 'sha256-" + pin + "'"));
assert.ok(html.includes("connect-src 'none'"));
assert.doesNotMatch(html, /\b(?:fetch|XMLHttpRequest|sendBeacon|WebSocket|localStorage|sessionStorage|indexedDB|innerHTML|eval)\b|\s(?:src|href|action)=/i);
const actions = JSON.parse(readFileSync('scripts/v15_downloads.json'));
const archive = JSON.parse(readFileSync('scripts/archived_apks.json')).files;
const keys = new Set([...Object.keys(actions), ...Object.keys(archive)]);
const field = () => ({
  dataset: {}, hidden: false, value: '', textContent: '', children: [],
  setAttribute(){}, focus(){}, scrollIntoView(){},
  replaceChildren(){ this.children = []; },
  append(...items){ this.children.push(...items); }
});
function page(crypto = webcrypto) {
  const elements = new Map([...html.matchAll(/\bid="([^"]+)"/g)].map(m => [m[1], field()]));
  const get = key => { assert.ok(elements.has(key), key); return elements.get(key); };
  const context = vm.createContext({
    crypto, Blob, document: {getElementById:get, createElement:field, addEventListener(){}},
    window: {addEventListener(){}}
  });
  vm.runInContext(script,context);
  const lookup = hash => { get('digest').value = hash; get('lookup').onclick(); };
  const facts = () => get('facts').children.map(c => c.textContent).join(' ');
  return {context,get,lookup,facts};
}
async function test() {
  const {context,get,lookup,facts} = page();
  assert.equal(keys.size,112);
  assert.equal(vm.runInContext('Object.keys(index).length',context),keys.size);
  for (const hash of keys) {
    lookup(hash.toUpperCase());
    assert.equal(get('hash').textContent,hash);
    assert.equal(get('status').textContent,'Recorded hash match');
    const evidence = actions[hash], listing = archive[hash];
    assert.ok(facts().includes((evidence || listing).bytes.toLocaleString('en-US')));
    if (listing) {
      const copies = listing.assets.length;
      assert.ok(facts().includes(copies === 1 ? '1 matching listing' : copies+' listings share'));
      if (listing.kind === 'unsigned') assert.match(get('reason').textContent,/Do not install/);
      if (listing.kind === 'sandbox') assert.match(get('reason').textContent,/cannot update/);
    }
    if (evidence) {
      for (const source of evidence.sources) assert.ok(facts().includes(String(source.run)));
      if (evidence.edition === 'ZIP') assert.match(get('title').textContent,/ZIP archive/);
      else assert.ok(facts().includes('code '+evidence.code));
      if (evidence.evidence === 'upload log') assert.ok(facts().includes('Source only'));
    } else assert.ok(facts().includes('Release metadata only'));
    context.show(hash, {name:'renamed.apk',size:(evidence || listing).bytes+1});
    assert.equal(get('status').textContent,'Stop');
    get('clear').onclick();
    assert.equal(get('hash').textContent,'');
    assert.equal(get('facts').children.length,0);
  }
  const similar = Object.entries(actions).filter(([,r]) => (r.bytes/1e6).toFixed(2)==='78.07');
  assert.equal(similar.length,3);
  assert.equal(new Set(similar.map(([h])=>{lookup(h);return get('title').textContent;})).size,3);
  for (const hash of ['', '0'.repeat(63), '0'.repeat(65), 'g'.repeat(64)]) {
    lookup(hash);
    assert.equal(get('result').hidden,true);
    assert.equal(get('notice').dataset.error,'yes');
  }
  const cert = Object.values(actions).find(t=>t.certificate_sha256).certificate_sha256;
  lookup(cert);
  assert.match(get('title').textContent,/certificate fingerprint/);
  lookup('0'.repeat(64));
  assert.equal(get('status').textContent,'Unknown');
  const bytes = Buffer.alloc(78068209, 9);
  const file = new Blob([bytes]);
  file.name = 'app-full-debug (1).apk';
  await context.inspect([file]);
  assert.equal(get('hash').textContent,createHash('sha256').update(bytes).digest('hex'));
  assert.equal(get('status').textContent,'Unknown');
  await context.inspect([file,file]);
  assert.match(get('notice').textContent,/one local file/);
  await context.inspect([{size:0}]);
  assert.match(get('notice').textContent,/empty/);
  await context.inspect([{size:101*1024*1024}]);
  assert.match(get('notice').textContent,/100 MiB/);
  await context.inspect([{size:10,arrayBuffer:async()=>new ArrayBuffer(2)}]);
  assert.match(get('notice').textContent,/entire file/);
  let finish;
  const pending = context.inspect([{size:3,arrayBuffer:()=>new Promise(r=>{finish=r;})}]);
  get('hash-tab').onclick();
  lookup(similar[0][0]);
  finish(new ArrayBuffer(3));
  await pending;
  assert.equal(get('hash').textContent, similar[0][0]);
  const limited = page(null);
  await limited.context.inspect([file]);
  assert.match(limited.get('notice').textContent,/Paste SHA-256/);
  limited.lookup(similar[1][0]);
  assert.equal(limited.get('status').textContent,'Recorded hash match');
  console.log('112 hash lookups and 112 size conflicts passed. Three similar builds, a synthetic 78 MB file, stale reads and manual fallback checked.');
}
test().catch(err=>{console.error(err);process.exitCode=1;});
