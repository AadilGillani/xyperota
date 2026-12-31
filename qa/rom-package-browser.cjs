// Offline smoke test for the static package panels. Use an installed Google Chrome.
// Inline only repository CSS and the panel's copy handler. No external resources.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const {execFileSync} = require('node:child_process');
const read = p => fs.readFileSync(path.join(__dirname, '..', p), 'utf8');

const rows = JSON.parse(read('data/roms.json')).releases;
const builds = {};
for (const row of rows) {
    assert.match(row.version, /^[A-Z0-9.]+$/);
    (builds[row.version] ??= []).push(row);
}
const pairs = Object.entries(builds).filter(([, list]) => list.length > 1);
assert.ok(pairs.length > 0);
const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; frame-src \'self\' about:; style-src \'unsafe-inline\'; script-src \'unsafe-inline\'">';
const css = read('site.css') + '\n' + read('builds/build.css');
const cases = pairs.map(([version, entries]) => {
    const page = read('builds/' + version + '/index.html');
    const body = page.split('<body>')[1].split('</body>')[0];
    assert.equal((body.match(/<script>/g) || []).length, 1);
    assert.ok(body.includes('navigator.clipboard'));
    const source = '<!doctype html><meta charset="utf-8">' + policy + '<style>' + css + '</style><body>' + body;
    return {version, entries, source};
});

async function check(cases) {
    const frame = document.querySelector('iframe');
    let count = 0;
    for (const width of [360, 1280]) {
        frame.width = width;
        for (const {version, entries, source} of cases) {
            await new Promise(resolve => {
                frame.onload = resolve;
                frame.srcdoc = source;
            });
            const doc = frame.contentDocument, win = frame.contentWindow;
            const expect = (ok, action) => {
                if (!ok) throw new Error(version + ' width ' + width + ' failed ' + action);
            };
            expect(win.innerWidth === width, 'viewport');
            const fits = () => doc.documentElement.scrollWidth <= doc.documentElement.clientWidth;
            expect(fits(), 'initial layout');
            for (const row of entries) {
                const key = row.type.split(' ').at(-1).toLowerCase();
                const panel = doc.getElementById(key);
                expect(panel && panel.clientWidth > 0 && panel.innerText.includes(row.size), key + ' panel');
                expect(panel.innerText.includes(row.md5), key + ' value');
                const button = panel.querySelector('button'), status = panel.querySelector('[role=status]');
                expect(button.clientHeight >= 44, 'touch target');
                const writes = [];
                const mock = {writeText: async value => { writes.push(value); }};
                Object.defineProperty(win.navigator, 'clipboard', {configurable: true, value: mock});
                button.click();
                await new Promise(resolve => setTimeout(resolve, 0));
                expect(writes.length === 1 && writes[0] === row.md5 && status.innerText === 'Copied', 'copy');
                Object.defineProperty(win.navigator, 'clipboard', {configurable: true, value: undefined});
                button.click();
                expect(status.innerText.includes('manually') && writes.length === 1, 'manual fallback');
                expect(fits(), 'fallback layout');
                count++;
            }
        }
    }
    return count;
}

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'package-render-'));
try {
    const test = path.join(tmp, 'check.html');
    const payload = JSON.stringify(cases).replaceAll('<', '\\u003c');
    const script = '(' + check.toString() + ')(' + payload + ')' +
        '.then(n => document.body.dataset.passed = n).catch(e => document.body.dataset.failed = e.message)';
    fs.writeFileSync(test, '<!doctype html>' + policy +
        '<body><iframe height="820" style="border:0"></iframe><script>' + script + '</script>');
    const result = execFileSync(process.env.CHROME_BIN || 'google-chrome', [
        '--headless', '--disable-gpu', '--no-first-run', '--disable-background-networking',
        '--disable-component-update', '--disable-sync', '--user-data-dir=' + path.join(tmp, 'profile'),
        '--virtual-time-budget=10000', '--dump-dom', pathToFileURL(test).href,
    ], {encoding: 'utf8', timeout: 45000, maxBuffer: 4 * 1024 * 1024});
    const expected = 2 * pairs.reduce((count, [, entries]) => count + entries.length, 0);
    const body = result.match(/<body[^>]*>/)?.[0];
    assert.ok(body?.includes('data-passed="' + expected + '"'), 'Browser test incomplete: ' + body);
    console.log(expected + ' package checks passed at 360px and 1280px with simulated clipboard and fallback');
} finally {
    fs.rmSync(tmp, {recursive: true, force: true});
}
