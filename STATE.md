# Libre Radio — состояние

Форк Open Radio для Android. Репозиторий Solomag/LibreRadio, ветка master.
Выпущена: **15.15.3** (versionCode 795×10+flavor), 2026-12-07. Тег v15.15.3 = 90be8f9, origin/master = 6e10d65.
Локально, НЕ запушено: b9f6af3 (правки после приёмки 15.15.3), все коммиты 15.15.4 (ниже) и коммит «Release 15.16.0» (versionName 15.16.0, VERSION_CODE 796; решение пользователя 2026-12-07: «версию можно поднять до 15.16.0»). Push и GitHub-релиз — отдельное «да».
- Ветки: влитые локальные feat/mobile-library-search, feat/region-suggestions, fix/acceptance-15.15.0, fix/settings-equalizer-page удалены (2026-12-07). `origin/catalog` НЕ трогать и не вливать: отдельная история, её пишет бот `.github/workflows/catalog-mirror.yml` (зеркало каталога).

## Сборки
- 5 APK: phone modern (Compose), legacy (Android 4.2+), **foss** (modern без Google Cast и Play services, versionCode ×10+1, имя `-foss`), TV, Automotive. applicationId у всех `io.github.solomag.libreradio`.
- Release подписан релизным ключом: SHA-256 сертификата начинается с `17a9f78b`.
- Debug (с 15.15.4, по совету Главного, пользователь доверил выбор): стандартный debug-ключ Android, `applicationIdSuffix ".debug"`, `versionNameSuffix "-debug"`, имя «Libre Radio Debug» (TV/Legacy — своё). Ставится рядом с релизной, не поверх; проверка обновлений в debug выключена. Причина: debuggable APK с релизным ключом мог бы заменить настоящую установку, а `run-as` открывает её данные (в т.ч. пароль прокси).
- Проверить поверх настоящей установки с её данными — собрать release (`assembleModernRelease`) и `adb install -r`.
- Flavor `foss`: исходники `common/src/foss` (заглушки CastLayerImpl/PlayServices), Cast/GMS — `common/src/gms` (+ `src/gms/AndroidManifest.xml` с meta-data gms/Cast) для legacy/modern. В foss APK 0 ссылок на gms/media3-cast (единственная строка — meta-data Android Auto `com.google.android.gms.car.application`).

## Выпуск версии X
1. Коммит с изменениями, затем коммит «Release X»: `versionName` в `constants.gradle`, `VERSION_CODE` в `version.properties` (+1, вручную — авто-инкремент из `sign.gradle` убран).
2. Сборка (без `--max-workers=2` D8 падает по памяти):
   `./gradlew --no-daemon -q --max-workers=2 -Dorg.gradle.jvmargs=-Xmx1200m -Pkotlin.compiler.execution.strategy=in-process :app:assembleModernRelease :app:assembleLegacyRelease :app:assembleFossRelease :tv:assembleRelease :automotive:assembleRelease`
   затем `./gradlew --stop`. Удалить `hs_err_pid*.log`, `replay_pid*.log`.
3. Проверка: `aapt dump badging`, `apksigner.bat verify --print-certs` (build-tools в `E:/Android_Studio/build-tools/36.0.0`; из bash — через `cmd //c`).
4. Заметки: взять заметки 15.15.3 с GitHub (`gh release view v15.15.3`, локального файла нет) + разделы «Изменения» / «Changes» (таблица файлов — 5 APK, ссылка на Open Radio, отпечаток сертификата). Обновлятор ищет `LibreRadio-X.apk`, `-legacy.apk`, `-foss.apk`.
5. `git push`, `gh release create vX --target master --title "Libre Radio X" --notes-file … <5 apk>`; проверить HEAD = origin = тег, 5 файлов, Latest, CI (`gh run watch`) зелёный.
- Юнит-тесты: `:common:testModernDebugUnitTest :common:testLegacyDebugUnitTest :app:testFossDebugUnitTest :app:testModernDebugUnitTest` (100 тестов, CI тоже их гоняет и собирает foss).

