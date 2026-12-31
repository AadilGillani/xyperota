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
                value: '', innerHTML: '', events: {}, focus() {}, scrollIntoView() {}, querySelectorAll() { return []; },
                addEventListener(type, fn) { this.events[type] = fn; },
            });
        }
        return nodes.get(id);
    };
    const handlers = {};
    const location = {pathname: '/roms.html', search: '?view=all', hash: code ? '#' + code : ''};
    await vm.runInNewContext(scripts[0], {
        document: {getElementById: get}, location,
        history: {replaceState(_, __, path) {
            assert.equal(path, '/roms.html?view=all');
            location.hash = '';
        }},
        addEventListener(type, handler) { handlers[type] = handler; },
        async fetch(url) {
            assert.equal(url, 'data/roms.json');
            return {json: async () => data};
        },
    }, {timeout: 1000});
    assert.ok(get('count').textContent, 'ROM feed did not render');
    return {
        get, location,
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

const groups = new Map();
for (const r of sample.releases) {
    if (!groups.has(r.version)) groups.set(r.version, []);
    groups.get(r.version).push(r);
}

function details(version) {
    assert.match(version, /^[A-Za-z0-9.]+$/);
    return read('builds/' + version + '/index.html');
}

test('each static build lists every catalogue checksum once and copies exactly its value', () => {
    const index = JSON.parse(read('builds/index.json'));
    assert.deepEqual(Object.keys(index).sort(), [...groups.keys()].sort());
    for (const [version, rows] of groups) {
        const doc = details(version);
        const expected = rows.map(r => r.md5).filter(Boolean).sort();
        const values = [...doc.matchAll(/data-c="([a-f0-9]{32})"/g)].map(m => m[1]).sort();
        assert.deepEqual(values, expected, version);
        assert.equal((doc.match(/class="cp"/g) || []).length, expected.length, version);
        for (const value of values) assert.ok(doc.includes('>' + value + '</span>'), version);
        if (!expected.length) assert.ok(doc.includes('MD5</dt><dd>Not listed'), version);
    }
});

test('each dual-package route shows its own type, size and digest in either feed order', async () => {
    const pairs = [...groups].filter(([, rows]) => rows.length > 1);
    assert.ok(pairs.length > 0);
    for (const [version, rows] of pairs) {
        const doc = details(version);
        assert.equal(rows.length, 2);
        const ids = [...doc.matchAll(/\sid="([^"]+)"/g)].map(m => m[1]);
        assert.equal(new Set(ids).size, ids.length);
        for (const r of rows) {
            const kind = r.type.split(' ').at(-1).toLowerCase();
            assert.ok(['recovery', 'fastboot'].includes(kind));
            const anchor = '<section id="' + kind + '"';
            assert.ok(doc.includes(anchor), version + ' ' + kind);
            const part = doc.split(anchor)[1].split('</section>')[0];
            assert.ok(part.includes('>' + r.type + '<'));
            assert.ok(part.includes('>' + r.size + '<'));
            assert.ok(part.includes('>' + r.md5 + '</span>'));
            assert.ok(part.includes('data-c="' + r.md5 + '"'));
            assert.ok(!part.includes(rows.find(x => x !== r).md5));
            for (const releases of [rows, [...rows].reverse()]) {
                const web = await page({releases}, r.codename);
                const link = 'href="builds/' + version + '/index.html#' + kind + '"';
                const filtered = web.type(kind);
                assert.ok(filtered.includes(link));
                assert.ok(filtered.includes(r.md5));
                assert.ok(web.get('dev').innerHTML.includes(link));
            }
        }
    }
});

test('single formats and ambiguous same-version rows do not invent a package anchor', async () => {
    const a = row('Stable Fastboot', 'OS1.2.XYZCNXM');
    const b = row('Stable Recovery', a.version, 'India');
    for (const releases of [[a], [a, a], [a, b], [a, {...b, region: a.region, codename: 'other'}]]) {
        const web = await page({releases});
        assert.ok(web.type('all').includes('href="builds/' + a.version + '/index.html"'));
        assert.doesNotMatch(web.get('feed').innerHTML, /index\.html#/);
    }
});

test('copy controls are independent and preserve a manual fallback when clipboard access fails', async () => {
    for (const [version, rows] of groups) {
        if (rows.length < 2) continue;
        const doc = details(version);
        const code = [...doc.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1])
            .filter(s => s.includes('clipboard'));
        assert.equal(code.length, 1);
        const buttons = [...doc.matchAll(/data-c="([a-f0-9]{32})"/g)].map(m => ({
            dataset: {c: m[1]}, nextElementSibling: {},
            addEventListener(event, fn) { assert.equal(event, 'click'); this.click = fn; },
        }));
        const writes = [];
        const navigator = {clipboard: {writeText: async value => { writes.push(value); }}};
        vm.runInNewContext(code[0], {navigator, setTimeout: () => 0, document: {querySelectorAll: () => buttons}}, {timeout: 1000});
        for (const btn of buttons) {
            await btn.click();
            assert.equal(btn.nextElementSibling.textContent, 'Copied');
        }
        assert.deepEqual(writes, buttons.map(b => b.dataset.c));
        navigator.clipboard = undefined;
        await buttons[0].click();
        assert.match(buttons[0].nextElementSibling.textContent, /manually/);
        assert.equal(buttons[1].nextElementSibling.textContent, 'Copied');
        assert.equal(writes.length, 2);
    }
});

test('a phone link is exact even when another device has a similar name', async () => {
    const releases = [row('Stable', 'OS3.0.2.AAA'), row('Stable', 'OS3.0.4.BBB', 'India', 'demo_pro'),
        {...row('Beta', 'OS3.0.9.CCC', 'India', 'other'), device: 'Demo 12'}];
    const web = await page({releases}, 'demo');
    assert.equal(web.get('count').textContent, '1 release');
    assert.match(web.get('feed').innerHTML, /AAA/);
    assert.doesNotMatch(web.get('feed').innerHTML, /BBB|CCC/);
    assert.match(web.open('dem'), /No releases/);
    assert.doesNotMatch(web.get('feed').innerHTML, /builds\//);
    assert.match(web.get('dev').innerHTML, /Back to all/);
    web.type('beta');
    web.get('clr').events.click({preventDefault() {}});
    assert.equal(web.location.hash, '');
    assert.equal(web.get('q').value, '');
    assert.equal(web.get('count').textContent, '3 releases');
});

test('typing exits a device route and malformed or cleared fragments keep the feed usable', async () => {
    const releases = [row('Stable', 'OS3.1.AAA'), row('Beta', 'OS3.2.BBB', 'India', 'demo_pro')];
    const web = await page({releases}, 'demo');
    web.get('q').value = 'emo';
    web.get('q').events.input();
    assert.equal(web.location.hash, '');
    assert.equal(web.get('dev').innerHTML, '');
    assert.equal(web.get('count').textContent, '2 releases');
    for (const fragment of ['', '%E0%A4%A']) {
        web.open('demo');
        assert.equal(web.open(fragment), '');
        assert.equal(web.get('q').value, '');
        assert.equal(web.get('count').textContent, '2 releases');
    }
});

test('unlisted phones offer the catalogue until their exact release rows exist', async () => {
    let checked = 0;
    for (const folder of fs.readdirSync(path.join(__dirname, '..', 'phones'), {withFileTypes: true})) {
        if (!folder.isDirectory()) continue;
        const doc = read('phones/' + folder.name + '/index.html');
        const fn = [...doc.matchAll(/<script>([\s\S]*?)<\/script>/g)].map(m => m[1])
            .find(s => s.includes('data/roms.json'));
        if (!fn) continue;
        const code = fn.match(/const code="([a-z0-9_]+)"/)?.[1];
        if (!code) continue;
        if (!doc.includes('id="rom-history"')) {
            if (doc.includes('roms.html#' + code + '"')) {
                assert.ok(sample.releases.some(r => r.codename === code), folder.name);
            }
            continue;
        }
        checked++;
        assert.match(doc, /id="rom-history" href="\.\.\/\.\.\/roms\.html">Browse all updates<\/a>/);
        assert.ok(!doc.includes('roms.html#' + code + '"'));
        for (const state of ['empty', 'offline', 'similar', 'available']) {
            const history = {href: '../../roms.html', textContent: 'Browse all updates'};
            const status = {};
            const releases = state === 'empty' ? [] :
                [row('Stable', 'OS3.1.AAA', 'China', state === 'available' ? code : code + '_pro')];
            let reads = 0;
            vm.runInNewContext(fn, {
                document: {getElementById: id => id === 'rom-history' ? history : status},
                async fetch(url) {
                    reads++;
                    assert.equal(url, '../../data/roms.json');
                    if (state === 'offline') throw Error('offline');
                    return {ok: true, json: async () => ({releases})};
                },
            }, {timeout: 1000});
            await new Promise(done => setImmediate(done));
            assert.equal(reads, 1);
            assert.equal(history.href, '../../roms.html' + (state === 'available' ? '#' + code : ''));
            assert.equal(history.textContent, state === 'available' ? 'Update history' : 'Browse all updates');
            if (state === 'empty' || state === 'similar') assert.match(status.textContent, /No releases/);
            if (state === 'offline') assert.match(status.textContent, /load/);
        }
    }
    assert.equal(checked, 8);
});
