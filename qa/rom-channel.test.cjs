// Run with node --test qa/rom-channel.test.cjs. No network or DOM library required.
const assert = require('node:assert/strict');
const fs = require('node:fs');
const path = require('node:path');
const test = require('node:test');
const vm = require('node:vm');

const read = file => fs.readFileSync(path.join(__dirname, '..', file), 'utf8');
const html = read('roms.html');
const scripts = [...html.matchAll(/<script>([\s\S]*?)<\/script>/g)]
    .map(m => m[1]).filter(s => s.includes('data/roms.json'));
assert.equal(scripts.length, 1);
const sample = JSON.parse(read('data/roms.json'));

async function page(data, code = '') {
    const nodes = new Map();
    const get = id => {
        if (!nodes.has(id)) {
            nodes.set(id, {
                value: '', innerHTML: '', events: {}, scrollIntoView() {}, querySelectorAll() { return []; },
                addEventListener(type, fn) { this.events[type] = fn; },
            });
        }
        return nodes.get(id);
    };
    const handlers = {};
    const location = {hash: code ? '#' + code : ''};
    await vm.runInNewContext(scripts[0], {
        document: {getElementById: get}, location,
        addEventListener(type, handler) { handlers[type] = handler; },
        async fetch(url) {
            assert.equal(url, 'data/roms.json');
            return {json: async () => data};
        },
    }, {timeout: 1000});
    assert.ok(get('count').textContent, 'ROM feed did not render');
    return {
        get,
        type(v) {
            const button = {dataset: {v}};
            get('kind').events.click({target: {closest: () => button}});
            return get('feed').innerHTML;
        },
        open(code) {
            location.hash = '#' + code;
            handlers.hashchange();
            return get('dev').innerHTML;
        },
    };
}

const row = (type, version, region = 'China', codename = 'demo') =>
    ({type, version, region, codename, device: 'Sample'});

test('Stable Beta stays in Beta and keeps its package format', async () => {
    const web = await page({releases: [
        row('Stable Beta Recovery', 'OS3.0.2.XYZCNXM'),
        row('Stable Fastboot', 'OS3.0.1.XYZCNXM'),
        row('Unstable', 'OS3.0.5.XYZCNXM'),
    ]});
    const stable = web.type('stable');
    assert.match(stable, /Stable Fastboot/);
    assert.doesNotMatch(stable, /Beta|Unstable/);
    for (const filter of ['beta', 'recovery']) {
        const filtered = web.type(filter);
        assert.match(filtered, /Stable Beta Recovery/);
        assert.doesNotMatch(filtered, /Fastboot/);
    }
    assert.doesNotMatch(web.type('fastboot'), /Beta/);
});

test('bundled feed partitions by channel and keeps package formats', async () => {
    const web = await page(sample);
    const counts = {};
    for (const filter of ['stable', 'beta', 'recovery', 'fastboot', 'all']) {
        web.type(filter);
        counts[filter] = parseInt(web.get('count').textContent, 10);
    }
    const types = sample.releases.map(r => (r.type || '').toLowerCase());
    assert.equal(counts.all, types.length);
    assert.equal(counts.stable, types.filter(t => /^stable(?: |$)/.test(t) && !t.includes('beta')).length);
    for (const key of ['beta', 'recovery', 'fastboot']) {
        assert.equal(counts[key], types.filter(t => t.includes(key)).length);
    }
    if (sample.seed) assert.match(web.get('src').innerHTML, /Sample data/);
});

test('device pages preserve links without forecasting a stable release', async () => {
    const web = await page(sample);
    for (const code of new Set(sample.releases.map(r => r.codename).filter(Boolean))) {
        const text = web.open(code);
        assert.match(text, /All builds by version/);
        assert.match(text, /href="builds\//);
        assert.doesNotMatch(text, /Coming next|likely on the way/i);
    }
    assert.match(web.open('unknown'), /No releases/);
});

test('require a comparable, explicitly stable build on the same device and region', async () => {
    const beta = row('Stable Beta Recovery', 'OS3.0.10.XYZCNXM');
    const solo = await page({releases: [beta]}, 'demo');
    assert.doesNotMatch(solo.get('dev').innerHTML, /Coming next|higher version|likely on the way/i);
    for (const other of [
        row('Stable', 'OS3.0.9.XYZCNXM', 'India'), row('Stable', 'OS3.0.9.XYZCNXM', 'China', 'other'),
        row('Preview', 'OS3.0.9.XYZCNXM'), row('Stable', 'V2.0.9.XYZCNXM'),
        row('Stable', 'OS3.0.9.ABCCNXM'), row('Stable', 'unknown'),
        row('Stable', 'OS3.0.10.XYZCNXM'), row('Stable', 'OS3.0.11.XYZCNXM'),
    ]) {
        const web = await page({releases: [beta, other]}, 'demo');
        const detail = web.get('dev').innerHTML;
        assert.match(detail, /OS3\.0\.10\.XYZCNXM/);
        assert.doesNotMatch(detail, /Coming next|higher version|likely on the way/i);
    }
});

test('compare versions numerically and include both sides without predicting an update', async () => {
    const stable = row('Stable Fastboot', 'OS3.0.9.XYZCNXM');
    const beta = row('Stable Beta', 'OS3.0.10.XYZCNXM');
    const older = row('Stable', 'OS3.0.2.XYZCNXM');
    for (const releases of [[stable, beta, older], [older, beta, stable]]) {
        const web = await page({releases}, 'demo');
        const detail = web.get('dev').innerHTML;
        assert.match(detail, /higher version/i);
        const pair = detail.split(/higher version/i)[1].split('All builds by version')[0];
        assert.match(pair, /OS3\.0\.9\.XYZCNXM/);
        assert.match(pair, /OS3\.0\.10\.XYZCNXM/);
        assert.doesNotMatch(pair, /OS3\.0\.2\.XYZCNXM/);
        assert.doesNotMatch(detail, /Coming next|likely on the way/i);
    }
});
