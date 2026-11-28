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

- **Universal Media Controls:** Hooks into Android's `MediaSessionManager` via `NotificationListenerService` so it works with Spotify, YouTube Music, Apple Music, Pocket Casts, VLC, Auxio, Symfonium, Plexamp, InnerTune/Metrolist, browser audio, and more.
- **Contextual Headphone / Audio Detection:** Automatically surfaces your music & podcast apps the moment wired headphones, USB DACs, or Bluetooth audio devices connect (`AudioDeviceCallback`).
- **Auto-Discovery + Full App Picker:** Auto-detects installed audio apps via `CATEGORY_APP_MUSIC` and `MediaBrowserService`, and lets you search, pin, and reorder *any* installed app.
- **Responsive Layouts (All Options Included):**
  - `Auto (Responsive)` — adapts smoothly between `4×1` compact and `4×2` full cards as you resize
  - `Compact (4×1)` or `Full (4×2)` forced modes
- **ASCII Album Art Engine:**
  - **Styles:** Block Shade (`░▒▓█`), Classic ASCII (`@#*+.`), Braille Dots (`⣿`), or Hidden
  - **Color Modes:** Material You Monochrome or Full-Color ASCII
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
3. Download **`MonoDeck-debug-apk`** (ready to sideload directly onto your Android phone!).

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
