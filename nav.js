/* Google Analytics 4 (all pages loading nav.js) */
(()=>{if(window.__xyperGA)return;window.__xyperGA=1;const s=document.createElement("script");s.async=true;s.src="https://www.googletagmanager.com/gtag/js?id=G-77GQB8C3F0";document.head.appendChild(s);window.dataLayer=window.dataLayer||[];window.gtag=function(){dataLayer.push(arguments)};gtag("js",new Date());gtag("config","G-77GQB8C3F0")})();
/* Site menu: a few quick links plus a Menu button that opens every page and section. */
(()=>{
const me=document.currentScript,base=me?me.src.replace(/nav\.js(\?.*)?$/,""):"";
const G=[
["App",[["index.html","Home"],["index.html#features","Features"],["index.html#screens","Screens"],["index.html#download","Download"],["index.html#changelog","What's new"],["index.html#faq","FAQ"],["app-tools.html","Tools in the app"]]],
["Phones",[["phones.html","Specs and rankings"],["phones.html#compare","Compare phones"],["upcoming.html","Upcoming phones"],["camera.html","Camera finder"],["aer.html","Enterprise list (AER)"],["eol.html","End-of-support list"]]],
["Updates",[["system-apps/index.html","System app APKs"],["roms.html","Update history"],["hyperos4.html","HyperOS 4 tracker"],["internal-tracker.html","Internal Tracker \u{1F512}"],["dumps/index.html","Firmware dumps"],["news.html","News"],["flashing.html","Flashing guides"]]],
["Community",[["community/index.html","Communities"],["community/terms.html","Community rules"]]],
["Look up",[["decode.html","Model and build decoder"],["codenames.html","Codenames"],["codes.html","Device codes AA to ZZ"],["secret-codes.html","Secret codes"]]],
["About",[["privacy.html","Privacy"],["terms.html","Terms of use"],["legal.html","Legal and takedowns"],["community/delete-account.html","Delete your account"],["https://github.com/AadilGillani/xyperota","GitHub"]]]];
const QUICK=[["system-apps/index.html","System APKs"],["phones.html","Phones"],["roms.html","Updates"],["news.html","News"],["index.html#download","Download"]];
const L=document.querySelector("header nav .links");if(!L)return;
const st=document.createElement("style");st.textContent=".mbtn{font:inherit;font-weight:600;font-size:15px;display:inline-flex;align-items:center;gap:8px;min-height:44px;padding:8px 14px;border-radius:12px;border:1px solid rgba(255,255,255,.35);background:rgba(255,255,255,.12);color:#fff;cursor:pointer}\n.mbtn:hover{background:rgba(255,255,255,.22)}\n.bars{display:inline-grid;gap:4px}.bars i{display:block;width:18px;height:2px;border-radius:2px;background:#fff;transition:transform .2s,opacity .2s}\n.mbtn[aria-expanded=true] .bars i:nth-child(1){transform:translateY(6px) rotate(45deg)}\n.mbtn[aria-expanded=true] .bars i:nth-child(2){opacity:0}\n.mbtn[aria-expanded=true] .bars i:nth-child(3){transform:translateY(-6px) rotate(-45deg)}\n.sitemenu{background:var(--bg,#fff);color:var(--ink,#0d1530);border-bottom:1px solid var(--line,#e3e8f5);box-shadow:0 18px 40px rgba(0,0,0,.18);max-height:calc(100vh - 64px);overflow-y:auto}\n.mgrid{max-width:1180px;margin:auto;padding:18px max(5vw,16px) 24px;display:grid;grid-template-columns:repeat(auto-fill,minmax(190px,1fr));gap:18px 28px}\n.mgrid h3{font-size:13px;text-transform:uppercase;letter-spacing:.06em;color:var(--soft,#4a5578);margin:0 0 6px}\n.mgrid a{display:block;text-decoration:none;padding:9px 10px;margin:0 -10px;border-radius:10px;font-weight:500}\n.mgrid a:hover,.mgrid a[aria-current]{background:var(--panel,#f3f6ff)}\n.mgrid a[aria-current]{color:var(--blue,#3f6cff)}\n@media(max-width:700px){.mbtn{padding:8px 12px}.mgrid{grid-template-columns:minmax(0,1fr) minmax(0,1fr)}html.menu-open{overflow:hidden}}";document.head.appendChild(st);
const here=(location.href.split("#")[0].split("?")[0].replace(base,"")||"index.html");
const url=h=>/^https?:/.test(h)?h:base+h;
const cur=h=>!h.includes("#")&&h===here&&!/\/builds\//.test(location.pathname)?' aria-current="page"':"";
L.innerHTML=QUICK.map(([h,t])=>`<a class="hide" href="${url(h)}"${cur(h)}>${t}</a>`).join("")+
`<button class="mbtn" type="button" aria-expanded="false" aria-controls="sitemenu"><span class="bars" aria-hidden="true"><i></i><i></i><i></i></span><span>Menu</span></button>`;
const P=document.createElement("div");P.id="sitemenu";P.className="sitemenu";P.hidden=true;
P.innerHTML=`<div class="mgrid">${G.map(([g,ls])=>`<div><h3>${g}</h3>${ls.map(([h,t])=>`<a href="${url(h)}"${cur(h)}>${t}</a>`).join("")}</div>`).join("")}</div>`;
document.querySelector("header").appendChild(P);
const b=L.querySelector(".mbtn");
const set=o=>{P.hidden=!o;b.setAttribute("aria-expanded",o);document.documentElement.classList.toggle("menu-open",o);if(o)P.querySelector("a")?.focus()};
b.addEventListener("click",()=>set(P.hidden));
P.addEventListener("click",e=>{if(e.target.closest("a"))set(false)});
document.addEventListener("keydown",e=>{if(e.key==="Escape"&&!P.hidden){set(false);b.focus()}});
document.addEventListener("click",e=>{if(!P.hidden&&!P.contains(e.target)&&!b.contains(e.target))set(false)});
})();
