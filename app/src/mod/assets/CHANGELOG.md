# Tellerium Launcher

What's new in each Tellerium build. Tellerium is built on Folio by McCal; Folio's own changelog is on its GitHub.

## [0.7.0-beta.6.17] - 2026-11-30

### Changed
- **Easier on the battery in everyday use:** the island and Music widget now read your notifications once per change instead of six times, so apps that update their notification every second (downloads, navigation, music) no longer keep Tellerium busy in the background. During a call the island stops redrawing on every update, the charging ring's drift and StandBy's sweeping second hand step 30 times a second instead of at the screen's full rate, and Home checks for a fold less often while it sits still. Every animation is still there.

## [0.7.0-beta.6.16] - 2026-11-29

### Fixed
- **The App Library's dock sits in the Side Bar:** a column under the status pill, right where the Home dock is, sliding in from the edge as you swipe to the library, instead of a bar across the bottom over the folders. With Hide Status Pill in App Library on, it glides up to the middle of the rail.

## [0.7.0-beta.6.15] - 2026-11-29

### Added
- **A dock for the App Library:** swipe to the App Library and a glass dock takes the Home dock's place, with Search, Folders (put the library's folders in your order), Apps (put the apps inside a folder in your order) and List (switch between folders and the A to Z list). Reset goes back to the automatic order. Turn it off in Settings › Search & App Library › Library Dock.
- **Hide Status Pill in App Library** (Settings › Search & App Library): the pill slides away on the App Library, the library widens into its room, and the library dock moves to the middle.
- **The pill's waveform wears the cover's colors:** its bars take the song's colors from the album art, drifting across as it plays and easing to the next song's.
- **A moving wave in Control Center's progress line:** the played part ripples while the song plays and settles to a line on pause.

### Fixed
- **Next and previous work again** in Control Center and the pill (play and pause keep working).

## [0.7.0-beta.6.14] - 2026-11-29

### Added
- **Style codes:** Settings › General › Backup › Style Code. Create Code turns your whole look (grid, sizes, spacing, icons, glass, Control Center, motion) into one line to copy or share; switch on Include app layout to add where your apps sit. Use a Code takes on someone else's look, optionally moving your apps too (apps you don't have are skipped, nothing lands under your widgets), and Undo Last Code puts yours back. Widgets, hidden apps and anything personal are never in a code.
- **A real player in the status pill:** swipe the pill to Now Playing for the cover over a blurred backdrop, title and artist, a waveform that moves with the music, and previous, play and next stacked down the middle. The pill grows into it and shrinks back as you swipe.

### Fixed
- **Pause works, in Control Center and the pill:** a tap now asks the player to pause or play outright, from its live state, instead of sending a toggle key some players took twice (pausing and resuming at once) or held back. The button flips the moment you tap.
- **Today's Edit button no longer sits on the page dots:** Today's scrolling ends above them and fades out there.

### Changed
- **Control Center's progress line glides** with the song instead of stepping once a second, springs to a new place after a seek, and swells under your finger while you scrub.
- **Settings feels like iOS:** pages push in from the right and slide back on Back, and a row's icon gives under your finger.

### Also new since 0.7.0-beta.6.12 (from 6.13)
- **Much easier on the battery, Battery Saver or not:** looping animations step a dozen times a second instead of at 120 Hz, the overlay stops checking with the screen off, and fewer writes in the background.
- **Home stays still when the keyboard opens or closes** for search.
- **The dock fades away for the App Library**, which takes its room, and fades back as you swipe home.
- **Smoother dragging** of icons and widgets; a second finger no longer drops what you carry.
- **Softer, more iOS-like motion**, including a slower app-open zoom.
- **Updates are credited to qxmcu.**

## [0.7.0-beta.6.13] - 2026-11-29

### Changed
- **Much easier on the battery, with Battery Saver off too:** music bars, the Control Center wave and the status ring's "searching" and low-battery loops step a dozen times a second instead of at the screen's full 90 or 120 Hz, so the display can drop to its low rate and the phone sleeps between frames, over Home and over other apps. The overlay's full-screen check sleeps while the screen is off (music used to keep it waking the phone twice a second), and Home's crash checkpoint writes every 2 minutes instead of every 30 seconds.
- **Smoother, more iOS-like motion:** opening an app grows its window out of the icon over about half a second and the app fades and grows in, closing lands softly, and sheets, panels, menus and settles use gentler springs.
- **The dock steps aside for the App Library:** it fades and slides away as you swipe to the library, which takes its room, and fades back in step with the swipe home.
- **Updates are credited to qxmcu**, who makes Tellerium (Folio stays credited to McCal in Credits).

