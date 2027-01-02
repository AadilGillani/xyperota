'use strict';
const index = __INDEX__;
const el = id => document.getElementById(id);
const text = (id, value) => { el(id).textContent = value; };
const number = n => n.toLocaleString('en-US');
let revision = 0;
const canRead = !!(globalThis.crypto && crypto.subtle && globalThis.Blob && Blob.prototype.arrayBuffer);
function reset() {
  ++revision;
  el('result').hidden = true;
  el('file').value = '';
  el('facts').replaceChildren();
  ['title','reason','status','notice','hash'].forEach(id => text(id,''));
  el('notice').dataset.error = 'no';
}
function message(msg, isError=false) {
  el('notice').dataset.error = isError ? 'yes' : 'no';
  text('notice',msg);
}
function selectTab(byHash) {
  reset();
  el('digest').value = '';
  el('local').hidden = byHash;
  el('paste').hidden = !byHash;
  el('file-tab').setAttribute('aria-pressed', String(!byHash));
  el('hash-tab').setAttribute('aria-pressed', String(byHash));
  if (byHash) el('digest').focus();
  else if (!canRead) message('Local file hashing is unavailable here. Open this saved page in Chrome or use Paste SHA-256.', true);
}
function fact(label, value) {
  const key = document.createElement('dt');
  key.textContent = label;
  const cell = document.createElement('dd');
  cell.textContent = value;
  cell.dir = 'auto';
  el('facts').append(key,cell);
}
function show(hash, file) {
  const row = index[hash];
  let tone = 'unknown';
  let title = 'No matching file in this snapshot';
  let status = 'Unknown';
  let reason = 'The file may be newer, different or incomplete. Its name and size cannot confirm the build. Keep the installed copy.';
  if (file) {
    fact('Local file', file.name.replace(/[\u202a-\u202e\u2066-\u2069]/g,''));
    fact('Exact size', number(file.size) + ' bytes');
  } else {
    fact('Method', 'Hash only · no file read');
  }
  if (hash === '__PUBLIC_TEST__') {
    title = 'This is a certificate fingerprint';
    reason = 'Use the SHA-256 of the entire APK or ZIP instead.';
    status = 'Different kind of hash';
  } else if (row && file && row.size !== file.size) {
    title = 'The file size disagrees with the record';
    status = 'Stop';
    tone = 'stop';
    reason = 'Keep the installed copy. Check the file again after the download finishes.';
  } else if (row) {
    tone = 'known';
    status = file ? 'Recorded file match' : 'Recorded hash match';
    title = row.label || 'Archived XyperOTA test APK';
    reason = 'The release record identifies test bytes. It cannot establish the installed version or confirm an update.';
    if (!file) fact('Recorded size', number(row.size) + ' bytes');
    if (row.kind === 'unsigned') {
      tone = 'stop';
      title = 'Unsigned test APK';
      reason = 'Do not install this file. The GitHub listing identifies it as unsigned.';
    } else if (row.kind === 'sandbox') {
      tone = 'stop';
      title = 'Separate debug sandbox';
      reason = 'This test app cannot update the original XyperOTA. Keep the original installed.';
    } else if (row.kind === 'zip') {
      tone = 'stop';
      title = 'ZIP archive';
      reason = 'A ZIP is not an installable APK. Check each extracted APK separately.';
      fact('Reference', row.label);
    } else if (row.evidence === 'upload log') {
      title = 'Batch 1 · PR #18 upload';
      reason = 'Only the upload hash was recorded. The version below comes from the source code. The reference APK manifest was unavailable.';
    } else if (row.evidence === 'APK manifest') {
      reason = 'These bytes match a test build with a recorded manifest. Check the installed signer and version before considering an update.';
    }
    if (row.edition && row.kind !== 'zip') fact('Edition', row.edition);
    if (row.version) fact(row.evidence === 'upload log' ? 'Source only' : 'Reference', row.version + ' · code ' + row.code);
    if (row.sandbox) fact('Package', row.sandbox);
    if (row.publicTest) fact('Recorded signer', 'Public test certificate · no release approval');
    if (row.runs) fact('Actions runs', row.runs.join(', '));
    if (row.copies) fact('GitHub listings', row.copies === 1 ? '1 matching listing' : row.copies + ' listings share this file. The source is ambiguous.');
    if (!row.evidence) fact('Evidence', 'Release metadata only');
  }
  text('hash-heading', file ? 'Calculated file SHA-256' : 'Supplied SHA-256');
  text('hash',hash);
  text('status',status);
  text('title',title);
  text('reason',reason);
  const result = el('result');
  result.dataset.tone = tone;
  result.hidden = false;
  message('');
  result.focus({preventScroll:true});
  result.scrollIntoView({block:'nearest'});
}
async function inspect(files) {
  const chosen = Array.from(files);
  reset();
  const current = revision;
  if (chosen.length !== 1) return message('Choose just one local file.', true);
  const file = chosen[0];
  if (!canRead) return message('This browser cannot hash files here. Use Paste SHA-256 or open this saved page in Chrome.',true);
  if (!file.size) return message('The file is empty. Wait for the download to finish.',true);
  if (file.size > 100*1024*1024) return message('This file exceeds 100 MiB. Use Paste SHA-256 to check its file hash.',true);
  message('Reading ' + number(file.size) + ' bytes locally…');
  try {
    const data = await file.arrayBuffer();
    if (current !== revision) return;
    if (data.byteLength !== file.size) throw new Error('Short read');
    const bytes = new Uint8Array(await crypto.subtle.digest('SHA-256', data));
    if (current !== revision) return;
    show(Array.from(bytes, b => b.toString(16).padStart(2, '0')).join(''), file);
  } catch {
    if (current === revision) message('Could not read the entire file. Choose a local copy or use its file hash.', true);
  }
}
function lookup() {
  const hash = el('digest').value.trim().toLowerCase();
  reset();
  if (!/^[0-9a-f]{64}$/.test(hash)) return message('Enter all 64 hexadecimal characters of the file SHA-256.',true);
  show(hash,null);
}
el('file-tab').onclick = () => selectTab(false);
el('hash-tab').onclick = () => selectTab(true);
el('lookup').onclick = lookup;
el('digest').oninput = reset;
el('digest').onkeydown = event => { if (event.key === 'Enter') lookup(); };
el('file').onchange = event => inspect(event.target.files);
el('clear').onclick = () => {
  const byHash = !el('paste').hidden;
  selectTab(byHash);
  if (!byHash) el('file').focus();
};
for (const name of ['dragover','drop']) document.addEventListener(name,event => event.preventDefault());
el('drop').ondragover = () => el('drop').classList.add('drag');
el('drop').ondragleave = () => el('drop').classList.remove('drag');
el('drop').ondrop = event => {
  el('drop').classList.remove('drag');
  inspect(event.dataTransfer.files);
};
window.addEventListener('pageshow', () => selectTab(false));
