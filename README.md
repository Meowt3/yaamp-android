<p align="right">
  <strong>🇬🇧 English</strong> &nbsp;|&nbsp; <a href="README.ru.md">🇷🇺 Русский</a>
</p>

# yaamp-android

An independent, unofficial Android fork of **[Andamp / Alpaca](https://github.com/mattijsf/andamp)** integrating **Yandex Music** (including Lossless FLAC playback) through Andamp's native `ExtraSource` / `PlaybackBackend` / `BrowseSource` architecture.

## Core Principles

- **Unmodified Winamp 2.8 UI:** Preserves upstream Andamp's classic `.wsz` / `.wal` skin engine, 10-band equalizer, Lua DSP rack, Milkdrop/AVS visualizers, and Android Auto without altering the player design.
- **Native Integration:** Connects Yandex Music as a built-in `ExtraSource` lane in `MixedQueueBackend` and inside the native Media Library (`BrowseSource`).
- **Isolated Settings:** Account sign-in, Lossless quality profiles, My Wave parameters, and offline cache controls live inside **Preferences → Music sources → Yandex Music**.

## Build

Requires JDK 17, Android SDK 36, NDK `28.2.13676358`, Rust (`aarch64-linux-android`, `x86_64-linux-android`), and `cargo-ndk`.

```bash
git submodule update --init --recursive
cd apps/android
./gradlew -Palpaca.store=none assembleDebug
```

## Legal & License

- **License:** Distributed under the **[GNU General Public License v3.0 or later](LICENSE)**, matching upstream **[mattijsf/andamp](https://github.com/mattijsf/andamp)**. See `NOTICE.md` for third-party and LGPL (`libprojectM`) notices.
- **Disclaimer:** This is an independent, unofficial open-source project. It is **not affiliated with, endorsed by, or connected to** Winamp, Nullsoft, Llama Group, or Yandex. All trademarks belong to their respective owners.
- **No Copyrighted Assets:** No proprietary skins, music files, or private keys are included in this repository. Users must sign in with their own account and comply with applicable service terms.
