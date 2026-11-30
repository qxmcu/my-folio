<p align="center">
  <img src="docs/tellerium/logo.png" width="128" alt="Tellerium logo">
</p>

<h1 align="center">Tellerium Launcher</h1>

<p align="center">
  A liquid-glass home screen for Android.<br>
  <a href="https://github.com/qxmcu/tellerium/releases/latest"><img src="https://img.shields.io/github/v/release/qxmcu/tellerium?label=download" alt="Latest release"></a>
  <img src="https://img.shields.io/badge/Android-12%2B-3DDC84" alt="Android 12+">
</p>

Tellerium is my take on [Folio](https://github.com/McCal-Codes/folio), an iOS-style launcher for Android. Folio does the
heavy lifting (home pages, widgets, App Library, Control Center, Dynamic Island, StandBy). Tellerium adds a layer of
glass and motion on top and fixes the things that bugged me.

<p align="center">
  <img src="docs/tellerium/screenshots/home.jpg" width="160" alt="Home screen with glass icons, widgets and the side bar">
  <img src="docs/tellerium/screenshots/now-playing.jpg" width="160" alt="Status pill showing the music player">
  <img src="docs/tellerium/screenshots/control-center.jpg" width="160" alt="Control Center">
  <img src="docs/tellerium/screenshots/app-library.jpg" width="160" alt="App Library with its dock">
  <img src="docs/tellerium/screenshots/today.jpg" width="160" alt="Today view">
</p>

## What's different

- **Glass icons** for every app, even ones without a monochrome icon, with a proper rim light instead of a flat outline.
- **Things react to touch.** Icons, widgets, folders and Control Center tiles squish under your finger and spring back.
- **Apps open from their icon.** A glass window grows out of the icon you tapped, Home sinks back, and it lands again
  when you come back.
- **Status pill you can swipe.** Up/down on the pill next to the dock flips between time & battery, what's playing,
  and your next event.
- **Control Center out of the pill.** It opens out of the status pill with a spring and closes back into it.
  Hold a tile for networks and SIMs.
- **A little music player in the pill.** Swipe the pill to Now Playing for the cover over a blurred backdrop, a
  waveform that moves with the music, and stacked previous / play / next.
- **A dock for the App Library.** Search, arrange the library's folders and the apps in them, and switch to the A–Z list;
  the status pill can step aside there too. Both are in Settings › Search & App Library.
- **Style codes.** Settings › General › Backup › Style Code turns your whole look (and, if you like, where your apps
  sit) into one line you can share. Paste someone's code to get their setup; Undo puts yours back.
- **Easy on the battery.** Little looping animations step a dozen times a second instead of at 120 Hz, nothing polls
  while the screen is off, notifications are read once per change (not six times), and Battery Saver turns the extra
  motion off.
- **iOS-style motion.** Apps open out of their icon over about half a second, Settings pages push and pop, the dock
  steps aside for the App Library, and dragging icons and widgets stays smooth.
- **Smaller fixes:** search icons no longer swap around, App Library folders open properly, pages slide under the dock
  instead of being cut off, sheets reach the top of the screen, long app names fade instead of "…".

## Install

1. Grab the APK from [Releases](https://github.com/qxmcu/tellerium/releases/latest). You can check it against
   `SHA256SUMS.txt` from the same release.
2. Install it and pick **Tellerium** as your Home app.
3. Coming from Folio? Export a layout backup there and import it in Tellerium. It installs next to Folio, not over it.

Updates come through **Settings › General › Software Update** and install over the top, so your layout stays.
The same page also tells you when a new official Folio is out.

## Quick Toggles (experimental)

Android doesn't let normal apps flip Wi-Fi, mobile data or airplane mode, so Control Center normally just opens
Android's own panels for those. **Settings › General › Quick Toggles** tries to get around that (pairs with Wireless
debugging once and runs a little helper), and **Toggle in Control Center** right under it turns the whole thing on or
off. It's off by default.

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

also the quick toggles / shizuku stuff is trash rn, it barely works. just leave **Toggle in Control Center** off and
control center opens android's normal panels like it should.

---

<sub>This project is completely vibed, I built this for myself but a lot of my friends loved it and i thought it would be great to share on GitHub.</sub>
