# Romania VPN

An Android app with one button that gives the phone a Romanian IP. It uses WireGuard and a server file you add once.

**Install:** open the latest [release](../../releases/latest) on the phone and install `RomaniaVPN.apk`.

## Setup

1. Make a free account at [protonvpn.com](https://protonvpn.com) and sign in at [account.protonvpn.com/downloads](https://account.protonvpn.com/downloads).
2. Under **WireGuard configuration**, choose Android and a free server whose name starts with **RO**. Create and download the file.
3. In the app, tap **Choose the file**, pick it, then tap **Connect** and accept Android's question.

Any other WireGuard server in Romania works too, such as your own.

## What it does

- Refuses server files that Proton labels as another country, or that only carry part of the traffic.
- After connecting, asks Cloudflare (`cloudflare.com/cdn-cgi/trace`) which IP and country websites see, and warns if it isn't Romania. Nothing else is contacted.
- Doesn't claim to be connected until the server has replied. While it is on and the server is silent, traffic is blocked instead of leaking out with the normal IP.
- Has a quick settings button, and works with Android's **Always-on VPN** setting.
- Keeps the server file encrypted on the phone, out of backups.

The key that signs the app, `app/debug.keystore`, is in this public repo, so a signature alone doesn't prove where an APK came from. Only install it from this repo's releases.

Never commit a server file, because it holds your private key. `.gitignore` skips `.conf` files.

## Tests

`build.yml` runs the unit tests and publishes the APK. `emulator.yml` starts a WireGuard server and connects the app to it on an emulated phone.
