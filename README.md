<p align="center">
  <a href="https://github.com/Floflorean/sticker-studio/releases/download/latest/Sticker-Studio.apk">
    <picture>
      <source media="(prefers-color-scheme: dark)" srcset="screenshots/header-dark.svg" />
      <source media="(prefers-color-scheme: light)" srcset="screenshots/header-light.svg" />
      <img src="screenshots/header-light.svg" alt="Sticker Studio — Offline WhatsApp sticker maker. Download APK" width="100%" />
    </picture>
  </a>
</p>

<div align="center">

[![Android](https://img.shields.io/badge/Android-10%2B-3DDC84?style=flat-square&logo=android&logoColor=white)](https://github.com/Floflorean/sticker-studio/releases/latest)
[![Kotlin](https://img.shields.io/badge/Kotlin-Jetpack%20Compose-7F52FF?style=flat-square&logo=kotlin&logoColor=white)](https://developer.android.com/compose)
[![Offline](https://img.shields.io/badge/Network-No%20Internet%20Permission-0F1215?style=flat-square)](#privacy--permissions)
[![License: GPL v3](https://img.shields.io/badge/License-GPLv3-10B981?style=flat-square)](LICENSE)

<br />

<p align="center">
  <img src="screenshots/home-dark.png" alt="Sticker Studio AMOLED Dark Home" width="250" />
  &nbsp;&nbsp;
  <img src="screenshots/pack-dark.png" alt="Sticker Studio Pack Grid" width="250" />
  &nbsp;&nbsp;
  <img src="screenshots/home-light.png" alt="Sticker Studio Light Theme" width="250" />
</p>

</div>

---

## Why Sticker Studio?

Most sticker maker apps on Android bury simple cropping and animated stickers behind ads, trackers, and subscriptions. Sticker Studio runs 100% locally on your device using Google's bundled `libwebp` 1.6.0 encoder, with zero accounts, zero analytics, and zero network permissions.

## Features

- **Borderless AMOLED & Light themes**: Pure-black AMOLED mode (`#000000`) and clean Light mode (`#F5F5F7`) with an animated sky toggle and single-mount GPU radial reveal. Stickers sit cleanly on tonal surfaces without noisy white checkerboard borders.
- **Interactive on-canvas cropper**: Drag corners, edges, or pan the crop box directly on a fixed top canvas (never fights scrolling). Supports **Free** and pixel-locked **1:1 Square** modes plus **Rotate 90°**.
- **Static & animated stickers**: Import photos, GIFs, WebPs, and short MP4 videos from Android's native Photo Picker (`PickMultipleVisualMedia`). Compatible 512×512 WebP files are preserved byte-for-byte without re-encoding.
- **Photo & animation tools**: Manual erase/restore brush, draggable text with color swatches and auto-contrasting stroke, fast circular white outline (up to 4× faster than naive dilation), loop trimming with `3s` / `5s` / `10s` / `Full` presets, and grouped undo/redo.
- **`.wastickers` import & export**: Open `.wastickers` or `.zip` packs straight from your file manager, Share sheet, or the in-app picker (including archives with leading-`/` entries on Android 14+). Auto-splits packs over 30 stickers, reads `title.txt` / `author.txt` / `contents.json`, and exports single packs or an **Export all** backup `.zip` straight to Google Drive or Downloads.
- **Organize effortlessly**: Unlimited **Unpacked** inbox and **Archived** folder (never pushed to WhatsApp), single-sticker or multi-select **Move between packs**, **Archive / Unarchive**, and custom **Author / publisher** metadata.
- **120Hz R8 release build**: Minified with R8 full mode, debounced off-main-thread editor persistence, zero-copy 0° rotations, and fast native `libwebp` pixel conversion.

## Install

1. Download the latest [**Sticker-Studio.apk**](https://github.com/Floflorean/sticker-studio/releases/download/latest/Sticker-Studio.apk).
2. Open the `.apk` on your Android phone (Android 10 / API 29 or newer).
3. Allow installing from your browser or file manager if prompted.

> **Note on existing test builds:** Release builds use package ID `com.stickerstudio` (debug builds use `com.stickerstudio.test`). If you're moving from an older debug build, use **Export all** first and re-import the backup `.zip` / `.wastickers` packs into v2.0.0.

## Privacy & Permissions

- **Zero network access**: `android.permission.INTERNET` is not declared anywhere in `AndroidManifest.xml`. Everything is decoded, edited, and encoded offline on your phone.
- **System pickers only**: Media selection uses Android's built-in Photo Picker, and `.wastickers` import/export uses the Storage Access Framework.
- **Read-only WhatsApp provider**: Exposes only packs you explicitly add via WhatsApp's `com.whatsapp.sticker.READ` permission with canonical-path checks.
- **Safe `.wastickers` extraction**: Rejects `..` path traversal, null bytes, oversized entries (>20 MB), and archives exceeding 150 MB uncompressed.

## Build from Source

Requires **JDK 17**, Android SDK 35, NDK `27.0.12077973`, and CMake `3.22.1`:

```bash
git clone https://github.com/Floflorean/sticker-studio.git
cd sticker-studio
./scripts/setup.ps1   # Windows bootstrap into .tools/
./scripts/build.ps1   # Builds R8 release APK to deliverables/Sticker-Studio.apk
```

By default, local release builds fall back to debug signing so anyone can compile and sideload an installable 120Hz R8 APK without provisioning a keystore.

## Credits

Forked and redesigned from [projectGloria/Whatsapp-Sticker-Maker](https://github.com/projectGloria/Whatsapp-Sticker-Maker) (bundled `libwebp` 1.6.0 and Glide's GIF decoder; see [THIRD_PARTY_NOTICES.md](THIRD_PARTY_NOTICES.md)).

## License

Licensed under the [GNU General Public License v3.0](LICENSE).
