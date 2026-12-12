# T9Mini Browser

> **Status: Under Development**

A browser designed for non-touch Android T9 feature phones (Keitai, Sonim XP3 / XP3 Plus 5G, and compact `480×854` screens).

## Preview

Tested and captured on a **Sonim XP3 Plus 5G** (`480×854`):

| Speed Dial | Browsing | Menu | Tabs |
| :---: | :---: | :---: | :---: |
| ![Speed Dial](docs/screenshots/speed_dial.png) | ![Browsing](docs/screenshots/browsing.png) | ![Menu](docs/screenshots/menu.png) | ![Tabs](docs/screenshots/tabs.png) |

## Features

- **Pointer & Focus Modes**: Switch between a virtual mouse cursor and D-Pad link jumping.
- **T9 Keypad Controls**: Scroll with `2/8/4/6`, zoom with `5`, open link/image menus with `1` or long-press OK, and use `#`/`*` shortcuts (hold `#` or `*` to view the full list).
- **Small-Screen Layout**: Single-column reading mode, 3×3 Speed Dial (`1`–`9`), Night Mode (`System` / `ON` / `OFF`), and native softkey bar support (currently Sonim).
- **Basics Included**: Multiple tabs, unified Library (Bookmarks, History, Downloads), Find in Page, and multiple search engines.

## Todo

- [ ] Native softkey bar support for more T9 phones (Sharp, Kyocera, etc.)
- [ ] Custom search engines
- [ ] Bookmark import / export
- [ ] Customizable keypad shortcuts
- [ ] UI & keypad polish across more screen sizes and Android versions

## Build

Requires **JDK 21** (`.sdkmanrc` included) and Android SDK (`compileSdk 36`, `minSdk 22`).

```bash
./gradlew testDebugUnitTest assembleDebug
```
