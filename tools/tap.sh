#!/bin/zsh
# tap.sh <regex on text/content-desc> | @x,y (raw point, e.g. page tap zones) — taps only if PageOS is in front and the node belongs to it. LONG=1 for long-press.
ADB=~/Library/Android/sdk/platform-tools/adb
PKG=${PKG:-app.pageos}
$ADB shell dumpsys telephony.registry | grep -q "mCallState=0" || { echo "ABORT: phone call active"; exit 3; }
TOP=$($ADB shell dumpsys activity activities | grep -m1 -E "topResumedActivity|mResumedActivity")
[[ "$TOP" != *"$PKG"* ]] && { echo "ABORT: $PKG not in front: $TOP"; exit 2; }
if [[ "$1" == @* ]]; then X=${${1#@}%,*}; Y=${1#*,}; else
$ADB shell uiautomator dump /sdcard/ui.xml >/dev/null 2>&1
$ADB shell cat /sdcard/ui.xml | python3 -c '
import sys,re
x=sys.stdin.read(); pat=re.compile(sys.argv[1]); pkg=sys.argv[2]
for n in re.finditer(r"<node [^>]*>", x):
    a=dict(re.findall(r"(\w[\w-]*)=\"([^\"]*)\"", n.group(0)))
    if a.get("package")!=pkg: continue
    if pat.search(a.get("text","")) or pat.search(a.get("content-desc","")):
        l,t,r,b=map(int,re.findall(r"\d+",a["bounds"])); print((l+r)//2,(t+b)//2); break
' "$1" "$PKG" | read X Y
[ -z "$X" ] && { echo "no match in $PKG: $1"; exit 1; }
fi
if [ -n "$LONG" ]; then $ADB shell input swipe $X $Y $X $Y 800; else $ADB shell input tap $X $Y; fi
echo "tapped $1 at $X,$Y"
