/* XyperOTA system app APKs: data/system-apps.json is the single source.
   Pages: index.html (list+search/filter), app.html?package=, version.html?package=&version=
   Region switch: All / Global / China. A "Universal" build (e.g. "Universal / China")
   works on both, so it shows under Global and China; a pure Global or pure China
   build shows only under its own region. Unknown/no region shows under All only.
   Icons: icons/<package>.png next to these pages, letter tile shows if missing. */
const SA=(()=>{let cache=null;
function validCatalogue(data){
  // Cache only records that all three screens can render. Download checks stay separate.
  const text = value => typeof value==="string" && value.trim().length>0;
  return Array.isArray(data?.apps) && data.apps.length>0 && data.apps.every(app=>
    text(app?.name) && text(app.package) && Array.isArray(app.versions) &&
    app.versions.every(v=>text(v?.version) && (v.changelog==null || Array.isArray(v.changelog))));
}

async function loadFor(render,target){
  if(cache)return cache;
  try{
    const options = typeof globalThis.AbortSignal?.timeout==="function"
      ? {signal:AbortSignal.timeout(15000)} : {};
    const response=await fetch("../data/system-apps.json",{cache:"no-cache",...options});
    if(!response.ok)throw new Error("Catalogue unavailable");
    const data=await response.json();
    if(!validCatalogue(data))throw new Error("Invalid catalogue");
    cache=data;
    return data;
  }catch{
    cache=null;
    const listPage=render===list;
    if(!listPage)document.title="Catalogue unavailable — XyperOTA";
    const back=listPage?"":'<p><a href="index.html">Back to system apps</a></p>';
    target.innerHTML='<div role="alert"><h2>Catalogue unavailable</h2>'+
      '<p>We could not load system apps. Check your connection and try again.</p>'+
      '<button class="btn" id="sa-retry" type="button">Try again</button>'+back+'</div>';
    const retry=document.getElementById("sa-retry");
    if(retry)retry.onclick=async()=>{
      if(retry.disabled)return;
      retry.disabled=true;
      retry.textContent="Retrying…";
      await render();
    };
    return null;
  }
}
const esc=s=>String(s??"").replace(/[&<>"']/g,c=>({"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]));
const REGIONS=[["all","All"],["global","Global"],["china","China"]];
const normRegion=r=>REGIONS.some(([k])=>k===r)?r:"all";
function regionMatches(v,filter){if(!filter||filter==="all")return true;const r=String(v.region||"").toLowerCase();
if(r.includes("universal"))return true;
return filter==="global"?r.includes("global"):r.includes("china")}
const versionsFor=(a,filter)=>(a.versions||[]).filter(v=>regionMatches(v,filter));
const latest=(a,filter)=>versionsFor(a,filter)[0]||null;
const appUrl=(a,filter)=>"app.html?package="+encodeURIComponent(a.package)+(filter&&filter!=="all"?"&region="+filter:"");
const verUrl=(a,v)=>"version.html?package="+encodeURIComponent(a.package)+"&version="+encodeURIComponent(v.version);
const icon=a=>`<div class="sa-icon" aria-hidden="true"><span>${esc(a.icon_letter||(a.name||"?")[0])}</span><img src="${(window.SA_ICONS||{})[a.package]||'icons/'+encodeURIComponent(a.package)+'.png'}" alt="" loading="lazy" onerror="this.remove()"></div>`;
const segHTML=current=>`<div class="seg" role="group" aria-label="Filter by region" title="Universal builds show under both Global and China">${REGIONS.map(([k,t])=>`<button type="button" data-region="${k}" aria-pressed="${k===current}">${t}</button>`).join("")}</div>`;
function wireSeg(root,onPick){root.querySelectorAll(".seg button").forEach(b=>b.addEventListener("click",()=>{
root.querySelectorAll(".seg button").forEach(x=>x.setAttribute("aria-pressed",x===b));onPick(b.dataset.region)}))}
function card(a,filter){const v=latest(a,filter);return `<a class="sa-card" href="${appUrl(a,filter)}"><div class="sa-head">${icon(a)}<div><h3>${esc(a.name)}</h3><div class="sa-pkg">${esc(a.package)}</div></div></div><p>${esc(a.description||"")}</p><div class="sa-meta"><span class="pill">${esc(a.category||"System")}</span>${v?`<span class="pill new">Latest ${esc(v.version)}</span><span class="pill">${esc(v.region||"")}</span>${v.size_mb?`<span class="pill">${esc(v.size_mb)} MB</span>`:""}`:`<span class="pill">Tracking — first version pending feed</span>`}</div></a>`}
async function list(){
const grid=document.getElementById("grid"),d=await loadFor(list,grid);
if(!d)return;
const q=document.getElementById("q"),cat=document.getElementById("cat"),sort=document.getElementById("sort"),count=document.getElementById("count"),seg=document.getElementById("region-seg");
let filter=normRegion(new URLSearchParams(location.search).get("region"));
[...new Set(d.apps.map(a=>a.category))].sort().forEach(c=>cat.insertAdjacentHTML("beforeend",`<option>${esc(c)}</option>`));
document.getElementById("updated").textContent=d.updated;
if(seg){seg.innerHTML=segHTML(filter);wireSeg(seg,r=>{filter=r;
const u=new URL(location.href);r==="all"?u.searchParams.delete("region"):u.searchParams.set("region",r);history.replaceState(null,"",u);render()})}
function render(){let rows=d.apps.filter(a=>(!q.value||(a.name+" "+a.package+" "+a.category).toLowerCase().includes(q.value.toLowerCase()))&&(!cat.value||a.category===cat.value)&&(filter==="all"||versionsFor(a,filter).length));
if(sort.value==="name")rows.sort((x,y)=>x.name.localeCompare(y.name));else rows.sort((x,y)=>((latest(y,filter)?.date||"")>(latest(x,filter)?.date||"")?1:-1));
grid.innerHTML=rows.map(a=>card(a,filter)).join("")||`<p>No system app matches. Try another search${filter!=="all"?" or switch region to All":""}.</p>`;
count.textContent=rows.length+" system apps"+(filter!=="all"?" with "+(filter==="global"?"Global":"China")+" versions":"")}
[q,cat,sort].forEach(el=>el.addEventListener("input",render));render()}
// Preview contract only. A catalogue row cannot verify bytes, signing or distribution rights.
// Never use a planned path or an upstream source URL as the download.
function ready(a,v){
  if(!v||v.download_status!=="verified"||typeof v.sha256!=="string"||
     !/^[0-9a-f]{64}$/i.test(v.sha256)||/^0+$/.test(v.sha256)||
     v.sha256.toLowerCase()==="e3b0c44298fc1c149afbf4c8996fb92427ae41e4649b934ca495991b7852b855")return false;
  if(typeof a.package!=="string"||!/^[A-Za-z0-9_]+(?:[.][A-Za-z0-9_]+)+$/.test(a.package)||
     typeof v.version!=="string"||!/^[A-Za-z0-9][A-Za-z0-9._+-]*$/.test(v.version))return false;
  const expected="https://xyperota.app/system-apps/download/"+encodeURIComponent(a.package)+"/"+
      encodeURIComponent(v.version)+".apk";
  return v.own_download_url===expected && v.download_url===expected &&
      a.versions.filter(x=>x?.version===v.version).length===1;
}
function downloadBtn(a,v){
  if(!ready(a,v))return '<span class="note">Version tracked. APK unavailable.</span>';
  return `<a class="btn" href="${esc(v.download_url)}" download rel="noopener">⬇ Download APK${v.size_mb?` (${esc(v.size_mb)} MB)`:""}</a>`;
}
function installGuide(){return `<h2>How to install</h2><ol class="steps"><li>Download the APK on your Xiaomi / Redmi / POCO phone.</li><li>Open the file and allow “Install via browser/files” if HyperOS asks.</li><li>Tap <b>Update</b>. If it says the version is older or signatures differ, do not force it — pick the version for your region.</li><li>Restart the phone if the app asks, then check Settings → Apps for the new version.</li></ol><p class="note">System app APKs only. Installing a China-region build on a Global phone (or the reverse) can break features — match the region shown on the version page. XyperOTA never modifies APKs.</p>`}
async function appPage(){
const el=document.getElementById("app"),d=await loadFor(appPage,el);
if(!d)return;
const params=new URLSearchParams(location.search),pkg=params.get("package");
const matches=d.apps.filter(x=>x?.package===pkg);
const a=params.getAll("package").length===1 && matches.length===1 && Array.isArray(matches[0].versions)?matches[0]:null;
if(!a){document.title="App not found — XyperOTA";el.innerHTML="<h1>App not found</h1><p><a href='index.html'>Back to system apps</a></p>";return}
document.title=a.name+" APK updates — XyperOTA";
let filter=normRegion(params.get("region"));
el.innerHTML=`<div class="sa-head">${icon(a)}<div><h1>${esc(a.name)}</h1><div class="sa-pkg">${esc(a.package)} · ${esc(a.category)}</div></div></div><p class="lead">${esc(a.description||"")}</p><div id="sa-latest"></div><h2>All versions</h2><div class="tools" id="sa-seg">${segHTML(filter)}</div><div id="sa-versions"></div><div id="sa-guide"></div>`;
function render(){const vs=versionsFor(a,filter),v=vs[0]||null;
document.getElementById("sa-guide").innerHTML=ready(a,v)?installGuide():"";
document.getElementById("sa-latest").innerHTML=v?`<p>${downloadBtn(a,v)} <a class="btn ghost" href="${verUrl(a,v)}">Latest ${filter==="all"?"":(filter==="global"?"Global ":"China ")}version details</a></p>`:"";
document.getElementById("sa-versions").innerHTML=vs.length?vs.map(x=>`<a class="ver-row" href="${verUrl(a,x)}"><span><b class="mono">${esc(x.version)}</b><br><span class="sa-pkg">${esc(x.date||"")} · ${esc(x.region||"")}${x.size_mb?" · "+esc(x.size_mb)+" MB":""}</span></span><span class="pill ${ready(a,x)?"new":""}">${ready(a,x)?"Download":"Tracked"}</span></a>`).join("")
:a.versions.length?`<p class="note">No ${filter==="global"?"Global":"China"} versions of ${esc(a.name)} tracked yet — switch to All to see every version.</p>`
:`<p class="note">This system app is in the tracker. Its first verified version will appear here automatically when the feed publishes it.</p>`}
wireSeg(document.getElementById("sa-seg"),r=>{filter=r;
const u=new URL(location.href);r==="all"?u.searchParams.delete("region"):u.searchParams.set("region",r);history.replaceState(null,"",u);render()});
render()}
async function versionPage(){
const p=new URLSearchParams(location.search),el=document.getElementById("app");
const back="<p><a href='index.html'>Back to system apps</a></p>";
function missing(){
  document.title="Version not found — XyperOTA";
  el.innerHTML="<h1>Version not found</h1>"+back;
}
const packages=p.getAll("package"),versions=p.getAll("version");
if(packages.length!==1||versions.length!==1||!packages[0].trim()||!versions[0].trim())return missing();
const d=await loadFor(versionPage,el);
if(!d)return;
// A URL selects a record. It cannot supply evidence for a new package or version.
const apps=d.apps.filter(item=>item?.package===packages[0]);
if(apps.length!==1||!Array.isArray(apps[0].versions))return missing();
const a=apps[0],matches=a.versions.filter(item=>item?.version===versions[0]);
if(matches.length!==1)return missing();
const v=matches[0];
document.title=`${a.name} ${v.version} APK — XyperOTA`;
el.innerHTML=`<p><a href="${appUrl(a)}">← ${esc(a.name)} all versions</a></p><div class="sa-head">${icon(a)}<div><h1>${esc(a.name)} <span class="mono">${esc(v.version)}</span></h1><div class="sa-pkg">${esc(a.package)}</div></div></div><p>${downloadBtn(a,v)} <button class="btn ghost" id="copy">Copy page link</button></p><dl><dt>Package</dt><dd class="mono">${esc(a.package)}</dd><dt>Region</dt><dd>${esc(v.region||"—")}</dd><dt>Size</dt><dd>${v.size_mb?esc(v.size_mb)+" MB":"—"}</dd><dt>Date</dt><dd>${esc(v.date||"—")}</dd><dt>Android</dt><dd>${esc(v.android_min||"—")}</dd><dt>Architecture</dt><dd>${esc(v.arch||"—")}</dd><dt>SHA-256</dt><dd class="mono">${ready(a,v)?esc(v.sha256):"No downloadable file"}</dd></dl>${v.changelog&&v.changelog.length?`<h2>What's new</h2><ul>${v.changelog.map(c=>`<li>${esc(c)}</li>`).join("")}</ul>`:""}${ready(a,v)?installGuide():""}`;
document.getElementById("copy").onclick=()=>navigator.clipboard&&navigator.clipboard.writeText(location.href)}
return{list,appPage,versionPage}})();
