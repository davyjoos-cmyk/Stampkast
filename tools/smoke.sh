#!/usr/bin/env bash
set -euo pipefail
mkdir -p shots
adb shell settings put global hide_error_dialogs 1 # het startscherm van de emulator loopt soms vast
adb install -r android/app/build/outputs/apk/debug/app-debug.apk
adb shell pm grant be.stampkast.app android.permission.RECORD_AUDIO
adb shell am start -W -n be.stampkast.app/.MainActivity
sleep 12
adb exec-out screencap -p > shots/1-start.png
PID=$(adb shell pidof be.stampkast.app | tr -d '\r')
adb forward tcp:9222 "localabstract:webview_devtools_remote_$PID"
adb shell settings put secure immersive_mode_confirmations confirmed
R=0; node tools/smoke.mjs || R=1
adb exec-out screencap -p > shots/2-live.png
adb shell input keyevent KEYCODE_BACK; sleep 2
adb exec-out screencap -p > shots/3-na-terug.png
echo "Bewaarde bestanden:"; adb shell ls -l /sdcard/Download/Stampkast || R=1
adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | tee shots/actief.txt
grep -q stampkast shots/actief.txt || { echo "FOUT: de terugknop sloot de app in plaats van het speelscherm"; R=1; }
echo "Reservekopie:"
tap() { # tikt op een knop van Android met deze tekst
  for _ in 1 2 3 4 5 6 7 8; do
    adb shell rm -f /sdcard/ui.xml; DUMP=$(adb shell uiautomator dump /sdcard/ui.xml 2>&1 || true)
    P=$(adb shell cat /sdcard/ui.xml | python3 -c "
import re,sys
for n in re.findall(r'<node[^>]*>', sys.stdin.read()):
    t = re.search(r' text=\"([^\"]*)\"', n); b = re.search(r'bounds=\"\[(\d+),(\d+)\]\[(\d+),(\d+)\]', n)
    if t and b and t[1].lower() == '$1'.lower():
        x1, y1, x2, y2 = map(int, b.groups()); print((x1 + x2) // 2, (y1 + y2) // 2); break")
    if [ -z "$P" ] && adb shell cat /sdcard/ui.xml | grep -q "isn.*t responding"; then adb shell am broadcast -a android.intent.action.CLOSE_SYSTEM_DIALOGS >/dev/null; adb shell input keyevent KEYCODE_ENTER; adb shell am start -n be.stampkast.app/.MainActivity >/dev/null; fi
    if [ -n "$P" ]; then adb shell input tap $P; return 0; fi
    sleep 1
  done
  echo "FOUT: knop '$1' niet gevonden"
  echo "  uiautomator: $DUMP"
  echo "  op het scherm: $(adb shell cat /sdcard/ui.xml 2>/dev/null | grep -o ' text="[^"]\+"' | head -25 | tr '\n' ' ')"
  adb shell dumpsys window | grep -E 'mCurrentFocus|Application Not Responding' | head -3
  return 1
}
node tools/smoke.mjs map; sleep 4
adb exec-out screencap -p > shots/5-map.png
map() { tap "use this folder" && sleep 2 && tap "allow"; }
map || { # soms komt het bestandenscherm van de emulator niet op tijd: toon waarom en probeer een keer opnieuw
  adb logcat -d | grep -E "START u0|documentsui|ANR in|Displayed|finishActivity|FATAL" | tail -25 | cut -c1-220
  adb shell input keyevent KEYCODE_BACK; sleep 2; adb shell am start -n be.stampkast.app/.MainActivity >/dev/null; sleep 2; node tools/smoke.mjs map; sleep 6; echo "tweede poging"; map; }
if [ $? = 0 ]; then sleep 3; node tools/smoke.mjs reserve || R=1; else R=1; fi
adb shell "ls -l /sdcard/Download/Stampkast | grep reserve" || { echo "FOUT: geen reservekopie in de map"; R=1; }
echo "Gedeeld bestand:"
node tools/smoke.mjs deel; sleep 4
adb exec-out screencap -p > shots/7-delen.png
if tap "save"; then
  sleep 4; node tools/smoke.mjs gedeeld || R=1
  adb exec-out screencap -p > shots/8-gedeeld.png
  F=$(adb shell "find /storage/emulated/0/ -name 'Stampkast gedeeld*.zip' 2>/dev/null" | tr -d '\r' | head -1); echo "bestand: $F"
  adb pull "$F" shots/gedeeld.zip && python3 tools/ander_toestel.py shots/gedeeld.zip && adb push shots/gedeeld.zip "$F" && sleep 2 && { node tools/smoke.mjs gelijk || R=1; } || R=1
  rm -f shots/gedeeld.zip
else R=1; fi
echo "Claude:"
NEP=sk-ant-nep-sleutel-voor-de-test
node tools/smoke.mjs sleutel || R=1; sleep 3
adb shell input text "$NEP"; sleep 1
if tap "bewaar"; then sleep 3; node tools/smoke.mjs claude || R=1; else R=1; fi
adb exec-out screencap -p > shots/6-claude.png
KLUIS=$(adb shell run-as be.stampkast.app cat shared_prefs/claude.xml)
if echo "$KLUIS" | grep -q 'name="sleutel"' && ! echo "$KLUIS" | grep -q "$NEP"; then echo "ok    sleutel staat versleuteld op het toestel"; else echo "FOUT  sleutel ontbreekt of is leesbaar"; R=1; fi
if adb logcat -d | grep -q "$NEP"; then echo "FOUT  sleutel staat in het logboek"; R=1; fi
node tools/smoke.mjs wis; sleep 2
if tap "wis"; then sleep 2; node tools/smoke.mjs gewist || R=1; else R=1; fi
echo "Tablet:"
adb shell wm size 1600x2560; adb shell wm density 320; sleep 3
adb exec-out screencap -p > shots/9-tablet-staand.png
adb shell settings put system accelerometer_rotation 0; adb shell settings put system user_rotation 1; sleep 3
node tools/smoke.mjs tablet || R=1
adb exec-out screencap -p > shots/10-tablet-liggend.png
adb shell settings put system user_rotation 0; adb shell wm size reset; adb shell wm density reset; sleep 3
echo "Updateknop:"
adb shell appops set be.stampkast.app REQUEST_INSTALL_PACKAGES allow
node tools/smoke.mjs update || R=1
sleep 4
adb exec-out screencap -p > shots/4-update.png
adb shell dumpsys activity activities | grep -m1 -i "ResumedActivity" | tee shots/actief2.txt
grep -qi install shots/actief2.txt || { echo "FOUT: het installatiescherm ging niet open"; R=1; }
adb logcat -d | grep -iE "AndroidRuntime|Stampkast|chromium.*(CONSOLE|ERROR)" | tail -60 > shots/log.txt || true
cat shots/log.txt
exit $R
