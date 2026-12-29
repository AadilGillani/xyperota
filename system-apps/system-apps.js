/* XyperOTA system app APKs: data/system-apps.json is the single source.
   Pages: index.html (list+search/filter), app.html?package=, version.html?package=&version= */
const SA=(()=>{let cache=null;
async function load(){if(cache)return cache;const r=await fetch("../data/system-apps.json");cache=await r.json();return cache}
const esc=s=>String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const latest=a=>(a.versions&&a.versions[0])||null;
const appUrl=a=>"app.html?package="+encodeURIComponent(a.package);
const verUrl=(a,v)=>"version.html?package="+encodeURIComponent(a.package)+"&version="+encodeURIComponent(v.version);
function card(a){const v=latest(a);return `<a class="sa-card" href="${appUrl(a)}"><div class="sa-head"><div class="sa-icon" aria-hidden="true">${esc(a.icon_letter||a.name[0])}</div><div><h3>${esc(a.name)}</h3><div class="sa-pkg">${esc(a.package)}</div></div></div><p>${esc(a.description||"")}</p><div class="sa-meta"><span class="pill">${esc(a.category||"System")}</span>${v?`<span class="pill new">Latest ${esc(v.version)}</span><span class="pill">${esc(v.region||"")}</span>${v.size_mb?`<span class="pill">${esc(v.size_mb)} MB</span>`:""}`:`<span class="pill">Tracking — first version pending feed</span>`}</div></a>`}
async function list(){const d=await load(),grid=document.getElementById("grid"),q=document.getElementById("q"),cat=document.getElementById("cat"),reg=document.getElementById("reg"),sort=document.getElementById("sort"),count=document.getElementById("count");
[...new Set(d.apps.map(a=>a.category))].sort().forEach(c=>cat.insertAdjacentHTML("beforeend",`<option>${esc(c)}</option>`));
[...new Set(d.apps.flatMap(a=>a.versions.map(v=>v.region).filter(Boolean)))].sort().forEach(c=>reg.insertAdjacentHTML("beforeend",`<option>${esc(c)}</option>`));
document.getElementById("updated").textContent=d.updated;
function render(){let rows=d.apps.filter(a=>(!q.value||(a.name+" "+a.package+" "+a.category).toLowerCase().includes(q.value.toLowerCase()))&&(!cat.value||a.category===cat.value)&&(!reg.value||a.versions.some(v=>v.region===reg.value)));
if(sort.value==="name")rows.sort((x,y)=>x.name.localeCompare(y.name));else rows.sort((x,y)=>((latest(y)?.date||"")>(latest(x)?.date||"")?1:-1));
grid.innerHTML=rows.map(card).join("")||`<p>No system app matches. Try another search.</p>`;count.textContent=rows.length+" system apps"}
[q,cat,reg,sort].forEach(el=>el.addEventListener("input",render));render()}
function downloadBtn(v){return v.download_url?`<a class="btn" href="${esc(v.download_url)}" download rel="noopener">⬇ Download APK${v.size_mb?` (${esc(v.size_mb)} MB)`:""}</a>`:`<a class="btn" aria-disabled="true" href="#" title="Verified file link pending">⬇ Download APK — link pending verification</a>`}
function installGuide(){return `<h2>How to install</h2><ol class="steps"><li>Download the APK on your Xiaomi / Redmi / POCO phone.</li><li>Open the file and allow “Install via browser/files” if HyperOS asks.</li><li>Tap <b>Update</b>. If it says the version is older or signatures differ, do not force it — pick the version for your region.</li><li>Restart the phone if the app asks, then check Settings → Apps for the new version.</li></ol><p class="note">System app APKs only. Installing a China-region build on a Global phone (or the reverse) can break features — match the region shown on the version page. XyperOTA never modifies APKs.</p>`}
async function appPage(){const d=await load(),pkg=new URLSearchParams(location.search).get("package"),a=d.apps.find(x=>x.package===pkg),el=document.getElementById("app");
if(!a){el.innerHTML="<h1>App not found</h1><p><a href='index.html'>Back to system apps</a></p>";return}
document.title=a.name+" APK updates — XyperOTA";const v=latest(a);
el.innerHTML=`<div class="sa-head"><div class="sa-icon">${esc(a.icon_letter||a.name[0])}</div><div><h1>${esc(a.name)}</h1><div class="sa-pkg">${esc(a.package)} · ${esc(a.category)}</div></div></div><p class="lead">${esc(a.description||"")}</p>${v?`<p>${downloadBtn(v)} <a class="btn ghost" href="${verUrl(a,v)}">Latest version details</a></p>`:""}<h2>All versions</h2>${a.versions.length?a.versions.map(x=>`<a class="ver-row" href="${verUrl(a,x)}"><span><b class="mono">${esc(x.version)}</b><br><span class="sa-pkg">${esc(x.date||"")} · ${esc(x.region||"")}${x.size_mb?" · "+esc(x.size_mb)+" MB":""}</span></span><span class="pill ${x.download_url?"new":""}">${x.download_url?"Download":"Tracked"}</span></a>`).join(""):`<p class="note">This system app is in the tracker. Its first verified version will appear here automatically when the feed publishes it.</p>`}${installGuide()}`}
async function versionPage(){const d=await load(),p=new URLSearchParams(location.search),el=document.getElementById("app");
let a=d.apps.find(x=>x.package===p.get("package"));
if(!a&&p.get("package"))a={name:p.get("package").split(".").pop(),package:p.get("package"),category:"System",description:"",icon_letter:"S",versions:[]};
let v=a&&a.versions.find(x=>x.version===p.get("version"));
if(a&&!v&&p.get("version"))v={version:p.get("version"),region:"Universal / China",size_mb:null,date:null,download_url:null,changelog:["Version tracked from the latest system-app feed; verified download link pending."]};
if(!a||!v){el.innerHTML="<h1>Version not found</h1><p><a href='index.html'>Back to system apps</a></p>";return}
document.title=`${a.name} ${v.version} APK — XyperOTA`;
el.innerHTML=`<p><a href="${appUrl(a)}">← ${esc(a.name)} all versions</a></p><h1>${esc(a.name)} <span class="mono">${esc(v.version)}</span></h1><p>${downloadBtn(v)} <button class="btn ghost" id="copy">Copy page link</button></p><dl><dt>Package</dt><dd class="mono">${esc(a.package)}</dd><dt>Region</dt><dd>${esc(v.region||"—")}</dd><dt>Size</dt><dd>${v.size_mb?esc(v.size_mb)+" MB":"—"}</dd><dt>Date</dt><dd>${esc(v.date||"—")}</dd><dt>Android</dt><dd>${esc(v.android_min||"—")}</dd><dt>Architecture</dt><dd>${esc(v.arch||"—")}</dd><dt>SHA-256</dt><dd class="mono">${esc(v.sha256||"Published when the verified file is linked")}</dd></dl>${v.changelog&&v.changelog.length?`<h2>What's new</h2><ul>${v.changelog.map(c=>`<li>${esc(c)}</li>`).join("")}</ul>`:""}${installGuide()}`;
document.getElementById("copy").onclick=()=>navigator.clipboard&&navigator.clipboard.writeText(location.href)}
return{list,appPage,versionPage}})();
