<p align="right">
  <a href="README.md">🇬🇧 English</a> &nbsp;|&nbsp; <strong>🇷🇺 Русский</strong>
</p>

# yaamp-android

Независимый неофициальный форк **[Andamp / Alpaca](https://github.com/mattijsf/andamp)** для Android со встроенной поддержкой **Яндекс Музыки** (включая Lossless FLAC) через штатную архитектуру источников `ExtraSource` / `PlaybackBackend` / `BrowseSource`.

## Основные принципы

- **Оригинальный дизайн Winamp 2.8:** движок классических `.wsz` и `.wal` скинов, 10-полосный эквалайзер, Lua DSP, визуализаторы Milkdrop/AVS и Android Auto остаются без изменений.
- **Нативная интеграция:** Яндекс Музыка подключается как встроенный источник `ExtraSource` в общую очередь `MixedQueueBackend` и отображается внутри родной Media Library (`BrowseSource`).
- **Отдельный блок настроек:** авторизация, выбор качества Lossless FLAC, настройки «Моей волны» и офлайн-кэш вынесены в **Preferences → Music sources → Яндекс Музыка**.

## Сборка

Требуются JDK 17, Android SDK 36, NDK `28.2.13676358`, Rust (`aarch64-linux-android`, `x86_64-linux-android`) и `cargo-ndk`.

```bash
git submodule update --init --recursive
cd apps/android
./gradlew -Palpaca.store=none assembleDebug
```

## Правовая информация и лицензия

- **Лицензия:** проект распространяется по лицензии **[GNU General Public License v3.0 или новее](LICENSE)** в соответствии с оригинальным репозиторием **[mattijsf/andamp](https://github.com/mattijsf/andamp)**. Уведомления о сторонних компонентах и LGPL (`libprojectM`) приведены в `NOTICE.md`.
- **Отказ от ответственности:** это независимый неофициальный open-source проект. Он **не связан, не аффилирован и не одобрен** Winamp, Nullsoft, Llama Group или Яндексом. Все товарные знаки принадлежат их законным владельцам.
- **Отсутствие защищённых материалов:** репозиторий не содержит проприетарных скинов, аудиофайлов или ключей доступа. Пользователь использует собственный аккаунт и обязуется соблюдать условия использования соответствующих сервисов.
