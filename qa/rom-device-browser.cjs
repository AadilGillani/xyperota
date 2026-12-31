// Exercise the real ROM page script in Chrome. No CDN, tracker or HTTP server.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const {execFileSync} = require('node:child_process');
const read = p => fs.readFileSync(path.join(__dirname, '..', p), 'utf8');
const page = read('roms.html');
const body = page.split('<main>')[1].split('</body>')[0];
assert.equal((body.match(/<script>/g) || []).length, 1);
assert.doesNotMatch(body, /<script[^>]+src=/);
const css = read('site.css') + '\n' + page.split('<style>')[1].split('</style>')[0];

function fixture() {
    const row = (codename, version, type) => ({codename, version, type, region: 'China', device: codename});
    window.fetch = async url => {
        if (url !== 'data/roms.json') throw Error('unexpected request');
        return {ok: true, json: async () => ({seed: true, releases: [
            row('demo', 'OS1.0.1.ABC', 'Stable Recovery'),
            row('demo_pro', 'OS2.0.1.XYZ', 'Beta Fastboot'),
        ]})};
    };
}

function exercise() {
    const get = selector => document.querySelector(selector);
    const expect = (ok, id) => { if (!ok) throw Error(id); };
    const count = n => document.querySelectorAll('#feed details.rel').length === n;
    const open = code => {
        history.replaceState(null, '', '#' + code);
        window.dispatchEvent(new HashChangeEvent('hashchange'));
    };
    try {
        expect(count(1) && !get('#feed').innerText.includes('demo_pro'), 'exact device');
        get('#kind [data-v="beta"]').click();
        expect(count(0), 'filter');
        open('dem');
        expect(count(0) && get('#dev').innerText.includes('No releases'), 'unknown device');
        get('#clr').click();
        expect(!location.hash && count(2) && get('#q') === document.activeElement, 'return to all');
        expect(get('#kind [data-v="all"]').getAttribute('aria-pressed') === 'true', 'reset filter');
        open('demo');
        get('#q').value = 'emo';
        get('#q').dispatchEvent(new Event('input'));
        expect(!location.hash && count(2) && !get('#dev').textContent, 'search');
        open('%E0%A4%A');
        expect(count(2) && get('#q').value === '', 'bad fragment');
        document.body.dataset.result = 'passed';
    } catch (e) {
        document.body.dataset.result = e.message;
    }
}

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'device-render-'));
try {
    const file = path.join(tmp, 'roms.html');
    const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; style-src \'unsafe-inline\'; script-src \'unsafe-inline\'">';
    fs.writeFileSync(file, '<!doctype html><meta charset="utf-8">' + policy +
        '<style>' + css + '</style><body><script>(' + fixture.toString() + ')()</script><main>' + body +
        '<script>addEventListener("load",' + exercise.toString() + ')</script>');
    for (const width of [360, 1280]) {
        const result = execFileSync(process.env.CHROME_BIN || 'google-chrome', [
            '--headless', '--disable-gpu', '--no-first-run', '--disable-background-networking',
            '--disable-component-update', '--disable-sync', '--user-data-dir=' + path.join(tmp, 'profile'),
            '--window-size=' + width + ',820', '--virtual-time-budget=3500', '--dump-dom',
            pathToFileURL(file).href + '#demo',
        ], {encoding: 'utf8', timeout: 45000, maxBuffer: 2 * 1024 * 1024});
        const tag = result.match(/<body[^>]*>/)?.[0];
        assert.ok(tag?.includes('data-result="passed"'), 'Device navigation ' + width + ' ' + tag);
        console.log('Seven device navigation checks passed at requested width ' + width);
    }
} finally {
    fs.rmSync(tmp, {recursive: true, force: true});
}
