#!/usr/bin/env python3
"""@XyperUpdateBot — interactive bot. Original stdlib code.
XiaomiGeeks/Uranus-style commands + XyperOTA extras (system apps,
certification, tracker, internal owner-only, dumps, ROM Scout, network).
Run: TELEGRAM_BOT_TOKEN=... python3 src/bot.py   (long polling)
Dry test: DRY_RUN=1 python3 src/bot.py
State (preferred device, language, subscriptions) persists to data/bot_state.json
on the host; on GitHub Actions use automation.py instead (polling needs a
always-on host: Render/Railway/VPS — see README)."""
import json, os, sys, time, urllib.parse, urllib.request
sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from xyper import ROOT, load, esc

TOKEN = os.getenv("TELEGRAM_BOT_TOKEN","")
OWNER_ID = os.getenv("TELEGRAM_OWNER_ID","")  # internal builds: owner only
API = f"https://api.telegram.org/bot{TOKEN}"
DEVICES = load("data/devices.json")
STATE_PATH = os.path.join(ROOT, "data/bot_state.json")
STATE = json.load(open(STATE_PATH)) if os.path.exists(STATE_PATH) else {}
def save_state():
    try: json.dump(STATE, open(STATE_PATH,"w"), indent=2)
    except OSError: pass

NETWORK = ("🖤💙 <b>XyperOTA Network</b>\n@xyperota · @xyperotacommunity · @xyperotadownload · "
           "@xyperotatracker · @xyperotamods · @xyperotacloud · @xyperotatesters · "
           "@xyperotashoton · @xyperotapk\n🌐 xyperota.app · 💻 github.com/AadilGillani/xyperota")
HELP = """🖤💙 <b>XyperUpdateBot</b> — Xiaomi/HyperOS all-in-one
<b>OS updates</b>
/recovery codename · /fastboot codename · /latest codename
/archive codename · /list codename · /ota codename
<b>Firmware &amp; more</b>
/firmware codename · /vendor codename · /eu codename
/twrp codename · /of codename · /pb codename · /oss codename
<b>Device info</b>
/whatis codename · /codename name · /models codename · /specs codename
<b>XyperOTA extras</b>
/systemapps [query] · /certification [model] · /tracker [codename]
/internal [codename] (owner) · /dumps codename · /romscout
/app · /website · /news · /mods · /network
<b>Subscriptions &amp; settings</b>
/subscribe rom|firmware|vendor|systemapps|certification codename
/subscriptions · /unsubscribe codename
/set_codename codename · /set_lang en|ur|hi|zh|tr|ar · /settings
<b>Guides</b>
/guides · /unlockbl · /tools · /arb · /about
Commands without codename use your preferred device."""
MENU = [[{"text":"📱 Tracker","url":"https://t.me/xyperotatracker"},
         {"text":"⬇️ Downloads","url":"https://t.me/xyperotadownload"}],
        [{"text":"📦 System Apps","url":"https://t.me/xyperota"},
         {"text":"🏷️ Certification","url":"https://t.me/xyperota"}],
        [{"text":"👥 Community","url":"https://t.me/xyperotacommunity"},
         {"text":"🌐 Website","url":"https://xyperota.app"}]]

def send(chat, text, buttons=None):
    if not TOKEN: print(f"[{chat}] {text}\nButtons: {buttons}"); return
    data = {"chat_id": chat, "text": text, "parse_mode": "HTML", "disable_web_page_preview": True}
    if buttons: data["reply_markup"] = json.dumps({"inline_keyboard": buttons})
    req = urllib.request.Request(API + "/sendMessage", data=urllib.parse.urlencode(data).encode())
    urllib.request.urlopen(req, timeout=20).read()

def find(q):
    q = (q or "").lower().strip()
    if not q: return None
    for d in DEVICES:
        if q == d["codename"] or q in d["name"].lower() or q in [m.lower() for m in d.get("models",[])]:
            return d
    return None

