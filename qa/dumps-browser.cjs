/** Local rendering only. Compare two pinned index revisions to the isolated CSS change. */
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const {createHash} = require('node:crypto');
const {execFileSync} = require('node:child_process');
const {pathToFileURL} = require('node:url');

function source(file) {
    const html = fs.readFileSync(file, 'utf8');
    const [style] = html.match(/<style>[\s\S]*?<\/style>/g);
    assert.equal(createHash('sha256').update(html.replace(style, '')).digest('hex'),
        'bfc53daa96cf0772452059e56801e7fd421533af0d2ade71f13e4412b81bfdb1',
        'Review changes to the markup or filter before executing it');
    assert.doesNotMatch(style, /@import|url\s*\(|<script/i);
    const body = html.split('<body>')[1].split('</body>')[0];
    // Exercise the same selector specificity without moving a real pointer.
    return style.replaceAll('tr:hover', 'tr.simulatedHover') + '<body>' + body + '</body>';
}

async function measure(documents) {
    const frame = document.querySelector('iframe');
    const results = [];
    for (const width of [360, 1280]) {
        for (const [name, html] of Object.entries(documents)) {
            frame.width = width;
            await new Promise(resolve => {
                frame.onload = resolve;
                frame.srcdoc = '<!doctype html>' + html;
            });
            const doc = frame.contentDocument;
            const win = frame.contentWindow;
            const select = sel => doc.querySelector(sel);
            const style = element => win.getComputedStyle(element);
            function lightness(rgb) {
                if (!/^rgb\(\d+, \d+, \d+\)$/.test(rgb)) throw new Error('Unexpected color ' + rgb);
                const [r,g,b] = rgb.match(/\d+/g).map(x => {
                    const v = Number(x) / 255;
                    return v <= 0.04045 ? v / 12.92 : ((v + 0.055) / 1.055) ** 2.4;
                });
                return 0.2126*r + 0.7152*g + 0.0722*b;
            }
            function ratio(sel) {
                let el = select(sel);
                const ink = lightness(style(el).color);
                while (style(el).backgroundColor === 'rgba(0, 0, 0, 0)') el = el.parentElement;
                const bg = lightness(style(el).backgroundColor);
                return (Math.max(ink, bg) + 0.05) / (Math.min(ink, bg) + 0.05);
            }
            const levels = {
                header: ratio('th'), row: ratio('td'), note: ratio('.note'), tab: ratio('nav a'),
                brand: ratio('.bar a'), path: ratio('.bar .path'), search: ratio('input'), footer: ratio('footer')
            };
            select('tbody tr').classList.add('simulatedHover');
            levels.hover = ratio('td');
            if (width > 640) levels.hoverPath = ratio('td.mut');
            const headers = [...doc.querySelectorAll('th')].filter(el => el.offsetWidth > 0).length;
            const fits = select('input').getBoundingClientRect().right <= select('table').getBoundingClientRect().right + 1;
            const search = select('input');
            const counts = [];
            for (const term of ['ReDmI', 'warsaw', 'not-a-valid-entry', '']) {
                search.value = term;
                search.dispatchEvent(new win.Event('input'));
                const count = [...doc.querySelectorAll('tbody tr')].filter(el => el.offsetHeight > 0).length;
                if ((select('#none').offsetHeight > 0) !== (count === 0)) throw new Error('Empty state');
                counts.push(count);
            }
            results.push({name, width: win.innerWidth, dark: win.matchMedia('(prefers-color-scheme: dark)').matches,
                levels, headers, fits, counts});
        }
    }
    return results;
}

const documents = {original: source(process.argv[2]), current: source(process.argv[3]),
    review: source('dumps/index.html')};
const temp = fs.mkdtempSync(path.join(os.tmpdir(), 'index-'));
try {
    const policy = '<meta http-equiv="Content-Security-Policy" content="default-src \'none\'; frame-src \'self\' about:; style-src \'unsafe-inline\'; script-src \'unsafe-inline\'">';
    const test = path.join(temp, 'local.html');
    const payload = JSON.stringify(documents).replaceAll('<', '\\u003c');
    fs.writeFileSync(test, '<!doctype html>' + policy + '<body><iframe height="950" style="border:0"></iframe><script>(' +
        measure.toString() + ')(' + payload + ').then(r=>document.body.textContent=JSON.stringify(r))' +
        '.catch(e=>document.body.textContent=e.message)</script>');
    for (const dark of [false, true]) {
        const out = execFileSync(process.env.CHROME_BIN || 'google-chrome', [
            '--headless', '--disable-gpu', '--no-first-run', '--disable-background-networking',
            '--disable-component-update', '--disable-sync', '--user-data-dir=' + path.join(temp, 'profile-' + dark),
            ...(dark ? ['--force-dark-mode'] : []), '--virtual-time-budget=10000', '--dump-dom', pathToFileURL(test).href
        ], {encoding:'utf8', timeout:45000, maxBuffer:1024*1024});
        const rows = JSON.parse(out.split('<body>')[1].split('</body>')[0]);
        assert.equal(rows.length, 6);
        for (const [i, row] of rows.entries()) {
            const {name, width, levels, headers, fits, counts} = row;
            const min = Math.min(...Object.values(levels));
            console.log(name, width, dark ? 'dark' : 'light', 'header', levels.header.toFixed(2),
                'hover', levels.hover.toFixed(2), 'minimum', min.toFixed(2), 'filter', counts.join('/'));
            assert.equal(row.dark, dark);
            assert.equal(width, i < 3 ? 360 : 1280);
            assert.equal(headers, width === 360 ? 4 : 5);
            assert.deepEqual(counts, [4,1,0,10]);
            if (dark && name === 'original') assert.ok(levels.header < 4.5);
            else assert.ok(levels.header >= 4.5);
            if (dark && name === 'current') assert.ok(levels.hover < 4.5);
            if (name === 'review') {
                assert.ok(min >= 4.5, JSON.stringify(levels));
                assert.ok(fits);
            }
        }
    }
} finally {
    fs.rmSync(temp, {recursive:true, force:true});
}
