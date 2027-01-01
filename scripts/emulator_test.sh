#!/usr/bin/env bash
# Starts a throwaway WireGuard server on the build machine, then runs the app against it on the emulator.
set -uo pipefail
mkdir -p results
exec > >(tee results/emulator.log) 2>&1

APP=com.charnagea.romaniavpn
server_key=$(wg genkey); client_key=$(wg genkey)
server_pub=$(echo "$server_key" | wg pubkey); client_pub=$(echo "$client_key" | wg pubkey)
other_pub=$(wg genkey | wg pubkey)

sudo ip link add wgtest type wireguard
# Ubuntu only lets wg read files in this folder.
key_file=/etc/wireguard/test.key; echo "$server_key" | sudo tee "$key_file" > /dev/null
sudo wg set wgtest listen-port 51820 private-key "$key_file" peer "$client_pub" allowed-ips 10.2.0.2/32 || exit 1
sudo rm "$key_file"
sudo ip addr add 10.2.0.1/24 dev wgtest
sudo ip link set wgtest mtu 1380 up
sudo sysctl -qw net.ipv4.ip_forward=1
out=$(ip route show default | awk '{print $5; exit}')
sudo iptables -t nat -A POSTROUTING -s 10.2.0.0/24 -o "$out" -j MASQUERADE
sudo iptables -I FORWARD -i wgtest -j ACCEPT
sudo iptables -I FORWARD -o wgtest -j ACCEPT
sudo iptables -t mangle -A FORWARD -p tcp --tcp-flags SYN,RST SYN -j TCPMSS --clamp-mss-to-pmtu

# 10.0.2.2 is the build machine as seen from the emulator.
conf() { printf '[Interface]\n# Key for test\n# VPN Accelerator = on\nPrivateKey = %s\nAddress = 10.2.0.2/32\nDNS = 1.1.1.1\n\n[Peer]\n# RO-FREE#1\nPublicKey = %s\nAllowedIPs = 0.0.0.0/0, ::/0\nEndpoint = 10.0.2.2:51820\n' "$client_key" "$1"; }
good=$(conf "$server_pub" | base64 -w0)
dead=$(conf "$other_pub" | base64 -w0)

adb install -r -g app/build/outputs/apk/debug/app-debug.apk
adb install -r -g app/build/outputs/apk/androidTest/debug/app-debug-androidTest.apk
# Says yes to Android's VPN question. Right after an install the setting doesn't always stick, so check it.
allow_vpn() {
  for i in $(seq 10); do
    adb shell appops set $APP ACTIVATE_VPN allow; sleep 2
    adb shell appops get $APP ACTIVATE_VPN | tee /dev/stderr | grep -q 'ACTIVATE_VPN: allow' && return
  done
}
sleep 10; allow_vpn
adb logcat -c

fail=0
adb shell am instrument -w -e good "$good" -e dead "$dead" $APP.test/androidx.test.runner.AndroidJUnitRunner | tee results/tests.txt
grep -q '^OK (' results/tests.txt || fail=1
adb pull /sdcard/Android/data/$APP/files/screens results/ || true

echo "--- traffic through the test server"
sudo wg show wgtest transfer | awk '{print "received", $2, "sent", $3}'
keep_log() { adb logcat -d | grep -E "RomaniaVPN|WireGuard|TunnelTest|AndroidRuntime|FATAL" > "results/logcat-$1.txt"; }

echo "--- quick settings button, in the real app"
adb shell am force-stop $APP
allow_vpn
adb shell cmd statusbar add-tile $APP/.VpnTile
adb shell cmd statusbar expand-settings; sleep 4
adb exec-out screencap -p > results/tile-off.png
adb shell cmd statusbar click-tile $APP/.VpnTile
sleep 12
adb exec-out screencap -p > results/app-after-tile.png
adb shell dumpsys connectivity | grep -m3 -E 'VPN.*CONNECTED|type: VPN' || { echo "TILE DID NOT CONNECT"; fail=1; }
adb shell cmd statusbar expand-settings; sleep 3
adb exec-out screencap -p > results/tile-on.png
adb shell cmd statusbar click-tile $APP/.VpnTile
sleep 4
adb exec-out screencap -p > results/tile-off-again.png
adb shell cmd statusbar collapse
if adb shell ip addr show tun0 2>/dev/null | grep -q 10.2.0.2; then echo "TILE DID NOT DISCONNECT"; fail=1; fi

keep_log tests

echo "--- Android's always-on setting starts it after the app is killed"
adb shell settings put secure always_on_vpn_app $APP
adb shell am force-stop $APP
adb reboot; adb wait-for-device
for i in $(seq 60); do [ "$(adb shell getprop sys.boot_completed 2>/dev/null | tr -d '\r')" = 1 ] && break; sleep 3; done
sleep 30
adb shell ip addr show tun0 2>/dev/null | grep 10.2.0.2 && echo "always-on works" || { echo "ALWAYS-ON NOT UP"; fail=1; }
adb shell am start -n $APP/.MainActivity; sleep 5
adb exec-out screencap -p > results/after-restart.png

keep_log restart
echo "fail=$fail"
exit $fail
