#!/bin/bash
# Runs the Debug Apple TV app in the simulator through a few scenarios and keeps screenshots, logs and crash reports
# in /tmp/look (Codemagic artifacts). Used by the tvos-look workflow.
set -u
OUT=/tmp/look; mkdir -p "$OUT"
APP=$(find /tmp/dd/Build/Products -name "Dipash.app" -path "*appletvsimulator*" | head -1)
echo "App: $APP"
DEV=$(xcrun simctl list devices available -j | python3 -c "
import json,sys
d=json.load(sys.stdin)['devices']
c=[x['udid'] for k,v in d.items() if 'tvOS' in k for x in v if '4K' in x['name']]
print(c[-1] if c else '')")
[ -z "$DEV" ] && DEV=$(xcrun simctl list devices available | grep -m1 "Apple TV" | grep -oE "[0-9A-F-]{36}")
echo "Device: $DEV"
xcrun simctl boot "$DEV"; xcrun simctl bootstatus "$DEV" -b
xcrun simctl install "$DEV" "$APP"
BID=com.dipash.app

shot() { xcrun simctl io "$DEV" screenshot "$OUT/$1.png" >/dev/null 2>&1; echo "shot $1"; }
alive() { xcrun simctl spawn "$DEV" launchctl list | grep -q "UIKitApplication:$BID" && echo "ALIVE" || echo "NOT RUNNING"; }
run() { # name, seconds, args...
  local name=$1 secs=$2; shift 2
  xcrun simctl terminate "$DEV" $BID >/dev/null 2>&1
  xcrun simctl launch --console-pty --terminate-running-process "$DEV" $BID "$@" > "$OUT/$name.log" 2>&1 &
  local pid=$!
  for t in 5 10 15 25 40 60; do
    [ $t -gt $secs ] && break
    sleep $(( t - ${prev:-0} )); prev=$t
    shot "$name-${t}s"
  done
  prev=0
  echo "$name: $(alive)" | tee -a "$OUT/summary.txt"
  kill $pid 2>/dev/null
}

run home 15
run title-film 25 -autotest-open tt0133093
run title-series 25 -autotest-open tt0903747 -autotest-series
run play-mp4 40 -autotest-play "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_1MB.mp4"
run play-resume 25 -autotest-start 5000 -autotest-play "https://test-videos.co.uk/vids/bigbuckbunny/mp4/h264/1080/Big_Buck_Bunny_1080_10s_1MB.mp4"
run crash 15 -autotest-crash
run after-crash 10
run play-hls 40 -autotest-play "https://devstreaming-cdn.apple.com/videos/streaming/examples/img_bipbop_adv_example_ts/master.m3u8"
run sources 40 -autotest-addon "https://torrentio.strem.fun/manifest.json" -autotest-oneTap tt0133093

# Crash reports from the simulator's apps.
cp ~/Library/Logs/DiagnosticReports/*Dipash* "$OUT/" 2>/dev/null
find ~/Library/Logs/DiagnosticReports -newer "$APP" -name "*.ips" -exec cp {} "$OUT/" \; 2>/dev/null
ls -la "$OUT"
exit 0
