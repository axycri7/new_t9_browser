# T9Mini Browser

> **Status: Under Development**

A browser designed for non-touch Android T9 feature phones (Keitai, Sonim XP3 / XP3 Plus 5G, and compact `480×854` screens).

## Preview

Tested and captured on a **Sonim XP3 Plus 5G** (`480×854`):

| Speed Dial | Browsing | Menu | Tabs |
| :---: | :---: | :---: | :---: |
| ![Speed Dial](docs/screenshots/speed_dial.png) | ![Browsing](docs/screenshots/browsing.png) | ![Menu](docs/screenshots/menu.png) | ![Tabs](docs/screenshots/tabs.png) |

## Features

- **Dual Navigation Modes**: Switch between a free-moving virtual mouse pointer (`PTR`, click exact cursor tip with edge auto-scroll) and spatial D-Pad link focus (`FOC`).
- **Single-Column Reading**: Reflows web pages to fit narrow screens without horizontal scrolling.
- **T9 Keypad Controls**:
  - `2` / `8` / `4` / `6` scrolling, `5` quick zoom (Text Only / Whole Page), `1` or long-press OK for link/image menu, long-press Back to return to Speed Dial.
  - `#` / `*` shortcut chords (`#1` Address, `#2` Bookmarks, `#3` Find in Page, `#4` Speed Dial, `#5` History, `#7` Settings, `#8` Switch Pointer/Focus, `#9` Night Mode, `#0` Reload/Stop, `*#` Tabs, `*1` New Tab, `*4`/`*6` Switch Tab, `*8` Downloads, `**` Fullscreen). Hold `#` or `*` to view the shortcut sheet.
  - Supports native Sonim softkey bar and dedicated center softkey shortcuts (`Reload`/`Stop`, `URL`, `New Tab`).
- **Everyday Browsing**: 3×3 Speed Dial (`1`–`9`), up to 8 tabs (including background tabs), Bookmarks, History, Downloads (with image saving), website favicons, switchable search engines, smart HTTPS/HTTP fallback, and one-tap clear browsing data.

## Todo

- [x] Core browsing essentials (clear cache / cookies / history, switchable search engine, smart HTTPS + HTTP fallback, `tel:`/`mailto:`/`sms:` links, Page Info share & copy)
- [ ] Dedicated navigation bar & softkey adaptation for more T9 phones (e.g., Sharp, Kyocera, etc.)
- [ ] Bookmark import / export
- [ ] Customizable keypad shortcuts & more power-user features
- [ ] Further UI & keypad refinements across different screen sizes and Android versions

## Build

Requires **JDK 21** (`.sdkmanrc` included) and Android SDK (`compileSdk 36`, `minSdk 22`).

```bash
./gradlew testDebugUnitTest assembleDebug
```
