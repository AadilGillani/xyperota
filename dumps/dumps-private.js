
/* XyperOTA /dumps private owner console.
   Gate: same SHA-256 mechanism as Internal Tracker (hash injected at build).
   Queue: localStorage first; POSTs only if an endpoint is configured below.
   The password/code is never stored or sent anywhere. */
(function(){
"use strict";
var PW_HASH="c402eb03bc6e67cde0b19902ca3683c601c56e201c13b70f3ccac97d9e6f3fce";
/* Set this to the authenticated backend URL when it exists, e.g.
   "https://api.xyperota.app/dump-jobs". Empty = local queue only. */
var API="https://xyperota-backend.onrender.com";
var QUEUE_ENDPOINT=API+"/dump-jobs";
/* Private downloads (whole ROM tree / partition / folder .zip, single APK).
   Set to the authenticated backend URL when it exists, e.g.
   "https://api.xyperota.app/dump-downloads". Empty = every download
   button stays disabled; the static site hosts no ROM binaries and must
   never offer a fake download. Backend verifies owner auth, builds or
   streams the .zip from private ROM Scout storage, and returns JSON
   {url: "<short-lived signed URL>", filename: "..."}; only then does
   the browser navigate to that signed URL. */
var DOWNLOAD_ENDPOINT=API+"/dump-downloads";
var QKEY="xyperota_dump_queue_v1";
function $(s,r){return (r||document).querySelector(s)}
function esc(s){return String(s==null?"":s).replace(/[&<>"']/g,function(c){
 return {"&":"&amp;","<":"&lt;",">":"&gt;",'"':"&quot;","'":"&#39;"}[c]})}
function unlocked(){return sessionStorage.getItem("dumps_unlocked")==="1"||
 sessionStorage.getItem("it_unlocked")==="1"}
function show(){var g=$("#dumps-gate");if(g)g.remove();
 document.querySelectorAll(".private-content").forEach(function(e){e.hidden=false});
 document.dispatchEvent(new CustomEvent("dumps-unlocked"))}
async function tryUnlock(v){
 var buf=await crypto.subtle.digest("SHA-256",new TextEncoder().encode(v));
 var h=[...new Uint8Array(buf)].map(function(b){return b.toString(16).padStart(2,"0")}).join("");
 if(h!==PW_HASH){alert("Wrong password");return}
 sessionStorage.setItem("dumps_unlocked","1");
 try{await fetch(API+"/auth/login",{method:"POST",credentials:"include",
  headers:{"Content-Type":"application/json"},
  body:JSON.stringify({code:v})})}catch(e){}
 show()}
function gate(){
 if(unlocked()){show();return}
 var main=$("main .wrap")||$("main");if(!main)return;
 var d=document.createElement("section");d.id="dumps-gate";
 d.innerHTML="<h1>Private — owner only 🔒</h1>"+
 "<p>ROM dumping and analysis are private, for Aadil only. "+
 "Only metadata (brand, codename, build, counts) is ever published; "+
 "ROM files and extracted partitions stay private and are not downloadable.</p>"+
 "<p>Enter the same code as the Internal Tracker.</p>"+
 '<input type="password" id="dumps-pw" placeholder="Password" autocomplete="current-password">'+
 '<button class="dump-btn primary" id="dumps-unlock" type="button">Unlock</button>'+
 '<p class="sub">Static hosting: this gate + noindex is a lock on the door, not a safe. '+
 "True privacy needs the authenticated backend.</p>";
 main.parentNode.insertBefore(d,main);
 $("#dumps-unlock").addEventListener("click",function(){tryUnlock($("#dumps-pw").value)});
 $("#dumps-pw").addEventListener("keydown",function(e){if(e.key==="Enter")tryUnlock(e.target.value)});
}
/* ---- queue ---- */
function loadQ(){try{return JSON.parse(localStorage.getItem(QKEY)||"[]")}catch(e){return[]}}
function saveQ(q){localStorage.setItem(QKEY,JSON.stringify(q))}
function stages(action){
 if(action==="analyse-only")return["identity-check","scan-dex-jar","scan-every-apk-resources","apktool-jadx-priority","dtb-apex-native","anchors-regex-iterative","executive-report","publish-metadata-approval"];
 if(action==="dump-only")return["download","verify-hash","extract-payload-partitions","identity-gate","inventory-manifest","private-store"];
 return["download","verify-hash","extract-payload-partitions","identity-gate","inventory-manifest",
 "scan-dex-jar","scan-every-apk-resources","apktool-jadx-priority","dtb-apex-native",
 "anchors-regex-iterative","executive-report","publish-metadata-approval"]}
function makeJob(f){
 return{id:"job-"+Date.now().toString(36)+"-"+Math.random().toString(36).slice(2,8),
  created_at:new Date().toISOString(),requested_by:"owner",source:f.source||"dumps-request-page",
  action:f.action||"dump-analyse",brand:(f.brand||"").trim().toLowerCase(),
  codename:(f.codename||"").trim().toLowerCase(),model:(f.model||"").trim(),
  version:(f.version||"").trim(),channel:(f.channel||"").trim(),
  rom_url:(f.rom_url||"").trim(),note:(f.note||"").trim(),
  priority:f.priority||"normal",status:"queued-local",
  pipeline:"rom-scout-infinity-omega",stages:stages(f.action),
  publish:"metadata-only-after-owner-approval",binaries:"private-never-hosted"}}
async function queueJob(f){
 var job=makeJob(f);
 if(job.rom_url&&!/^https:\/\//i.test(job.rom_url))
   throw new Error("ROM link must start with https://");
 if(!job.rom_url&&!job.codename)
   throw new Error("Paste a ROM link, or give at least the codename.");
 var q=loadQ();q.unshift(job);saveQ(q);renderQ();
 if(QUEUE_ENDPOINT){
   try{
     var r=await fetch(QUEUE_ENDPOINT,{method:"POST",credentials:"include",
       headers:{"Content-Type":"application/json"},body:JSON.stringify(job)});
     if(!r.ok)throw new Error("backend HTTP "+r.status);
     job.status="queued-backend";saveQ(q);renderQ();
     return{job:job,backend:true};
   }catch(e){job.status="queued-local-backend-error";saveQ(q);renderQ();
     return{job:job,backend:false,error:String(e)}}
 }
 return{job:job,backend:false};
}
function renderQ(){
 var box=$("#dump-queue");if(!box)return;var q=loadQ();
 if(!q.length){box.innerHTML="<p class='sub'>Queue is empty in this browser.</p>";return}
 box.innerHTML=q.map(function(j){
  return "<div class='queue-job'><span class='badge'>"+esc(j.status)+"</span> "+
   "<b>"+esc(j.action)+"</b> "+esc(j.brand)+"/"+esc(j.codename)+" "+esc(j.version)+
   "<br><span class='mono'>"+esc(j.id)+" · "+esc(j.created_at)+"</span>"+
   (j.rom_url?"<br><span class='mono'>"+esc(j.rom_url)+"</span>":"")+
   "<br><span class='sub'>Stages: "+esc(j.stages.join(" → "))+"</span></div>"}).join("");
}
function download(name,text){
 var a=document.createElement("a");
 a.href=URL.createObjectURL(new Blob([text],{type:"application/json"}));
 a.download=name;a.click();setTimeout(function(){URL.revokeObjectURL(a.href)},500)}
function wireQueue(){
 renderQ();
 var ex=$("#queue-export");if(ex)ex.addEventListener("click",function(){
   download("xyperota-dump-queue.json",JSON.stringify(loadQ(),null,2))});
 var cp=$("#queue-copy");if(cp)cp.addEventListener("click",async function(){
   await navigator.clipboard.writeText(JSON.stringify(loadQ(),null,2));
   cp.textContent="Copied ✓"});
 var cl=$("#queue-clear");if(cl)cl.addEventListener("click",function(){
   if(confirm("Clear the local queue in this browser?")){saveQ([]);renderQ()}});
 var form=$("#dump-form");if(!form)return;
 /* Prefill from Dump It buttons / Internal Tracker new-build links. */
 var p=new URLSearchParams(location.search);
 ["brand","codename","model","version","channel","rom_url","note"].forEach(function(k){
   var el=form.elements[k];if(el&&p.get(k))el.value=p.get(k)});
 if(p.get("action")&&form.elements.action)form.elements.action.value=p.get("action");
 if(p.get("codename")||p.get("version")){
   var nb=$("#new-build-note");if(nb){nb.hidden=false;
     nb.innerHTML="<b>New build ready:</b> "+esc(p.get("brand")||"")+"/"+
      esc(p.get("codename")||"")+" "+esc(p.get("version")||"")+
      " — check the ROM link, then press <b>Dump It / Analyse It</b>. "+
      "One click queues dump → private analysis → metadata-only publish approval."}}
 form.addEventListener("submit",async function(e){
   e.preventDefault();
   var f={};new FormData(form).forEach(function(v,k){f[k]=v});
   f.source=p.get("source")||"dumps-request-page";
   var out=$("#queue-result");
   try{
     var r=await queueJob(f);
     out.innerHTML=r.backend
       ?"✅ Queued on backend: <span class='mono'>"+esc(r.job.id)+"</span>"
       :"✅ Saved to the private queue in this browser: <span class='mono'>"+esc(r.job.id)+
        "</span><br><b>Backend worker is not connected yet</b>, so this is not submitted "+
        "to a server. Export/copy the queue JSON for ROM Scout, or connect the endpoint "+
        "in BACKEND-QUEUE-PLAN.md."+(r.error?"<br>Backend error: "+esc(r.error):"");
   }catch(err){out.textContent="⚠️ "+err.message}
 });
}
function wireDownloads(){
 document.querySelectorAll(".dl-btn").forEach(function(b){
  if(!DOWNLOAD_ENDPOINT){b.disabled=true;
   b.title="Private backend required \u2014 signed-zip download not connected yet";
   return}
  b.disabled=false;b.removeAttribute("title");
  b.addEventListener("click",async function(e){
   e.preventDefault();e.stopPropagation();
   var old=b.textContent;b.disabled=true;b.textContent="Preparing private zip\u2026";
   try{
    var r=await fetch(DOWNLOAD_ENDPOINT,{method:"POST",credentials:"include",
     headers:{"Content-Type":"application/json"},
     body:JSON.stringify({scope:b.dataset.downloadScope,brand:b.dataset.brand,
      codename:b.dataset.codename,version:b.dataset.version,
      path:b.dataset.downloadPath})});
    if(!r.ok)throw new Error("backend HTTP "+r.status);
    var d=await r.json();
    if(!d||!/^https:\/\//i.test(d.url||""))throw new Error("no signed URL returned");
    location.href=d.url;
   }catch(err){alert("Download failed: "+err.message)}
   b.disabled=false;b.textContent=old;
  });
 });
}

/* ---- live private file browser (owner only, via backend relay) ---- */
async function apiGet(path){
 var r=await fetch(API+path,{credentials:"include"});
 if(!r.ok)throw new Error("backend HTTP "+r.status+" "+(await r.text()).slice(0,160));
 return r.json()}
function fmtSize(n){if(n==null)return"";var u=["B","KB","MB","GB"],i=0;
 while(n>=1024&&i<3){n/=1024;i++}return n.toFixed(i?1:0)+" "+u[i]}
async function wireBrowser(){
 if($("#live-browser"))return;
 var main=$("main .wrap")||$("main");if(!main)return;
 var sec=document.createElement("section");sec.id="live-browser";
 sec.className="private-box";
 sec.innerHTML="<h2>📂 Live ROM file browser (private)</h2>"+
 "<p class='sub'>Browse extracted partitions and download APKs/folders. "+
 "Owner login required; files are served from private storage via the "+
 "authenticated backend, never hosted publicly.</p>"+
 "<label>Codename <select id='lb-code'></select></label> "+
 "<button class='dump-btn' id='lb-root' type='button'>Open</button>"+
 "<div id='lb-crumb' class='mono' style='margin:8px 0'></div>"+
 "<div id='lb-list'><p class='sub'>Loading builds…</p></div>";
 main.appendChild(sec);
 var codeSel=$("#lb-code"),list=$("#lb-list"),crumb=$("#lb-crumb");
 var cur={codename:"",path:""};
 async function open(codename,path){
  cur={codename:codename,path:path||""};
  crumb.textContent=codename+(cur.path?"/"+cur.path:"")+"  ";
  if(cur.path){var up=document.createElement("button");
   up.textContent="⬆ Up";up.className="dump-btn";
   up.onclick=function(){open(codename,cur.path.split("/").slice(0,-1).join("/"))};
   crumb.appendChild(up)}
  list.innerHTML="<p class='sub'>Loading…</p>";
  try{
   var d=await apiGet("/tree?codename="+encodeURIComponent(codename)+
     (cur.path?"&path="+encodeURIComponent(cur.path):""));
   list.innerHTML="";
   var table=document.createElement("table");table.className="cgit";
   d.entries.forEach(function(e){
    var tr=document.createElement("tr");
    var name=document.createElement("td");
    var full=(cur.path?cur.path+"/":"")+e.name;
    if(e.kind==="dir"){var a=document.createElement("a");
     a.href="#";a.textContent="📁 "+e.name;
     a.onclick=function(ev){ev.preventDefault();open(codename,full)};
     name.appendChild(a)}
    else name.textContent=(/\.apk$/i.test(e.name)?"📦 ":"📄 ")+e.name;
    var size=document.createElement("td");size.textContent=fmtSize(e.size);
    var act=document.createElement("td");
    if(e.kind==="dir"||/\.apk$/i.test(e.name)){
     var b=document.createElement("button");b.className="dump-btn";
     b.textContent=e.kind==="dir"?"⬇ .zip":"⬇ APK";
     b.onclick=async function(){b.disabled=true;b.textContent="Preparing…";
      try{var r=await fetch(DOWNLOAD_ENDPOINT,{method:"POST",
        credentials:"include",headers:{"Content-Type":"application/json"},
        body:JSON.stringify({scope:e.kind==="dir"?"folder":"apk",
         codename:codename,path:full})});
       if(!r.ok)throw new Error("backend HTTP "+r.status);
       var dd=await r.json();location.href=dd.url;
      }catch(err){alert("Download failed: "+err.message)}
      b.disabled=false;b.textContent=e.kind==="dir"?"⬇ .zip":"⬇ APK"};
     act.appendChild(b)}
    tr.appendChild(name);tr.appendChild(size);tr.appendChild(act);
    table.appendChild(tr)});
   list.appendChild(table);
  }catch(err){list.innerHTML="<p class='sub'>⚠️ "+esc(err.message)+
   "<br>If this says re-login/storage host, unlock again with the code "+
   "(backend session) and make sure the relay agent is running.</p>"}}
 try{
  var builds=(await apiGet("/builds")).builds;
  builds.forEach(function(b){var o=document.createElement("option");
   o.value=b.codename;o.textContent=b.codename+" ("+b.partitions.join(", ")+")";
   codeSel.appendChild(o)});
  if(builds.length)open(builds[0].codename,"");
 }catch(err){list.innerHTML="<p class='sub'>⚠️ "+esc(err.message)+"</p>"}
 $("#lb-root").onclick=function(){open(codeSel.value,"")};
 codeSel.onchange=function(){open(codeSel.value,"")};
}

window.XyperDumps={queueJob:queueJob,loadQueue:loadQ,endpoint:QUEUE_ENDPOINT,
 downloadEndpoint:DOWNLOAD_ENDPOINT};
document.addEventListener("DOMContentLoaded",function(){
 gate();wireDownloads();
 if(unlocked()){wireQueue();wireBrowser()}
 document.addEventListener("dumps-unlocked",function(){
  wireQueue();wireBrowser();wireDownloads()});
});
})();
