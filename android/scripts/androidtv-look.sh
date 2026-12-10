#!/bin/bash
# Runs the debug Android app in an Android TV emulator, drives it with the remote (adb key events) and keeps
# screenshots, UI dumps, logcat (crash stacks), frame timing (gfxinfo) and a summary in /tmp/atv (Codemagic artifacts).
# Used by the androidtv-look workflow. Needs a booted emulator (see the workflow) and the debug APK.
set -u
OUT=/tmp/atv; mkdir -p "$OUT/shots" "$OUT/ui" "$OUT/gfx"
PKG=com.dipash.app
SUM="$OUT/summary.txt"
APK=$(ls android/app/build/outputs/apk/debug/*.apk 2>/dev/null | head -1)
echo "APK: $APK" | tee "$SUM"
N=0
# Software emulation (no HVF/KVM): every wait is ATV_SLOW times longer.
S=${ATV_SLOW:-1}
sleep() { command sleep "$(awk "BEGIN{print $1*$S}")"; }
# macOS has no timeout(1).
command -v timeout >/dev/null || timeout() { perl -e 'alarm shift; exec @ARGV' "$@"; }

log() { echo "$*" | tee -a "$SUM"; }
adbs() { timeout $((30 * S)) adb shell "$@"; }
kc() { case $1 in UP|DOWN|LEFT|RIGHT|CENTER) echo "KEYCODE_DPAD_$1";; *) echo "KEYCODE_$1";; esac; }
key() { for k in "$@"; do adbs input keyevent "$(kc $k)"; sleep 1.2; done; }
keyfast() { for k in "$@"; do adbs input keyevent "$(kc $k)"; sleep 0.35; done; }
shot() { # name: screenshot + UI dump (the UI dump fails while something animates; that is fine)
  N=$((N + 1)); local f; f=$(printf "%03d-%s" "$N" "$1")
  timeout 20 adb exec-out screencap -p > "$OUT/shots/$f.png" 2>/dev/null
  timeout $((12 * S)) adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 && timeout 10 adb pull /sdcard/ui.xml "$OUT/ui/$f.xml" >/dev/null 2>&1
  echo "  shot $f"
}
top() { adbs dumpsys activity activities 2>/dev/null | grep -E "topResumedActivity|mResumedActivity" | head -2 | tr -s ' ' | tr '\n' ' '; }
state() { # one line: running or not, foreground or not, top activity
  local pid fg t; pid=$(adbs pidof $PKG | tr -d '\r'); t=$(top)
  if echo "$t" | grep -q "$PKG"; then fg="FOREGROUND"; else fg="NOT-FOREGROUND"; fi
  echo "${pid:+RUNNING(pid $pid)}${pid:-NOT-RUNNING} $fg | $t"
}
check() { log "  [$1] $(state)"; }
launch() { adbs am start -W -n $PKG/.MainActivity >/dev/null; sleep "${1:-12}"; }
fresh() { adbs am force-stop $PKG; sleep 1; launch "${1:-12}"; }
openTitle() { adbs am start -W -n $PKG/.MainActivity -a android.intent.action.VIEW -d "dipash://title/$1/$2" >/dev/null; }
crashes() { adb logcat -b crash -d 2>/dev/null | grep -c "FATAL EXCEPTION"; }
gfx() { # name: frame stats since the last reset
  adbs dumpsys gfxinfo $PKG > "$OUT/gfx/$1.txt" 2>&1
  log "  gfxinfo $1: $(grep -E "Total frames rendered|Janky frames:|50th percentile|90th percentile|95th percentile|99th percentile|Number Slow UI|Number Frozen" "$OUT/gfx/$1.txt" | head -9 | sed 's/^ *//' | tr '\n' ';')"
}
gfxreset() { adbs dumpsys gfxinfo $PKG reset >/dev/null 2>&1; }
# Taps the centre of the first UI node whose text or description contains $1 (setup steps only, e.g. dialog buttons).
tapText() {
  timeout $((12 * S)) adb shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1 || return 1
  local b; b=$(timeout 10 adb shell cat /sdcard/ui.xml | python3 -c "
import sys,re
x=sys.stdin.read(); t=sys.argv[1]
for m in re.finditer(r'<node [^>]*>', x):
    n=m.group(0)
    tx=re.search(r' text=\"([^\"]*)\"',n); cd=re.search(r'content-desc=\"([^\"]*)\"',n)
    if (tx and t in tx.group(1)) or (cd and t in cd.group(1)):
        b=re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]\"',n)
        if b:
            a=list(map(int,b.groups())); print((a[0]+a[2])//2,(a[1]+a[3])//2); break
" "$1")
  [ -z "$b" ] && { echo "  tapText: '$1' not found"; return 1; }
  echo "  tapText '$1' at $b"; adbs input tap $b
}

adb devices | tee -a "$SUM"
adbs getprop ro.build.fingerprint | tee -a "$SUM"
adbs wm size | tee -a "$SUM"; adbs wm density | tee -a "$SUM"
adbs settings put global window_animation_scale 1; adbs settings put global transition_animation_scale 1
adb install -r -g "$APK" 2>&1 | tail -2 | tee -a "$SUM"
adbs dumpsys package $PKG | grep -E "versionName|versionCode" | head -2 | tee -a "$SUM"
adb logcat -c; adb logcat -b crash -c
adb logcat -v threadtime > "$OUT/logcat-all.txt" 2>&1 &
LOGPID=$!

log ""; log "== 1. Launch and Home =="
launch 6; shot home-6s; sleep 10; shot home-16s; check after-launch
gfxreset
log "-- moving around Home rows (DOWN x6, RIGHT x8, UP x3, LEFT x4)"
key DOWN; shot home-down1
key DOWN DOWN; shot home-down3
key RIGHT RIGHT RIGHT RIGHT; shot home-right4
key RIGHT RIGHT RIGHT RIGHT; shot home-right8
key DOWN DOWN DOWN; shot home-down6
key UP UP UP; key LEFT LEFT LEFT LEFT; shot home-back-left
log "-- fast scroll (remote held: 20 DOWN, 20 RIGHT, 20 UP at 0.35 s)"
keyfast DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN DOWN
shot home-fast-down
keyfast RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT RIGHT
keyfast UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP UP
shot home-fast-up
gfx home-scroll
check after-home-scroll

log ""; log "== 2. Title page from Home (remote: CENTER on a card) and Back =="
fresh 14; shot home-before-open
key DOWN; shot home-focus-card
gfxreset
key CENTER; sleep 1; shot title-from-home-1s; sleep 3; shot title-from-home-5s; sleep 6; shot title-from-home-11s
check title-from-home
key DOWN; shot title-down1; key DOWN; shot title-down2; key DOWN DOWN; shot title-down4
key UP UP UP UP; shot title-up4
gfx title-from-home
key BACK; shot title-back1; check after-title-back1
key BACK; shot title-back2; check after-title-back2
key BACK; shot title-back3; check after-title-back3

log ""; log "== 3. Title page (The Matrix, by deep link) at a few moments; scroll =="
fresh 10
gfxreset
openTitle movie tt0133093; sleep 1; shot matrix-1s; sleep 3; shot matrix-4s; sleep 6; shot matrix-10s
check matrix
key DOWN; shot matrix-down1; key DOWN DOWN; shot matrix-down3; key DOWN DOWN DOWN; shot matrix-down6
keyfast UP UP UP UP UP UP UP UP; sleep 1; shot matrix-top-again
gfx title-matrix
log "-- series title (Breaking Bad)"
openTitle series tt0903747; sleep 10; shot series-10s; key DOWN DOWN; shot series-down2; check series

log ""; log "== 4. Side rail -> Settings -> a section, then Back repeatedly =="
fresh 14
key LEFT LEFT LEFT; shot rail-entered; check rail
key DOWN DOWN DOWN DOWN; shot rail-on-settings
key CENTER; sleep 2; shot settings-opened; check settings
key RIGHT; shot settings-right; key DOWN; shot settings-down1
key CENTER; sleep 2; shot settings-section; check settings-section
for i in 1 2 3 4 5 6; do
  key BACK; sleep 1; shot "settings-back$i"; check "settings-back$i"
done
log "-- Settings opened and Back at once (no section)"
fresh 14
key LEFT LEFT LEFT DOWN DOWN DOWN DOWN CENTER; sleep 2; shot settings2-opened; check settings2
key BACK; sleep 1; shot settings2-back1; check settings2-back1
key BACK; sleep 1; shot settings2-back2; check settings2-back2
key BACK; sleep 1; shot settings2-back3; check settings2-back3
log "-- Settings, content focused (RIGHT), Back"
fresh 14
key LEFT LEFT LEFT DOWN DOWN DOWN DOWN CENTER; sleep 2; key RIGHT DOWN; shot settings3-content; check settings3
key BACK; sleep 1; shot settings3-back1; check settings3-back1
key BACK; sleep 1; shot settings3-back2; check settings3-back2

log ""; log "== 5. Moving in and out of menus with Back (every rail tab) =="
fresh 14
for tab in 1 2 3 4; do
  key LEFT LEFT LEFT; for _ in $(seq 1 $tab); do key DOWN; done
  key CENTER; sleep 2; key RIGHT; key DOWN; key CENTER; sleep 3; shot "tab$tab-inside"; check "tab$tab-inside"
  key BACK; sleep 1; shot "tab$tab-back1"; check "tab$tab-back1"
  key BACK; sleep 1; shot "tab$tab-back2"; check "tab$tab-back2"
  state | grep -qE "NOT-RUNNING|NOT-FOREGROUND" && fresh 12
done

log ""; log "== 6. Play on a title with no add-ons =="
fresh 10; C0=$(crashes)
openTitle movie tt0133093; sleep 10; shot play0-title
key CENTER; sleep 2; shot play0-2s; sleep 4; shot play0-6s; sleep 8; shot play0-14s
check play-no-addon; log "  crashes so far: $(crashes) (before: $C0)"
key BACK; sleep 1; shot play0-back; check play0-back

log ""; log "== 7. Install Torrentio through its stremio:// link, then Play =="
fresh 8
adbs am start -n $PKG/.feature.addons.InstallLinkActivity -a android.intent.action.VIEW -d "stremio://torrentio.strem.fun/manifest.json" >/dev/null
sleep 8; shot addon-dialog
tapText "Add" || { key RIGHT; key CENTER; }
sleep 6; shot addon-added; check addon-install
fresh 10; C0=$(crashes)
openTitle movie tt0133093; sleep 10; shot play1-title
key CENTER; sleep 2; shot play1-2s; sleep 4; shot play1-6s; sleep 8; shot play1-14s
check play-torrentio; log "  crashes so far: $(crashes) (before: $C0)"
key CENTER; sleep 3; shot play1-center-3s; sleep 10; shot play1-center-13s
check play-torrentio-pick; log "  crashes so far: $(crashes)"
key BACK; sleep 2; shot play1-back1; check play1-back1
key BACK; sleep 2; shot play1-back2; check play1-back2
log "-- series: Play on Breaking Bad"
openTitle series tt0903747; sleep 10; key CENTER; sleep 3; shot play2-3s; sleep 10; shot play2-13s
check play-series; log "  crashes so far: $(crashes)"

log ""; log "== 8. Direct video: Watch tab -> Play a link (remote and typed URL) =="
URL="https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_1MB.mp4"
fresh 14
key LEFT LEFT LEFT DOWN DOWN CENTER; sleep 3; shot watch-tab; check watch-tab
tapText "Play a link"; sleep 2; shot link-dialog
adbs input text "$URL"; sleep 1; shot link-typed
tapText "Play" ; sleep 3; shot link-play-3s; sleep 7; shot link-play-10s
gfxreset; sleep 5; gfx player-link
check play-link; log "  crashes so far: $(crashes)"
key CENTER; sleep 1; shot link-controls
key BACK; sleep 2; shot link-back1; check link-back1
key BACK; sleep 2; shot link-back2; check link-back2

kill $LOGPID 2>/dev/null
log ""; log "== Crashes =="
adb logcat -b crash -d > "$OUT/crash-buffer.txt" 2>&1
grep -nE "FATAL EXCEPTION|AndroidRuntime" "$OUT/logcat-all.txt" | head -20 | tee -a "$SUM"
log "fatal exceptions in crash buffer: $(grep -c 'FATAL EXCEPTION' "$OUT/crash-buffer.txt")"
# The app's own lines (every pid it ran as) plus AndroidRuntime errors.
PIDS=$(grep -oE "Start proc [0-9]+:$PKG[/:]" "$OUT/logcat-all.txt" | grep -oE "[0-9]+" | sort -u | tr '\n' '|' | sed 's/|$//')
log "app pids: $PIDS"
[ -n "$PIDS" ] && grep -E "^[0-9-]+ [0-9:.]+ +($PIDS) " "$OUT/logcat-all.txt" > "$OUT/logcat-app.txt"
grep -E " E AndroidRuntime| F DEBUG|ANR in|Process $PKG.*has died|Force stopping|am_crash|am_anr" "$OUT/logcat-all.txt" > "$OUT/logcat-crash.txt"
adbs dumpsys gfxinfo $PKG > "$OUT/gfx/final.txt" 2>&1
log ""; log "screens: $(ls "$OUT/shots" | wc -l)"
(cd /tmp && zip -qr /tmp/atv-look.zip atv)
exit 0