## Где что
- Сеть (прокси, ByeDPI, белое имя сервера): диалог `common-ui/.../view/dialog/NetworkDialog.kt` (legacy, TV, Auto), в modern — `SettingsScreen.kt`. Настройки — `common/.../model/net/NetProxy.kt`; пароль — `ProxyPasswordStore.kt` (AES-GCM, ключ в Android Keystore, ключ prefs `password_sealed`; старый открытый `password` шифруется при первом чтении; до Android 6 остаётся как был).
- Разбор .asx/.xspf: `common/src/main/java/wseemann/.../parser/xml/MiniXml.kt` (вместо jdom2: без DOCTYPE/сущностей, лимиты размера/глубины, кодировка из BOM или объявления), ENTRYREF не глубже 4.
- ImagesProvider (exported): удалять может только своё приложение, скачивать URL — только по подписанному URI (`ImageUriSigner`, HMAC, ключ в памяти процесса). Authority `${applicationId}.images` (`ImagesStore.init`).
- Дерево сервиса `BrowseTree` — синхронизировано, наружу копии; удаление своей станции чистит Недавние во всех интерфейсах (`DependencyRegistryCommon.setStationsListener` → `OpenRadioService`), удалённая своя станция не возвращается в Недавние и не восстанавливается как последняя (`OpenRadioServicePresenterImpl.isDeletedOwn`).
- Случайная станция: `RadioViewModel.playRandom`, каталог `order=random` без кэша (`ModelLayerImpl.isCacheable`), кэш API — сутки (`PersistentApiCache.MAX_AGE_MS`), смена текста/страны/жанра отменяет загрузку.
- Проверка станций: `common/.../model/net/StationCheck.kt`. Название трека: `OpenRadioPlayer.onMetadata`, `common/.../utils/StreamTitle.kt`.
- Обновления: `app/.../update/UpdateManager.kt` (`editionOf`/`isAssetOf`, тест `UpdateEditionTest`).

## Тестирование
- Телефон «Палас» (бронь через `E:\Devices\phones.py`), эмуляторы LibreTV (android-28 TV) и LibreCar (android-34 automotive).
- adb из Git Bash — с `MSYS_NO_PATHCONV=1`. Большой APK по Wi-Fi рвётся — повторять `adb connect` + `install -r` до Success. Первое касание после простоя глотается. Никогда не переключать Wi-Fi/данные через adb.
- Скриншот: `screencap -p /sdcard/s.png` + pull.

## Интерфейс телефона (15.15.0–15.15.3)
- Низ «Библиотека / Поиск» (`RadioApp.kt`); Библиотека: Избранное / Недавние / Мои станции (`LibraryScreen.kt`), «Добавить по URL», меню ⋮. Поиск (`SearchScreen.kt`): имя + «Страна»/«Жанр» (`SearchQuery`, жанр `tag=<нижний регистр>&tagExact=true`), «Популярное: <страна>», «Случайная станция». Запрос и фильтры в SavedStateHandle (15.15.1). Клавиатура: `adjustResize` + `consumeWindowInsets` перед `imePadding` (15.15.3).
- Строки нового интерфейса переведены на все 10 языков (en, ru, de, es, fr, it, pl, pt, uk, sr-Latn) в 15.15.4.
- Не проверено на устройстве: экран ошибки сети с «Повторить»; «Вверх/Вниз» для TalkBack; экраны «Добавить станцию»/«Настройки» с клавиатурой.

