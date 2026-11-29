# MonoDeck

```text
┌─[ ♪ SPOTIFY ]──────────────[APPS]─┐
│ ▓▓▒░  Midnight City               │
│ ▒░▓▓  M83                         │
│ ▓▓▓░  [█████░░░░░] 02:14          │
├───────────────────────────────────┤
│   [ << ]    [ || ]    [ >> ]      │
└───────────────────────────────────┘
```

**MonoDeck** brings Niagara Launcher's contextual music widget and plug-and-play audio app launcher to **any Android home screen launcher** (Pixel Launcher, Nova, Lawnchair, One UI, Smart Launcher, etc.) — styled as a crisp **ASCII / TUI widget** powered by **Material You** dynamic colors.

## Features

- **Universal Media Controls & Multi-Session Switcher:** Hooks into Android's `MediaSessionManager` via `NotificationListenerService` with 1-tap `[⇄]` header cycling between multiple open players (Spotify, YT Music, Smart Audiobook Player, Podcastify, VLC, etc.).
- **Contextual Headphone / Bluetooth Dock & Output Switcher:** Automatically reveals an integrated Music Apps dock inside the `4×2` player when wired, USB, or Bluetooth audio connects, displays Bluetooth battery `%` (`[◈ BUDS 85%]`), and opens Android's native Audio Output Switcher on tap.
- **Smart Audiobook & Podcast Mode:** Automatically surfaces playback speed (`1.6x`) and switches skip buttons to rewind/forward labels (`[-15s]` / `[+30s]` / `[↺]` / `[↻]`) for seek-only players.
- **Flexible App Dock:** Choose between **App Icons**, **Material Icons**, **Icon + Text**, or **ASCII Text**, and sort by custom pinned order or **Most Recently Used** automatically.
- **Album Art & Retro Typography:**
  - **Art Styles:** Block Shade (`░▒▓█`), Classic ASCII (`@#*+.`), Braille Dots (`⣿`), Half-Block Pixel Art (`▀▄`), Actual Thumbnail (`img`), or Hidden
  - **Resolution & Color:** Retro / High / Ultra detail in Material You Monochrome or Full Color
  - **Fonts & Equalizer:** System Mono, JetBrains Mono, IBM Plex Mono, or VT323 CRT + pulsing ASCII equalizer (`▁▄█▆`)
- **Per-Widget Independent Profiles:** Customize multiple placed widgets independently (e.g., a `4×1` stealth bar on your main screen and a `4×2` full dock on another).
- **Material You Dynamic Theming:**
  - Follows Android 12+ wallpaper colors automatically (or extracts a readable accent color from the playing album art)
  - Solid, Translucent, Subtle Frost, or Transparent Wireframe backgrounds
  - Single (`┌─┐`), Rounded (`╭─╮`), Double (`╔═╗`), and Pure ASCII (`+-+`) frame borders
- **Niagara-Inspired Idle Modes:**
  - `Always Show Music Apps` — zero wasted space; apps sit ready until media plays
  - `Minimal Idle Frame` — compact idle prompt that flips to apps on tap or headphone connect
  - `Stealth` — transparent when idle; wakes up when headphones connect or audio starts
- **Live Interactive Preview:** Test every layout, ASCII style, border, and state right inside the MonoDeck companion app.

## Download / Build

### From GitHub Actions (No Local Android SDK Needed)
1. Open the **Actions** tab in this repository.
2. Click the latest **Build MonoDeck APK** workflow run.
3. Download **`MonoDeck-release-apk`** (`MonoDeck-release.apk` — signed, R8-optimized, and ready to install directly on your Android phone!).

### Build Locally
Requires **JDK 17** and Android SDK (API 34):

```bash
./gradlew testDebugUnitTest assembleDebug
```

The debug APK will be at `app/build/outputs/apk/debug/app-debug.apk`.

## Setup on Android

1. Install `MonoDeck-debug.apk`.
2. Open **MonoDeck** and tap **Grant Access** to enable **Notification Access** (required by Android for universal media session controls).
3. Tap **Add Widget** (or long-press your home screen → Widgets → **MonoDeck ASCII Music**).
4. Resize to `4×1` or `4×2`, plug in your headphones, and enjoy!

## License

MIT License — see [LICENSE](LICENSE).
