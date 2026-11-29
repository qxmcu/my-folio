<p align="center">
  <img src="docs/tellerium/logo.png" width="128" alt="Tellerium logo">
</p>

<h1 align="center">Tellerium Launcher</h1>

<p align="center">
  A liquid-glass home screen for Android.<br>
  <a href="https://github.com/qxmcu/my-folio/releases/latest"><img src="https://img.shields.io/github/v/release/qxmcu/my-folio?label=download" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
</p>

Tellerium is my take on [Folio](https://github.com/McCal-Codes/folio), an iOS-style launcher for Android. Folio does the
heavy lifting (home pages, widgets, App Library, Control Center, Dynamic Island, StandBy). Tellerium adds a layer of
glass and motion on top and fixes the things that bugged me.

## What's different

- **Glass icons** for every app, even ones without a monochrome icon, with a proper rim light instead of a flat outline.
- **Things react to touch.** Icons, widgets, folders and Control Center tiles squish under your finger and spring back.
- **Apps open from their icon.** A glass window grows out of the icon you tapped, Home sinks back, and it lands again
  when you come back.
- **Status pill you can swipe.** Up/down on the pill next to the dock flips between time & battery, what's playing,
  and your next event.
- **Control Center that actually toggles.** Wi-Fi, mobile data, airplane mode and Bluetooth switch in place
  (see Quick Toggles below). Hold a tile for networks and SIMs. It opens out of the status pill with a spring.
- **Smaller fixes:** search icons no longer swap around, App Library folders open properly, pages slide under the dock
  instead of being cut off, sheets reach the top of the screen, long app names fade instead of "…".

## Install

1. Grab the APK from [Releases](https://github.com/qxmcu/my-folio/releases/latest). You can check it against
   `SHA256SUMS.txt` from the same release.
2. Install it and pick **Tellerium** as your Home app.
3. Coming from Folio? Export a layout backup there and import it in Tellerium. It installs next to Folio, not over it.

Updates come through **Settings › General › Software Update** and install over the top, so your layout stays.
The same page also tells you when a new official Folio is out.

## Quick Toggles (no extra apps)

Android doesn't let normal apps flip Wi-Fi, mobile data or airplane mode. Tellerium gets around that by itself:
**Settings › General › Quick Toggles** walks you through turning on Wireless debugging and typing a pairing code into a
notification, once. After that Control Center switches stuff directly, and it starts back up on its own after a
restart (when you're on Wi-Fi). Already use [Shizuku](https://shizuku.rikka.app/)? That works too.

## Building it yourself

```sh
./gradlew :app:assembleRelease
```

Needs JDK 17 and the Android SDK (platform 37). Sign it with your own key by setting the four `FOLIO_RELEASE_*`
variables described in `app/build.gradle.kts`. The mod's own code is in the `Mod*.kt` files; everything else is Folio.
[MOD.md](MOD.md) explains how upstream updates get merged in.

## Credits

Built on [Folio](https://github.com/McCal-Codes/folio) by McCal (MIT). Go star it.
Quick Toggles use [libadb-android](https://github.com/MuntashirAkon/libadb-android) (Apache-2.0), Conscrypt (Apache-2.0) and BouncyCastle (MIT); Shizuku support uses [Shizuku-API](https://github.com/RikkaApps/Shizuku-API) (Apache-2.0).
Other third-party notices are in [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md).

## PS

the dynamic island is lowk trash ngl. i'd just turn it off (**Settings › General › Dynamic Island**) and get
[Dynamic Spot](https://play.google.com/store/apps/details?id=com.jamworks.dynamicspot) from the Play Store instead, it's way better.

---

<sub>This project is completely vibed, I built this for myself but a lot of my friends loved it and i thought it would be great to share on GitHub.</sub>
