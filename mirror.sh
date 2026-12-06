#!/bin/zsh
# Switches the projector's Miracast receiver on or off over ADB: ./mirror.sh on | off
# Miracast is a persistent system app, so "off" needs root: disabled + hidden, or it restarts at boot.
set -e
IP=${PROJECTOR_IP:-192.168.88.20}
P=com.droidlogic.miracast
export ANDROID_SERIAL=$IP:5555
adb connect $ANDROID_SERIAL >/dev/null
adb root >/dev/null 2>&1 || true
sleep 2; adb connect $ANDROID_SERIAL >/dev/null
case "$1" in
  on)  adb shell pm unhide $P >/dev/null; adb shell pm enable $P >/dev/null ;;
  off) adb shell pm disable $P >/dev/null; adb shell pm hide $P >/dev/null; adb shell "kill \$(pidof $P) 2>/dev/null" || true ;;
  *)   echo "usage: $0 on|off"; exit 1 ;;
esac
sleep 15; adb shell sync   # package state is written lazily; flush before any reboot
echo "Miracast $1"
