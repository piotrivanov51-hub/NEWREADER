# Universal Book Reader (Android)

Универсальная локальная электронная библиотека и читалка для Android 9+ (`minSdk = 28`), построенная на 15-модульной архитектуре (Kotlin, Jetpack Compose, Material Design 3, Room, DataStore, SAF, WorkManager, Hilt) по **Стратегии A (Permissive)** — без GPL/AGPL-зависимостей и без обязательной регистрации/облака.

## Фактически реализованные форматы

| Категория | Форматы | Реализация |
| :--- | :--- | :--- |
| **Электронные книги** | EPUB, EPUB2, EPUB3 | `:epub` (Readium Kotlin Toolkit 3.4.0, BSD-3) |
| **FictionBook** | FB2, FB2.ZIP, FB3 | `:fb2` (потоковый XmlPullParser, обложки Base64, серии) |
| **PDF** | PDF | `:pdf` (потокобезопасный Android `PdfRenderer` + LRU-кеш) |
| **Документы** | TXT, MD, HTML/HTM, XML, RTF, DOCX, ODT, XLSX, PPTX | `:formats` (CommonMark GFM, `juniversalchardet`, нативный RTF/ZIP+XML) |
| **Комиксы и сканы** | CBZ, CBR, CBT, CB7, JPG, PNG, WEBP, GIF, BMP, HEIC, AVIF | `:comics` + `:archive` (естественная сортировка, даунсэмплинг) |
| **Архивы** | ZIP, RAR/RAR5, 7Z, TAR, GZ/TGZ | `:archive` (`me.zhanghai.android.libarchive` BSD-2 + Commons Compress, защита Zip-Slip/Zip-Bomb) |

*Ограничения (честно зафиксированы):* форматы с DRM (Kindle DRM, Adobe ADEPT), проприетарный Amazon KFX, а также DJVU/XPS (требующие GPL/AGPL-движков DjVuLibre/MuPDF) намеренно не включены в Permissive-сборку.

## Инструкция по сборке APK и AAB

### Вариант 1. В Android Studio (рекомендуемый)
1. Распакуйте архив `UniversalBookReader-Android.zip`.
2. Откройте папку `universal-book-reader` в **Android Studio (Ladybug / Meerkat или новее)** с установленным JDK 17 и Android SDK 35.
3. Дождитесь завершения Gradle Sync.
4. Сборка и установка на смартфон:
   - **Debug APK:** `Build -> Build Bundle(s) / APK(s) -> Build APK(s)` (или `./gradlew :app:assembleDebug`).
   - **Release AAB для Google Play:** `Build -> Generate Signed Bundle / APK -> Android App Bundle` (или `./gradlew :app:bundleRelease`).

### Вариант 2. Автоматическая сборка через GitHub Actions
В проекте уже настроен `.github/workflows/android-build.yml`: при загрузке репозитория на GitHub автоматически запускаются Unit-тесты и собираются артефакты `universal-book-reader-debug-apk` и `universal-book-reader-release-aab`.

## Установка APK на Android-смартфон
1. Перенесите собранный `app-debug.apk` (или подписанный `app-release.apk`) на смартфон.
2. Разрешите установку из неизвестных источников для вашего файлового менеджера и установите приложение.
3. В разделе **Библиотека** нажмите `+` для импорта книг или значок папки для автоматического фонового сканирования.
