# Tellerium Launcher (my-folio)

A small mod of [Folio](https://github.com/McCal-Codes/folio) that keeps the official app intact and adds liquid-glass
polish on top. The release build is called **Folio Liquid** (`com.mccal.folio.liquid`), so it installs beside the
official Folio instead of replacing it.

## What the mod changes

| # | Change | Where |
|---|---|---|
| 1 | Icons and widgets react to touch: a soft squish under the finger, a springy release, widgets lean a little with a swipe, and Home pages sit back slightly mid-swipe | `ModGlass.kt` (`liquidTouch`, `swipeGive`), `PressFeedback.kt`, `HomeWidgets.kt`, `LauncherScreen.kt`, library/folder/search icon rows |
| 2 | App open/close motion: Home zooms toward the tapped icon as an app opens and settles back out of it when you return | `ModLaunchMotion.kt`, hooks in `MainActivity.kt` |
| 3 | No hard line beside the Side Bar: pages slide on under the glass rail instead of being cut off | `LauncherScreen.kt` (pager padding and spacing) |
| 4 | Clear icons: a real glass tile (top-left light, fading rim) instead of a flat outline, and a proper white glyph for every app, drawn from its own icon when it has no monochrome layer | `ModGlass.kt` (`liquidGlassTile`, `ModGlyphs`), `LiveIcons.kt` |
| 5 | Search suggestions no longer show another app's icon when the list reorders | `LiveIcons.kt` (`AppIcon` keyed per app, glyph state reset), `Spotlight.kt` |
| 6 | Smoothness: the stale-state fix above, cheap draw code for every addition (cached brushes, no clip paths, no blur, graphics-layer only animation) and an R8 + baseline-profile release build | everywhere above |
| 7 | Control Center: glossier Clear look, a new **Liquid glass** look (Settings › Control Center › Look) with bright iOS-style "on" tiles, and liquid presses; layout unchanged and still fully editable | `TopPanels.kt`, `ControlCenterSettings.kt`, `ModGlass.kt` |
| 8 | Liquid presses across Control Center tiles, Home, dock, folders, App Library and search | as above |

Every addition respects Reduce Motion and Settings › Animation Speed.

## Staying up to date with official Folio

The fork keeps upstream's full history, so official updates merge in normally:

- **Automatic:** `.github/workflows/mod-sync-upstream.yml` checks upstream weekly and opens a pull request with the merge.
- **By hand:** `git remote add upstream https://github.com/McCal-Codes/folio && git fetch upstream && git merge upstream/main`.

Mod code lives in new files (`ModGlass.kt`, `ModLaunchMotion.kt`) plus short hooks marked `// mod` or `Mod:` in
upstream files, so merges rarely conflict. After a merge, run **Release Folio Liquid** from the Actions tab (it needs
the four secrets listed in `.github/workflows/mod-release.yml`). Folio's own Software Update then offers the new
build on the phone, because it reads this repository's releases.
