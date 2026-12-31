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

const historyScript = read('phones/history.js');
const phoneRoutes = JSON.parse(read('phones/index.json'));
const release = (date, version, changes) => ({
    ...row('Stable', 'OS4.0.' + version + '.0.XOKMIXM', 'Global', 'zorn'), date, ...changes,
});

async function phone(data, code = 'zorn', today = '2026-01-31', failure = '') {
    const link = {href: '../../roms.html', textContent: 'Browse all updates'};
    const status = {};
    let reads = 0;
    const requests = [];
    const fixed = Date.parse(today);
    await vm.runInNewContext(historyScript, {
        Date: class extends Date { static now() { return fixed; } },
        document: {currentScript: {dataset: {code}}, getElementById(id) {
            assert.ok(['nb', 'rom-history'].includes(id));
            return id === 'nb' ? status : link;
        }},
        async fetch(url) {
            reads++;
            requests.push(url);
            if (failure === 'offline') throw Error('offline');
            return {ok: failure !== 'http', json: async () => data};
        },
    }, {timeout: 1000});
    assert.equal(reads, 1);
    assert.deepEqual(requests, ['../../data/roms.json']);
    return {link, text: status.textContent};
}

test('the 22 phone cards use reviewed device codes and avoid inferred patch dates', async () => {
    const pages = new Set(Object.values(phoneRoutes));
    assert.equal(pages.size, 22);
    let unlisted = 0, listed = 0, unnamed = 0;
    for (const dir of pages) {
        const doc = read(dir + 'index.html');
        assert.match(doc, /next patch date is unknown/);
        assert.doesNotMatch(doc, /due now|follows the estimate|data\/roms\.json|Working it out/);
        const code = doc.match(/<script src="\.\.\/history\.js" data-code="([a-z0-9_]+)" defer><\/script>/)?.[1];
        if (!code) {
            unnamed++;
            assert.match(doc, /need a confirmed codename/);
            assert.ok(!doc.includes('history.js'));
            continue;
        }
        assert.equal(phoneRoutes[code], dir);
        assert.equal((doc.match(/id="rom-history"/g) || []).length, 1);
        assert.equal((doc.match(/id="nb" role="status"/g) || []).length, 1);
        if (sample.releases.some(r => r.codename === code)) {
            listed++;
            assert.ok(doc.includes('id="rom-history" href="../../roms.html#' + code + '"'));
        } else {
            unlisted++;
            assert.match(doc, /id="rom-history" href="\.\.\/\.\.\/roms\.html">Browse all updates<\/a>/);
            assert.ok(!doc.includes('roms.html#' + code + '"'));
        }
        for (const state of ['empty', 'offline', 'http', 'similar', 'available']) {
            const releases = state === 'empty' ? [] :
                [row('Stable', 'OS3.1.AAA', 'China', state === 'available' ? code : code + '_pro')];
            const result = await phone({releases}, code, undefined, state);
            assert.equal(result.link.href, '../../roms.html' + (state === 'available' ? '#' + code : ''));
            assert.equal(result.link.textContent, state === 'available' ? 'Update history' : 'Browse all updates');
            if (state === 'empty' || state === 'similar') assert.match(result.text, /No releases/);
            if (state === 'offline' || state === 'http') assert.match(result.text, /load/);
        }
    }
    assert.deepEqual([unlisted, listed, unnamed], [8, 5, 9]);
});

const dated = [release('2026-01-01', 1), release('2026-01-11', 2), release('2026-01-31', 3)];
const summary = 'Global estimate around 15 Feb 2026. Median gap of 15 days.';

test('one stable release in two formats plus a beta cannot make a forecast', async () => {
    const releases = [
        release('2025-01-01', 1, {type: 'Stable Recovery'}),
        release('2025-01-01', 1, {type: 'Stable Fastboot'}),
        release('2025-01-08', 2, {type: 'Stable Beta'}),
    ];
    assert.match((await phone({releases})).text, /too little/);
    assert.match((await phone({releases: dated, seed: true})).text, /sample catalogue/);
    assert.match((await phone(sample, 'peridot')).text, /sample catalogue/);
});

test('each version contributes its first day once, in either input order', async () => {
    const releases = [release('2026-01-20', 1, {type: 'Stable Fastboot'}), ...dated,
        release('2026-01-11', 2, {type: 'Stable Recovery'}), release('2026-01-31', 4)];
    for (const rows of [releases, [...releases].reverse()]) {
        assert.equal((await phone({releases: rows})).text, summary);
    }
    assert.match((await phone({releases: [dated[0], dated[1], release('2026-01-11', 3)]})).text, /too little/);
});

test('beta, ambiguous channels and other devices or regions are separate', async () => {
    for (const extra of [
        {type: 'Stable Beta Fastboot'}, {type: 'Unstable'}, {type: 'Internal Stable'},
        {type: 'Beta'}, {type: 'Recovery'}, {region: 'EEA'}, {codename: 'zorn_pro'},
        {version: 'V4.0.3.0.XOKMIXM'}, {version: 'OS3.0.3.0.XOKMIXM'}, {version: 'OS4.0.3.0.XOKEUXM'},
    ]) {
        const releases = [dated[0], dated[1], {...dated[2], ...extra}];
        assert.match((await phone({releases})).text, /too little/);
    }
    const europe = dated.map(r => ({...r, region: 'EEA', version: r.version.replace('MIXM', 'EUXM')}));
    assert.equal((await phone({releases: [...dated, ...europe]})).text, summary + '\n' + summary.replace('Global', 'EEA'));
});

test('no fallback to an older series when the latest observations conflict or change', async () => {
    for (const date of ['2026-01-31', '2026-02-01']) {
        const releases = [...dated, release(date, 4, {version: 'OS5.0.1.0.YOKMIXM'})];
        for (const rows of [releases, [...releases].reverse()]) {
            assert.match((await phone({releases: rows}, 'zorn', '2026-02-02')).text, /too little/);
        }
    }
});

test('invalid, undated and future rows cannot establish a forecast', async () => {
    for (const date of ['2026-02-29', '2026-01-32', '2026-02-01', '2026-01-31T24:00:00Z', null, 42, 'today']) {
        const result = await phone({releases: [...dated, release(date, 4)]});
        assert.match(result.text, /too little/);
    }
    assert.match((await phone({releases: {}})).text, /load/);
    const releases = [...dated.slice(0, 2), release('2026-02-01T01:00:00+05:00', 3)];
    assert.equal((await phone({releases})).text, summary);
});

test('a missed estimate becomes uncertain and does not roll forward', async () => {
    assert.equal((await phone({releases: dated}, 'zorn', '2026-02-15')).text, summary);
    assert.equal((await phone({releases: dated}, 'zorn', '2026-02-16')).text,
        'Global timing is uncertain. Median gap of 15 days.');
});