## 15.15.4 — сделано локально по решениям пользователя (2026-12-07), НЕ выпущено
Отчёт: `design-drafts/2026-12-07-repo-review.md`. Коммиты (b9f6af3..):
- 8ee4f48 ImagesProvider (п.2); b843eaf BrowseTree потокобезопасен, future всегда завершается, Недавние во всех интерфейсах (п.3, 4); 4ff874b случайная станция и кэш (п.7); 1686117 пароль прокси в Keystore; 09a0563 POLICY под Libre Radio, DELETE_ACCOUNT.md удалён (п.1); 6091a0c MiniXml вместо jdom2, лишние зависимости убраны, androidx multidex, Jetifier выкл., авто VERSION_CODE убран, CI с тестами (п.8); 4e9a8d8 кнопка Sponsor убрана; 9987111 foss + debug-ключ; 5f776cb переводы (п.5); 2d07373 неиспользуемые ресурсы (п.9); efdf46d удалённая своя станция не возвращается после перезапуска; 270c95b правки ревью (кодировка XML, медленный разбор битых тегов, глубина ENTRYREF, сбой шифрования пароля, нет обновлений в debug).
- /code-review: 5 замечаний исправлены, повторный проход — 0. Юнит-тесты: 100, все зелёные. 5 release APK собраны, подписаны релизным ключом.
- Проверено на Паласе (release modern поверх debug 15.15.2 с данными, звук 0):
  - Миграция пароля прокси: старый открытый пароль → после обновления в поле 11 точек и пользователь `tester`, то же после перезапуска (`design-drafts/2026-12-07-1515-4-proxy-migrated.png`).
  - Избранное: 8 из 8 нажатий подряд играют нажатую станцию.
  - «Случайная станция» 6 раз — 6 разных станций, без ошибок (`…-random-cancel.png`).
  - Клавиатура в Поиске: список до клавиатуры, шапка на месте (`…-keyboard.png`).
  - Удаление своей станции: после перезапуска её нет ни в одной вкладке, плеер её не восстанавливает (`…-own-deleted.png`).
  - foss release ставится и играет.
- Допроверка на Паласе (2026-12-07, debug-сборки с временными заглушками, в коммит не вошли; тестовый сервер плейлистов — scratchpad `plsrv.py` через `adb reverse`):
  - Отмена «Случайной»: задержка 8 с в debug, ввод «jazz» на 3,7 с — подбор отменён, ничего не заиграло (`…-random-cancelled.png`). Страна/жанр — тот же `cancelRandom()`, руками не жаты.
  - ASX в windows-1251: запрошен `/ok-станция` правильно, играет. Битый ASX 900 КБ: разбор <1 с. ENTRYREF сам на себя: «deeper than 4, skipped», ровно 4 вложенных запроса, играет (`…-entryref-playing.png`).
  - Сбой шифрования пароля прокси (принудительный): лог «previous one stays», старый пароль в поле и после перезапуска (`…-proxy-fail-kept.png`).
  - debug: «Проверить обновления» → «debug build, no update check», запроса к GitHub нет.
  - legacy debug: ставится, «Classic Vinyl HD» играет (`…-legacy-playing.png`).
  - TV debug на телефоне ставится, стартует и сам закрывается с тостом «TV-версия на телефоне» (так задумано, `isTv`); экраны TV не проверены — нужен эмулятор LibreTV. Auto debug ставится (adb не смотрит uses-feature), AutomotiveSettingsActivity открывается без падения (`…-auto-settings-on-phone.png`); сам медиа-интерфейс машины на телефоне не проверить — нужен LibreCar.
- Эмуляторы (2026-12-07, debug-сборки со всеми правками, без звука):
  - LibreTV: старт, DPAD по корню и правой колонке, «Popular», игра («Classic Vinyl HD», state 3), сердце пультом → «Избранное»/«Недавние» в корне, поиск «vinyl» (микрофон — Deny) → результат играет. Лог приложения без исключений (`…-tv-emu-playing.png`, `…-tv-emu-search.png`, `…-tv-emu-nowplaying-focus.png`).
  - Исправлено (было с начала): у панели «Сейчас играет» на TV не было видно фокуса пульта, а OK на ней — пауза. Теперь рамка `tv_focus_frame` через FrameLayout-обёртку (API 21). Отступ 10dp — у самой панели (`tv_now_playing_top_gap`), рамка его пропускает; пока ничего не играло, список сверху без сдвига (`…-tv-emu-no-gap.png`).
  - LibreCar: медиацентр машины открывает приложение; «New», «Browse» (Popular/Categories/Countries), игра, «следующая», сердце → вкладки «Favorites»/«Recent», поиск «jazz» → результат играет. FATAL нет (`…-auto-emu-playing.png`, `…-auto-emu-search.png`). «Случайной станции» в Auto нет — она только в поиске телефона.
  - Исправлено (было с начала): после ошибки потока (например, зависший HLS у «101 SMOOTH JAZZ») под названием навсегда оставалось «Буферизация…»; теперь `OpenRadioPlayer.onPlayerError` пишет причину («Ошибка», `…-auto-emu-stream-error.png`).
  - Исправлено: пустое сердце у станции из Избранного. Причины: (1) `FavoritesStorage.isFavorite` сравнивал id результата поиска `search:<id>` с сохранённым `<id>`, `remove` по нему тоже не удалял; (2) восстановленный после перезапуска плейлист (`maybeCreateInitialPlaylist`) строился без флага избранного. LibreTV: сердце полное в панели при игре, после force-stop и перезапуска, в поиске «vinyl»; снятие сердца в результате поиска удаляет из Избранного (`…-tv-emu-restored-heart.png`, `…-search-heart.png`, `…-unfavorited.png`). Тесты: `FavoritesStorageTest`, `PlayerErrorTest` (статус «Ошибка» вместо «Буферизации»).
