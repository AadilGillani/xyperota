/** Exercise the unmodified artifact as a local document at three widths on the offline QA runner. */
'use strict';
const assert = require('node:assert/strict');
const {execFileSync} = require('node:child_process');
const {readFileSync,writeFileSync,mkdtempSync,rmSync} = require('node:fs');
const {tmpdir} = require('node:os');
const {join} = require('node:path');
const {pathToFileURL} = require('node:url');
const html = readFileSync('XyperOTA-Offline-Check.html','utf8');
const archive = JSON.parse(readFileSync('scripts/archived_apks.json')).files;
const digest = kind => Object.keys(archive).find(h=>archive[h].kind===kind);
const cases = [
    ['b09d13fc564d5f2bb311e69bf972473eab57c48be495228661344c2369afc5d1', 'Batch 1 · PR #18 upload'],
    [digest('unsigned'), 'Unsigned test APK'],
    [digest('sandbox'), 'Separate debug sandbox'],
    ['0'.repeat(64), 'No matching file in this snapshot'],
];
function exercise(frame, cases) {
    const doc = frame.contentDocument;
    const get = id => doc.getElementById(id);
    function check(value, why) { if (!value) throw new Error(why); }
    function fits() {
        // innerWidth includes the vertical scrollbar. Check layout against the usable width.
        const expected = Number(frame.width);
        const actual = frame.contentWindow.innerWidth;
        const usable = doc.documentElement.clientWidth;
        const content = doc.documentElement.scrollWidth;
        check(actual === expected && usable > 0 && usable <= actual, 'Viewport '+actual+', usable '+usable+', expected '+expected);
        check(content <= usable,'Horizontal overflow '+content+' > '+usable);
    }
    fits();
    get('hash-tab').click();
    check(!get('paste').hidden && get('local').hidden,'Hash mode');
    for (const [hash,title] of cases) {
        get('digest').value=hash;
        get('lookup').click();
        check(!get('result').hidden && get('title').textContent===title,'Lookup result');
        check(get('hash').textContent===hash,'Digest');
        fits();
        get('clear').click();
        check(get('result').hidden && !get('digest').value,'Clear');
    }
    get('file-tab').click();
    check(get('paste').hidden && !get('local').hidden,'File mode');
    for (const detail of doc.querySelectorAll('details')) detail.open=true;
    fits();
    check(!frame.contentWindow.performance.getEntriesByType('resource').length,'External load');
}
const temp=mkdtempSync(join(tmpdir(),'xyperota-ui-'));
try {
    for (const width of [320,390,1024]) {
        const test = join(temp, 'check-'+width+'.html');
        // The iframe receives the exact document, including its inline-script hash and restrictive CSP.
        const embedded = JSON.stringify(html).replaceAll('<','\\u003c');
        const wrapper = '<!doctype html><meta charset="utf-8"><body><main>WAITING</main><script>'+
            'const frame=document.createElement("iframe");frame.width='+width+';frame.height=800;'+
            'frame.onload=()=>setTimeout(()=>{try{('+exercise.toString()+')(frame,'+JSON.stringify(cases)+');'+
            'document.querySelector("main").textContent="OK"}catch(e){document.querySelector("main").textContent="FAIL "+e.message}},50);'+
            'frame.srcdoc='+embedded+';document.body.append(frame)</script>';
        writeFileSync(test,wrapper);
        const rendered = execFileSync('google-chrome',[
            '--headless','--disable-gpu','--no-first-run','--disable-background-networking',
            '--disable-component-update','--disable-sync','--user-data-dir='+join(temp,'profile-'+width),
            '--virtual-time-budget=5000','--dump-dom',pathToFileURL(test).href,
        ],{encoding:'utf8',timeout:35000,stdio:['ignore','pipe','pipe']});
        assert.equal(rendered.match(/<main>([^<]*)<\/main>/)?.[1], 'OK', 'Rendered check at '+width+'px: '+rendered.match(/<main>([^<]*)<\/main>/)?.[1]);
        console.log(width+'px: file/hash controls, 4 lookups, clear and overflow checks passed.');
    }
} finally {
    rmSync(temp,{recursive:true,force:true});
}