def device_text(d, extra=""):
    return (f"📱 <b>{esc(d['name'])}</b>\nCodename: <code>{esc(d['codename'])}</code>\n"
            f"Models: {esc(', '.join(d.get('models') or ['-']))}\nRegion: {esc(d.get('region','-'))}\n"
            f"Latest known: {esc(d.get('latest','Check tracker'))}{extra}")
def device_buttons(d):
    b = [[{"text": label, "url": d[key]}] for label, key in
         [("📥 Recovery ROM","recovery"),("📥 Incremental OTA","ota"),("📥 Fastboot ROM","fastboot"),("🔗 Source","source")] if d.get(key)]
    b += MENU[:1]
    return b

DEVICE_CMDS = {"/whatis","/codename","/models","/specs","/latest","/recovery","/fastboot",
               "/archive","/list","/ota","/firmware","/vendor","/eu","/twrp","/of",
               "/orangefox","/pb","/pitchblack","/oss","/tracker","/dumps","/internal"}
EXTRA = {"/tracker":"\n🛰️ Live builds: @xyperotatracker · downloads: @xyperotadownload",
         "/dumps":"\n🗂️ Dumps: public metadata only, ROM binaries stay private.",
         "/eu":"\nXiaomi.eu: use official Xiaomi.eu source only, verify codename.",
         "/twrp":"\nCustom recovery: verify exact codename + Android version before flashing.",
         "/of":"\nOrangeFox: verify exact codename before flashing.",
         "/pb":"\nPitchBlack: verify exact codename before flashing.",
         "/firmware":"\nFirmware/vendor packages are for custom-ROM users; match build + region.",
         "/vendor":"\nFirmware/vendor packages are for custom-ROM users; match build + region.",
         "/oss":"\nKernel OSS sources: check official Xiaomi kernel repos.",
         "/archive":"\nArchive: full official ROM history via tracker/download channels.",
         "/list":"\nArchive: full official ROM history via tracker/download channels."}

