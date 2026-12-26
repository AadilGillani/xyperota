#!/usr/bin/env bash
# Takes screenshots of the app on an emulator, in several sizes and themes. Output: shots/*.png
set -u
PKG=com.aadil.turboenhancer.full
mkdir -p shots
A() { adb shell "$@"; }
shot() { sleep 2; adb exec-out screencap -p > "shots/$1.png"; echo "shot $1"; }
dump() { A uiautomator dump /sdcard/ui.xml >/dev/null 2>&1; A cat /sdcard/ui.xml; }
# Tap the first element whose text or content-desc matches exactly.
tap() {
  local xml b
  xml=$(dump)
  b=$(echo "$xml" | python3 -c "
import sys,re
x=sys.stdin.read(); t=sys.argv[1]
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    if f'text=\"{t}\"' in n or f'content-desc=\"{t}\"' in n:
        b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"', n).groups(); b=list(map(int,b))
        print((b[0]+b[2])//2, (b[1]+b[3])//2); break
" "$1")
  if [ -n "$b" ]; then A input tap $b; echo "tap $1 at $b"; sleep 2; return 0; else echo "not found: $1"; return 1; fi
}
has() { dump | grep -q "text=\"$1\""; }
launch() {
  A am force-stop $PKG; sleep 1
  A monkey -p $PKG -c android.intent.category.LAUNCHER 1 >/dev/null 2>&1; sleep 9
  if dump | grep -q 'text="Continue"'; then shot "first-launch-$1"; for k in 1 2 3; do tap Continue; sleep 2; dump | grep -q 'text="Continue"' || break; done; fi
  if dump | grep -q "What's new"; then A input keyevent 4; sleep 2; fi
}
swipe_up() { local h; h=$(A wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f2); local w; w=$(A wm size | grep -o '[0-9]*x[0-9]*' | tail -1 | cut -dx -f1); A input swipe $((w/2)) $((h*7/10)) $((w/2)) $((h*3/10)) 300; sleep 1; }

A settings put global window_animation_scale 0; A settings put global transition_animation_scale 0; A settings put global animator_duration_scale 0

# ---- Before: 0.8
if [ -f old.apk ]; then
  adb install -r old.apk >/dev/null && A pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
  launch 0.8; shot before-home
  tap Tools; shot before-tools
  for i in 1 2 3 4 5 6; do swipe_up; done; shot before-tools-scrolled
  tap Battery || true; sleep 3; A input keyevent 4; sleep 2; shot before-tools-after-back
  tap Settings; shot before-settings
fi

# ---- After: this build, over the old one
adb install -r new.apk >/dev/null && A pm grant $PKG android.permission.POST_NOTIFICATIONS 2>/dev/null
A cmd uimode night no
launch 0.9.2; shot after-home-light
swipe_up; swipe_up; shot after-home-light-2
swipe_up; swipe_up; shot after-home-light-3
tap Tools; shot after-tools-light
for i in 1 2 3 4 5 6; do swipe_up; done; shot after-tools-scrolled
tap Battery || true; sleep 3; shot after-tool-page; A input keyevent 4; sleep 2; shot after-tools-after-back
tap Community && shot after-community-light
tap Settings; shot after-settings-light
swipe_up; shot after-settings-light-2
A cmd uimode night yes; sleep 3
launch 0.9.2; shot after-home-dark
tap Tools; shot after-tools-dark
tap Overview || true
# Device codes with upcoming phones
tap Tools; tap "Search tools" || true; A input text "codes"; sleep 2; tap "Device codes AA to ZZ" || true; sleep 3; shot after-device-codes
for i in 1 2 3 4 5 6 7 8; do swipe_up; done; shot after-upcoming-phones
A input keyevent 4; sleep 1
A cmd uimode night no

# ---- Large font
A settings put system font_scale 1.3; sleep 2
launch 0.9.2; shot after-home-largefont
tap Tools; shot after-tools-largefont
tap Settings; shot after-settings-largefont
A settings put system font_scale 1.0

# ---- Tablet (about 800 dp wide)
A wm size 1600x2560; A wm density 320; sleep 3
launch 0.9.2; shot after-tablet-home
tap Tools; shot after-tablet-tools
# ---- Unfolded foldable, landscape-ish inner screen (about 840 x 700 dp)
A wm size 2208x1840; A wm density 420; sleep 3
launch 0.9.2; shot after-fold-home
A wm size reset; A wm density reset
ls -la shots
