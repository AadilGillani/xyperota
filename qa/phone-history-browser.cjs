// Exercise deferred script loading, actual phone markup and local CSS without external requests.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {pathToFileURL} = require('node:url');
const {execFileSync} = require('node:child_process');
const read = p => fs.readFileSync(path.join(__dirname, '..', p), 'utf8');

const css = read('site.css') + '\n' + read('phones/phone.css');
const js = Buffer.from(read('phones/history.js')).toString('base64');
const body = read('phones/poco-f7-pro/index.html').split('<main>')[1].split('</main>')[0];
assert.equal((body.match(/<script\b/g) || []).length, 1);
assert.ok(body.includes('src="../history.js" data-code="zorn" defer'));
const markup = body.replace('src="../history.js"', 'src="data:text/javascript;base64,' + js + '"');

function fixture(scenario) {
    Date.now = () => Date.parse('2026-01-31');
    window.reads = 0;
    window.fetch = async url => {
        window.reads++;
        if (url !== '../../data/roms.json') throw Error('request');
        const row = (version, date, type = 'Stable') => ({
            date, type, region: 'Global', codename: 'zorn', version: 'OS4.0.' + version + '.0.XOKMIXM',
        });
        const first = row(1, '2026-01-01', 'Stable Recovery');
        const releases = {
            valid: [first, row(2, '2026-01-11'), row(3, '2026-01-31')],
            duplicate: [first, row(1, '2026-01-01', 'Stable Fastboot'), row(2, '2026-01-08', 'Stable Beta')],
            missing: [{...first, codename: 'zorn_pro'}],
        }[scenario];
        return {ok: true, json: async () => ({releases})};
    };
}

async function check(template) {
    const frame = document.querySelector('iframe');
    const cases = {valid: '15 Feb 2026', duplicate: 'too little', missing: 'No releases'};
    let passed = 0;
    for (const width of [360, 1280]) {
        frame.width = width;
        for (const [scenario, expected] of Object.entries(cases)) {
            await new Promise(resolve => {
                frame.onload = resolve;
                frame.srcdoc = template.replace('SCENARIO', scenario);
            });
            const doc = frame.contentDocument;
            const label = doc.querySelector('#nb');
            const target = doc.querySelector('#rom-history').getAttribute('href');
            if (frame.contentWindow.reads !== 1 || !label.innerText.includes(expected) ||
                target !== '../../roms.html' + (scenario === 'missing' ? '' : '#zorn') ||
                !label.clientWidth || label.scrollWidth > label.clientWidth + 1 ||
                doc.querySelector('.nx').scrollWidth > doc.querySelector('.nx').clientWidth + 1) {
                throw Error(scenario + ' at ' + width);
            }
            passed++;
        }
    }
    return passed;
}

const tmp = fs.mkdtempSync(path.join(os.tmpdir(), 'phone-history-'));
try {
    const file = path.join(tmp, 'check.html');
    const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; frame-src \'self\' about:; style-src \'unsafe-inline\'; script-src \'unsafe-inline\' data:">';
    const template = '<!doctype html><meta charset="utf-8"><style>' + css +
        '</style><body><script>(' + fixture.toString() + ')("SCENARIO")</script><main>' + markup + '</main>';
    const script = '(' + check.toString() + ')(' + JSON.stringify(template).replaceAll('<', '\\u003c') + ')' +
        '.then(n => document.body.dataset.passed = n).catch(e => document.body.dataset.failed = e.message)';
    fs.writeFileSync(file, '<!doctype html>' + policy +
        '<body><iframe height="820" style="border:0"></iframe><script>' + script + '</script>');
    const result = execFileSync(process.env.CHROME_BIN || 'google-chrome', [
        '--headless', '--disable-gpu', '--disable-background-networking', '--no-first-run',
        '--disable-component-update', '--disable-sync', '--user-data-dir=' + path.join(tmp, 'profile'),
        '--virtual-time-budget=10000', '--dump-dom', pathToFileURL(file).href,
    ], {encoding: 'utf8', timeout: 45000, maxBuffer: 2 * 1024 * 1024});
    const tag = result.match(/<body[^>]*>/)?.[0];
    assert.ok(tag?.includes('data-passed="6"'), 'Phone checks incomplete ' + tag);
    console.log('6 phone history checks passed at 360px and 1280px with synthetic data');
} finally {
    fs.rmSync(tmp, {recursive: true, force: true});
}
