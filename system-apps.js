(() => {
  'use strict';
  const byId = id => document.getElementById(id);
  const elem = (tag, text, cls) => {
    const e = document.createElement(tag);
    if (text !== undefined) e.textContent = text;
    if (cls) e.className = cls;
    return e;
  };
  const date = day => new Date(day + 'T00:00:00Z').toLocaleDateString('en-GB', {
    timeZone: 'UTC', day: 'numeric', month: 'short', year: 'numeric'
  });
  const json = async path => {
    const r = await fetch(path, {mode:'same-origin',redirect:'error',credentials:'omit'});
    if (!r.ok) throw new Error('Unavailable');
    return r.json();
  };
  function compare(app) {
    const form = elem('form', undefined, 'compare');
    const title = elem('label', 'Installed version code for ' + app.name);
    const input = elem('input'), submit = elem('button', 'Compare'), result = elem('output');
    input.id = 'version-' + app.package;
    input.required = true;
    input.maxLength = 10;
    input.inputMode = 'numeric';
    input.placeholder = 'Numeric code';
    input.autocomplete = 'off';
    title.htmlFor = input.id;
    result.setAttribute('for', input.id);
    form.append(title, input, submit, result);
    input.oninput = () => { result.textContent = ''; };
    form.onsubmit = event => {
      event.preventDefault();
      const s = input.value.trim(), n = Number(s);
      result.textContent = !/^[1-9][0-9]{0,9}$/.test(s) || n > 2147483647
        ? 'Enter a positive Android version code without dots or letters.'
        : n === app.code ? 'Same version code as this listing.'
        : n > app.code ? 'Your code is higher. Keep your installed version.'
        : 'The listed code is higher. Check availability in your phone’s updater.';
    };
    return form;
  }
  function verifiedFile(app, files) {
    const digest = s => typeof s === 'string' && /^[0-9a-f]{64}$/.test(s);
    const file = files.find(f => f && f.package === app.package && f.code === app.code &&
      f.version === app.version && f.status === 'approved' && digest(f.signer) && digest(f.sha256)
      && Number.isInteger(f.minSdk) && f.minSdk > 0 && typeof f.region === 'string'
      && /^[A-Za-z0-9 -]{2,32}$/.test(f.region) && typeof f.model === 'string'
      && /^[a-z0-9_]{2,40}$/.test(f.model));
    if (!file || !/^[a-z][a-z0-9_]*(\.[a-z][a-z0-9_]*)+$/.test(app.package) ||
        !Number.isSafeInteger(app.code) || app.code < 1) return elem('p', 'Version reference only. No verified APK is available here.');
    const section = elem('section');
    const link = elem('a', 'Download APK', 'get');
    // Never accept a destination from a vendor or a source feed.
    link.href = '/downloads/' + app.package + '/' + app.code + '/' + file.sha256 + '.apk';
    link.download = app.package + '-' + app.code + '.apk';
    section.append(elem('p', file.model + ' · ' + file.region + ' · Minimum Android API ' + file.minSdk),
      elem('code', 'SHA-256 ' + file.sha256), elem('code', 'Certificate ' + file.signer), link);
    return section;
  }
  function card(app, files) {
    const box = elem('article', undefined, 'record');
    const row = elem('div', undefined, 'row');
    row.append(elem('h2', app.name),elem('small', app.category));
    const listed = elem('time', 'Code ' + app.code + '  ·  ' + date(app.listed));
    listed.dateTime = app.listed;
    box.append(row, elem('code', app.package), elem('strong', app.version, 'version'), listed);
    const d = elem('details');
    d.append(elem('summary', 'Compare version'), elem('p', app.note),compare(app), verifiedFile(app, files));
    box.append(d);
    if (app.mentions.length) {
      const related = elem('details'), list = elem('ul');
      for (const m of app.mentions) {
        if (!/^[A-Za-z0-9.]+$/.test(m.build)) continue;
        const li = elem('li'), a = elem('a', m.device + ' · ' + m.region + ' · ' + m.build);
        a.href = 'builds/' + m.build + '/';
        li.append(a);
        list.append(li);
      }
      related.append(elem('summary', 'Firmware mentions (' + list.childElementCount + ')'), list);
      box.append(related);
    }
    return box;
  }
  async function render() {
    const [feed, manifest] = await Promise.all([
      json('data/system-apps.json'), json('data/verified-releases.json').catch(() => null)
    ]);
    const files = manifest?.schema === 1 && Array.isArray(manifest.releases) ? manifest.releases : [];
    const nodes = feed.apps.map(a => card(a, files));
    const input = byId('query'), buttons = byId('categories');
    let category = 'All';
    const filter = () => {
      const search = input.value.toLowerCase().trim();
      let count = 0;
      feed.apps.forEach((app, i) => {
        const matches = (category === 'All' || app.category === category) &&
          [app.name, app.version, app.package, String(app.code)].some(v => v.toLowerCase().includes(search));
        nodes[i].hidden = !matches;
        if (matches) count++;
      });
      byId('summary').textContent = count ? count + ' of ' + nodes.length + ' apps' : 'No matches. Try a package name or clear the filters.';
      for (const btn of buttons.children) btn.setAttribute('aria-pressed', String(btn.textContent === category));
    };
    byId('cards').replaceChildren(...nodes);
    for (const group of ['All', ...new Set(feed.apps.map(a => a.category))]) {
      const button = elem('button',group);
      button.onclick = () => { category = group; filter(); };
      buttons.append(button);
    }
    input.oninput = filter;
    byId('reset').onclick = () => { input.value = ''; category = 'All'; filter(); input.focus(); };
    byId('date').textContent = 'Snapshot · ' + date(feed.asOf);
    byId('source').textContent = 'Version reference from ' + feed.source + '. These numbers may differ from the rollout for your region. Only a separately verified and authorized file can appear as a download.';
    filter();
  }
  render().catch(() => {
    byId('summary').textContent = 'Directory unavailable. Please try again later or use System apps updater on your phone.';
    byId('query').disabled = byId('reset').disabled = true;
  });
})();
