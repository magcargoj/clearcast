# ClearCast

A minimal, car-friendly, open-source Android podcast player built for people who just want to subscribe, listen, and stay in control—without bloat, cloud accounts, ads, or buried menus.

[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-blue.svg)](LICENSE)
[![GitHub Release](https://img.shields.io/github/v/release/magcargoj/clearcast)](https://github.com/magcargoj/clearcast/releases/latest)

---

## Features

- **Car-First Main Player**: Oversized **`-1m`**, **`Play/Pause`**, and **`+1m`** buttons on a high-contrast dark screen, plus full lock-screen & Bluetooth steering-wheel media controls.
- **Granular Speed & Audio Controls**: Adjust playback speed from **0.50x to 3.00x in 0.05x steps** (with pitch preservation, global or per-show override), plus **Trim Silence** and **Volume Boost** for road noise.
- **Swipeable Show Notes with Clickable Timestamps**: Swipe left on the Player screen (or tap **Notes**) to read full show notes and tap any `MM:SS` / `H:MM:SS` timestamp to jump right to that moment.
- **Individual Episode Artwork**: Prioritizes episode-specific RSS artwork (`itunes:image`, `media:thumbnail`, `media:content`, `podcast:images`) and embedded MP3 ID3 cover art, falling back to show artwork.
- **Smart Auto-Downloads & Full Back Catalog**: Subscribing automatically downloads only the **most recent episode** on Wi-Fi, while indexing all past episodes for manual on-demand downloads.
- **Auto-Delete After Listening**: Automatically deletes local audio files when an episode finishes (or is marked played) and advances to the next queued episode.
- **Flexible Sorting & One-Tap Queueing**: Filter by **Queue**, **Saved**, **Unplayed**, **All**, or a specific show; sort by **Date**, **Length**, **Show**, or **Title**; and replace or append the sorted list to **Up Next** in one tap.
- **Zero Lock-In**: Search podcasts by name, paste direct/private RSS URLs, and import/export **OPML** files (including Pocket Casts exports).
- **100% Free & Open Source**: No accounts, no tracking, no ads, and no proprietary Google Play Services dependencies.

---

## Screenshots

<p align="center">
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/1_player.png" width="18%" alt="Car-first Now Playing screen" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/2_speed.png" width="18%" alt="Granular 0.05x speed and audio sheet" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/3_notes_timestamps.png" width="18%" alt="Swipeable show notes with clickable timestamps" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/4_episode_detail.png" width="18%" alt="Episode detail sheet with show notes" />
  <img src="fastlane/metadata/android/en-US/images/phoneScreenshots/5_episodes_queue.png" width="18%" alt="Up Next queue and episode sorting" />
</p>

---

## Install

### Option 1: Obtainium (Recommended for Automatic Updates)
1. Install [Obtainium](https://obtainium.imranr.dev/) on your Android phone.
2. Tap **Add App** and paste:
   ```text
   https://github.com/magcargoj/clearcast
   ```
   Or use this direct Obtainium link on your phone:
   **[Add ClearCast to Obtainium](https://apps.obtainium.imranr.dev/redirect?r=obtainium://add/https://github.com/magcargoj/clearcast)**

### Option 2: Direct APK Download
Download the latest signed APK from [**GitHub Releases**](https://github.com/magcargoj/clearcast/releases/latest) (each release includes a `.sha256` checksum).

### Option 3: F-Droid / IzzyOnDroid
ClearCast is built with 100% FOSS dependencies and Fastlane metadata ready for F-Droid and IzzyOnDroid. See [DISTRIBUTION.md](DISTRIBUTION.md) for repo submission status and recipes.

---

## Build from Source

Requirements: **JDK 17** and Android SDK (`compileSdk 35`, `minSdk 26`).

```bash
./gradlew testDebugUnitTest assembleDebug
```

For an unsigned release APK (e.g., F-Droid source builds):

```bash
./gradlew assembleRelease
```

---

## License

ClearCast is licensed under the **GNU General Public License v3.0 (GPL-3.0-only)** — see [LICENSE](LICENSE) for full details.

Anyone is free to use, study, share, and improve ClearCast, and any distributed modifications must remain open-source under the same GPLv3 license.
