# Orbit Android — development source (not an APK)

Native Android port of Orbit MyIP. Stable Chrome only (`com.android.chrome`); other apps are not in the VPN allow-list. No login or API key. Uses Android VpnService and upstream HevSocks5Tunnel 2.20.0 as its packet-to-SOCKS5 engine (MIT license; see https://github.com/heiher/hev-socks5-tunnel). The library is not bundled: fetch_engine.py downloads it and checks its published SHA-256. Preserve the upstream license when distributing.

## Build on a computer

Requires JDK 17, Gradle 8.9, Android SDK platform 35/build-tools 35.0.0, Python 3 and network access. In the project root:

```
python3 fetch_engine.py
gradle :app:assembleDebug
```

APK output: `app/build/outputs/apk/debug/app-debug.apk`. Or open the project in Android Studio with Gradle 8.9 configured, fetch the engine first, then build the debug APK. A manual GitHub Actions workflow is included: upload the contents of this directory into a repository (including .github), run Build Orbit debug APK, download its artifact. No build was run here.

## Usage and limitations

Install the resulting APK on Android 8+; enter authorised unauthenticated SOCKS5 IPv4:port endpoints, one per line. Or explicitly import untrusted public SOCKS5 candidates from Orbit's original ProxyScrape feed for isolated, non-sensitive testing. This is not a security-vetted proxy pool; do not route a normal signed-in Chrome profile through it. HTTP-only proxies from the desktop feed are not supported. The app does not operate its own VPN servers.

Tap Connect Chrome and accept Android's required VPN permission. The app checks an endpoint's external IP before starting the tunnel and labels that as an endpoint test, not proof of Chrome connectivity. Use Verify in Chrome to check the real result independently, then rotate and check again. Manual or timed rotation only (0 = manual, 1–60 minutes); Android Chrome does not expose desktop extension page-refresh events to this VPN. Existing flows may break during a rotation. The app attempts to keep the TUN interface in place during rotation, but is NOT a verified kill switch: Android may remove it if the service stops, and DNS/IPv6/UDP handling has not been runtime tested. Public SOCKS5 servers may lack UDP support; DNS/QUIC or sites may fail. Mapped DNS is configured, not verified. Chrome can cache DNS across a rotation. Disconnect explicitly to restore ordinary Chrome networking.

## Validation status

No Android compiler, SDK, emulator, native library, or network downloads were available in the creation environment. Source files and manifest are packaged; compilation, installation, tunnel behavior, IP changes and leak resistance are all unverified. Treat as a development starting point, not a production VPN.