- Уборка Паласа: «Test stream» удалена; в Избранном 5 рок-станций; стоит release modern из кода 15.15.4 (versionName ещё 15.15.3).
- Приёмка Sonnet (свежий контекст): все пункты PASS/PARTIAL, FAIL нет, багов не найдено. PARTIAL — только из-за проверки на устройстве: legacy/TV/Auto не запускались; отмена «Случайной» при смене фильтра; скриншот `-own-deleted.png` показывает одну вкладку (остальные проверены вручную по дампу экрана).
- foss и modern намеренно с одним versionCode (7951): между изданиями можно переходить без «понижения версии».

## Ждёт решения пользователя
- Выпуск 15.16.0: пользователь сказал «Как соберёт, пушь и выпускай 15.16.0», но авто-режим сессии запретил `git push` — пуш, тег и релиз не сделаны. Готово: коммит 75fc739 «Release 15.16.0», 5 release APK (подписаны `17a9f78b…`, versionCode 7960–7963), приёмка Sonnet без багов (TV-рамка не проверена на API 21), заметки `design-drafts/2026-12-07-release-notes-15.16.0.md`. Осталось: `git push origin master`, `git tag v15.16.0 75fc739 && git push origin v15.16.0`, `gh release create v15.16.0 --target master --title "Libre Radio 15.16.0" --notes-file design-drafts/2026-12-07-release-notes-15.16.0.md` + 5 APK из `app/build/outputs/apk/{modern,legacy,foss}/release/`, `tv/…/release/`, `automotive/…/release/`; проверить Latest и скачивание.
- `git push origin --delete fix/settings-equalizer-page` — пользователь сказал «Удаляй», но авто-режим сессии запретил удаление на GitHub: выполнить самому пользователю (ветка полностью влита в master).

## Известное
- Плейлист прошлой станции — ИСПРАВЛЕНО (2026-12-07, по слову пользователя): разбор плейлиста при ошибке ExoPlayer (`OpenRadioService.handleUnrecognizedInputFormatException`) брал `mActiveRS` (он меняется, только когда станция заиграла) → читался плейлист прошлой станции. Теперь адрес берётся у элемента, который упал (`PlaylistFallback`), и подставляется, только если этот элемент ещё текущий. Вторая половина: `replaceMediaItem` в остановленном плеере сдвигал позицию на другой элемент — после замены позиция возвращается. Заодно: пустой адрес от неудачной загрузки не подставляется; таймаут загрузки плейлиста больше не тихий; `OpenRadioPlayer.replaceMediaItems` обновляет свой `mPlaylist`. Палас: после T-direct нажат T-self (ASX) → играет T-self (`design-drafts/2026-12-07-playlist-fallback-own-station.png`). Ожидание ~50–60 с до разбора плейлиста тоже убрано: `StreamLoadErrorPolicy` не повторяет `UnrecognizedInputFormatException` (те же байты придут снова) — Палас: от нажатия до звука ~4 с (`…-playlist-fast-fallback.png`); сетевые обрывы и битые кадры по-прежнему повторяются.
- Станции, которые играют с домашнего интернета, но не с мобильного (например, 181.fm), — сеть оператора режет зарубежные серверы; помогают прокси / ByeDPI / белое имя сервера.
- Палас: при 100% заряде бывают фантомные касания внизу слева.