def handle(msg):
    chat = str(msg["chat"]["id"]); user = str(msg.get("from",{}).get("id",""))
    text = (msg.get("text") or "").strip()
    if not text.startswith("/"): return
    parts = text.split(maxsplit=2); cmd = parts[0].split("@")[0].lower()
    arg = parts[1] if len(parts) > 1 else ""
    st = STATE.setdefault(chat, {})
    if cmd in ("/start","/help","/menu"): send(chat, HELP, MENU); return
    if cmd == "/network": send(chat, NETWORK, MENU); return
    if cmd == "/app": send(chat, "📱 <b>XyperOTA app</b>\nHyperOS update checking/tracking, codename/build info, internal tracker, dumps browser, battery health (Shizuku), changelog tools, Communities.\nReleases: github.com/AadilGillani/xyperota/releases", MENU); return
    if cmd == "/website": send(chat, "🌐 xyperota.app — tracker, dumps and downloads.", MENU); return
    if cmd == "/news": send(chat, "📰 Latest HyperOS/Xiaomi news in @xyperota", MENU); return
    if cmd == "/mods": send(chat, "🎨 Mods/themes: @xyperotamods · cloud: @xyperotacloud (maintainer-approved only)", MENU); return
    if cmd == "/romscout": send(chat, "🔎 <b>ROM Scout</b>\n12/12 ROMs dumped/scanned. Possible-new codenames are hedged; meteor claim on hold. Nothing published without evidence + approval.", MENU); return
    if cmd == "/systemapps":
        send(chat, f"📦 <b>System App Updates</b>{(' — ' + esc(arg)) if arg else ''}\n"
                   "Format: app · version · region · size · Download APK button.\n"
                   "Example: System Service Plugin 9.52.60-261215.0.1, Universal/China, 107.26 MB.\n"
                   "Latest posts in the System Apps channel via @xyperota network.", MENU); return
    if cmd == "/certification":
        send(chat, f"🏷️ <b>Xiaomi Certification Tracker</b>{(' — ' + esc(arg)) if arg else ''}\n"
                   "TENAA, FCC, BIS, TÜV, EEC, IMDA, SDPPI, NBTC, TKDN, Bluetooth SIG, Wi-Fi Alliance, GCF, Google Play.\n"
                   "Certification ≠ launch confirmed.", MENU); return
    if cmd == "/internal" and OWNER_ID and user != OWNER_ID:
        send(chat, "🔒 Internal builds are owner-only."); return
    if cmd == "/set_codename":
        if not arg: send(chat, "Usage: /set_codename piano"); return
        st["codename"] = arg.lower(); save_state(); send(chat, f"✅ Preferred device: <code>{esc(arg)}</code>"); return
    if cmd == "/set_lang":
        st["lang"] = arg or "en"; save_state(); send(chat, f"✅ Language: {esc(st['lang'])} (en/ur/hi/zh/tr/ar)"); return
    if cmd == "/settings":
        send(chat, f"⚙️ <b>Settings</b>\nPreferred: <code>{esc(st.get('codename','none'))}</code>\nLanguage: {esc(st.get('lang','en'))}\nSubscriptions: {len(st.get('subs',[]))}"); return
    if cmd == "/subscribe":
        sub = text[len("/subscribe"):].strip()
        if not sub: send(chat, "Usage: /subscribe rom piano"); return
        st.setdefault("subs", [])
        if sub not in st["subs"]: st["subs"].append(sub)
        save_state(); send(chat, f"🔔 Subscribed: {esc(sub)}"); return
    if cmd == "/subscriptions":
        send(chat, "🔔 <b>Subscriptions</b>\n" + ("\n".join(esc(s) for s in st.get("subs",[])) or "None yet — /subscribe rom piano")); return
    if cmd == "/unsubscribe":
        st["subs"] = [s for s in st.get("subs",[]) if arg.lower() not in s.lower()] if arg else []
        save_state(); send(chat, "✅ Unsubscribed."); return
    if cmd in ("/guides","/unlockbl","/tools","/arb","/about"):
        send(chat, {"guides":"📚 Guides: backup first, verify codename/region/build, read the full guide for your exact model.",
                    "unlockbl":"🔓 Bootloader unlock wipes data and may affect banking apps. Follow official Xiaomi process only.",
                    "tools":"🧰 Tools: official Mi Flash / fastboot / ADB only from trusted sources.",
                    "arb":"⚠️ Anti-rollback: downgrading below your ARB index can hard-brick. Check ARB before flashing older builds.",
                    "about":"🖤💙 XyperUpdateBot by XyperOTA — HyperOS updates, tracker, system apps, certification, ROM Scout."}[cmd[1:]], MENU); return
    if cmd in DEVICE_CMDS:
        d = find(arg or st.get("codename",""))
        if not d:
            send(chat, f"❓ Not found: <code>{esc(arg or '(no codename)')}</code>\nTry /whatis piano, /codename Pad, or /set_codename piano"); return
        send(chat, device_text(d, EXTRA.get(cmd,"")), device_buttons(d)); return
    send(chat, HELP, MENU)

def poll():
    offset = 0
    while True:
        try:
            with urllib.request.urlopen(f"{API}/getUpdates?timeout=30&offset={offset}", timeout=40) as r:
                data = json.load(r)
            for u in data.get("result", []):
                offset = u["update_id"] + 1
                if "message" in u: handle(u["message"])
        except Exception as e:
            print("poll error:", e); time.sleep(5)

if __name__ == "__main__":
    if os.getenv("DRY_RUN"):
        for t in ["/start","/whatis piano","/recovery rothko","/systemapps","/certification 2702DRP33G",
                  "/tracker","/internal piano","/subscribe rom piano","/subscriptions","/network","/arb"]:
            print(">", t); handle({"chat":{"id":1},"from":{"id":1},"text":t})
    else:
        if not TOKEN: raise SystemExit("TELEGRAM_BOT_TOKEN missing")
        poll()