### Fixed
- **Home no longer shifts when the keyboard opens or closes:** swiping up to search left the grid sliding up and back down behind the blur.
- **Dragging is smoother:** moving an icon or widget no longer redraws all of Home on every finger move, a second finger no longer drops what you're carrying, and a widget picked up mid-press eases back instead of jumping.
- **Edit buttons line up:** Undo and Redo sit centered under Edit where they wrap, and a button's icon and label no longer touch.

## [0.7.0-beta.6.12] - 2026-11-29

### Fixed
- **Music buttons in Control Center work:** play, pause, next and previous reach the player even after the app swaps its session, the same way headphone buttons do. The status pill's buttons too.

### Changed
- **Easier on the battery:** Battery Saver turns Tellerium's extra motion off, the status pill checks your calendar every 15 minutes instead of every minute, and with Toggle in Control Center off nothing extra starts with the app or at boot.

## [0.7.0-beta.6.11] - 2026-11-29

### Added
- **Toggle in Control Center switch:** Settings › General, under Quick Toggles. Off (the default) means Control Center opens Android's own panels and nothing runs in the background.

## [0.7.0-beta.6.10] - 2026-11-29

### Fixed
- **Control Center toggles actually toggle:** the helper checks what's on and flips it (Android doesn't let apps read those settings anymore), and if the helper isn't running a tap starts it again by itself.
- **Wi-Fi and mobile data tiles show the real state:** on means switched on, and they update right after you tap.

## [0.7.0-beta.6.9] - 2026-11-29

### Fixed
- **Quick Toggles helper keeps running:** Android 14 and later closed it the moment setup finished. It now moves out of the setup session first, like Shizuku does, so it stays up.

## [0.7.0-beta.6.8] - 2026-11-29

### Fixed
- **Quick Toggles starts more reliably:** if Tellerium can't find Wireless debugging by itself it searches on its own, tries your Wi-Fi address too, and lets you type the port. It also tries a second way to start its helper.
- **Details when it can't start:** the setup screen shows what happened at each step, with Copy details.
- **Start over:** wipes the pairing and goes back to step 1, for when a setup didn't take.

## [0.7.0-beta.6.7] - 2026-11-29

### Fixed
- **Quick Toggles setup has its own screen:** it stays put while you get the code, opens Wireless debugging side by side where your phone allows it, asks for notifications so the code box shows up, and takes the port too if Tellerium can't find it.
- **Search pull-down is smooth again:** back to the cached blur, with Home just easing back a little.

## [0.7.0-beta.6.6] - 2026-11-29

### Added
- **Set up toggles inside Tellerium:** Settings › General › Quick Toggles walks you through turning on Wireless debugging and pairing once, then Wi-Fi, mobile data, airplane mode and Bluetooth flip straight from Control Center. No other app, no computer.
- **Dynamic Island switch:** Settings › General turns the whole island off in one go.

### Fixed
- **Status pill:** swiping down on it no longer opens Control Center, and it always has its three pages.
- **Control Center closes faster:** it snaps back into the pill without hanging around.
- **What's New:** shows Tellerium's own notes instead of Folio's.

## [0.7.0-beta.6.5] - 2026-11-29

### Added
- **Tellerium Launcher:** new name and a liquid-glass icon.
- **Swipeable status pill:** time and battery, Now Playing, your next event.
- **Control Center opens out of the pill:** with a springy feel, and goes back into it.
- **Official Folio updates:** Software Update also says when McCal ships a new Folio.

### Changed
- **Smoother search pull-down:** the blur fades in with your finger and Home moves with it.
- **Better Clock and Date widgets:** your city and next alarm, your next event.
- **Long app names fade out:** no more "…" against the edge.

## [0.7.0-beta.6.4] - 2026-11-28

### Fixed
- **Window switcher:** no dark-edged copy of Home when you drag Home into it.

## [0.7.0-beta.6.3] - 2026-11-28

### Changed
- **App opening:** dark glass instead of the icon's colour, smoother open and close.

## [0.7.0-beta.6.2] - 2026-11-28

### Added
- **Apps grow out of their icon:** Home sinks back and dims while an app opens.
- **Control Center toggles in place:** hold a tile for networks and SIMs.

### Fixed
- **App Library:** tiles open their folder, small icons aren't cut, no fade at the top.
- **Sheets reach the top of the screen.**

## [0.7.0-beta.6.1] - 2026-11-28

### Added
- **Liquid-glass icons:** a real glyph for every app and a proper rim light.
- **Everything reacts to touch:** icons, widgets, folders and Control Center tiles.
- **Liquid glass look for Control Center.**

### Fixed
- **Search icons swapping around.**
- **The hard line beside the dock.**
