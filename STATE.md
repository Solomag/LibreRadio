# Libre Radio — состояние

Форк Open Radio для Android. Репозиторий Solomag/LibreRadio, ветка master.
Текущая версия: **15.14.1** (versionCode 791×10+flavor), опубликована 2026-11-20.

## Сборки
- 4 APK: phone (modern, Compose), legacy (Android 4.2+), TV, Automotive. applicationId у всех `io.github.solomag.libreradio`.
- Подпись: сертификат SHA-256 начинается с `17a9f78b`.

## Выпуск версии X
1. Коммит с изменениями, затем коммит «Release X»: `versionName` в `constants.gradle`, `VERSION_CODE` в `version.properties` (+1).
2. Сборка:
   `./gradlew --no-daemon -q -Dorg.gradle.jvmargs=-Xmx1200m -Pkotlin.compiler.execution.strategy=in-process :app:assembleModernRelease :app:assembleLegacyRelease :tv:assembleRelease :automotive:assembleRelease`
   (сбой на merge dex обычно лечится повтором). Удалить `hs_err_pid*.log`, `replay_pid*.log`.
3. Проверка: `aapt dump badging`, `apksigner verify --print-certs` (build-tools в `E:/Android_Studio/build-tools/36.0.0`).
4. Заметки: прошлые заметки + новые разделы «Изменения» / «Changes» (таблица файлов, ссылка на Open Radio, отпечаток сертификата).
5. `git push`, `gh release create vX --target master --title "Libre Radio X" --notes-file … <4 apk>`; проверить HEAD = origin = тег, 4 файла, Latest, CI (`gh run watch`) зелёный.

## Где что
- Сеть (прокси, встроенный ByeDPI, белое имя сервера): общий диалог `common-ui/.../view/dialog/NetworkDialog.kt` + `dialog_network.xml`, строки в common-ui. Используется в legacy, TV, Automotive; в modern — `SettingsScreen.kt`.
- Проверка станций («не подключается» / «обрывается»): `common/.../model/net/StationCheck.kt`, метки `check_not_working`, `check_cut_off` в `app/src/main/res`.
- Название трека: `OpenRadioPlayer.onMetadata`, разбор тегов iHeart — `common/.../utils/StreamTitle.kt` (+ тест).

## Тестирование
- Телефон «Палас» (бронь через `E:\Devices\phones.py`), эмуляторы LibreTV (android-28 TV) и LibreCar (android-34 automotive), запуск без окна.
- Скриншот с машины: `screencap -p /sdcard/s.png` + pull.

## Новый мобильный интерфейс (ветка feat/mobile-library-search, не в master, не отправлена)
ТЗ: `design-drafts/2026-11-29/TZ-igor.md` (папка не коммитится), скриншоты в `design-drafts/2026-11-29/result/`.
- Низ: «Библиотека / Поиск» (`RadioApp.kt`); старт — Библиотека → Избранное; переключатель Избранное / Недавние / Мои станции (`LibraryScreen.kt`, при шрифте >1.15 прокручивается), «Добавить по URL» на Мои станции, меню ⋮ (настройки, обновления, о приложении).
- Поиск (`SearchScreen.kt`): имя + фильтры «Страна» и «Жанр», с задержкой при вводе, по клавише сразу; состояния загрузки/пусто/ошибка («Повторить»), старые ответы отбрасываются (`searchGen`), возврат из плеера и библиотеки держит запрос, фильтры и позицию списка. Новый запрос или фильтр — список с начала.
- Фильтры идут в каталог: `SearchQuery` (`common/.../model/net/SearchQuery.kt`, кодирует страну/жанр/смещение в одну строку через сессию Media3), `UrlLayerRadioBrowserImpl.getSearchUrls`. Жанр — `tag=<нижний регистр>&tagExact=true` (регистр важен!).
- Сердце в строке: независимо от воспроизведения; синхронно в поиске, библиотеке, плеере (`favoriteOverrides`, `favoritesGen`). Мини-плеер над навигацией, полный плеер: таймер сна (шапка показывает активный), история треков.
- Настройка «скрывать нерабочие» теперь действует на результаты поиска; в библиотеке показываются все.
- Не сделано: восстановление запроса после убийства процесса (SavedStateHandle); страна из настроек больше не используется интерфейсом; возможный двойной отступ под клавиатурой (не проверено).
- Размер APK (чистая сборка): master 35 627 462 Б → ветка 35 660 810 Б (+33 348 Б). Сравнивать только после `:app:clean`, инкрементальная сборка даёт «дыры» в zip.
- Проверено на Паласе: старт и вкладки библиотеки, полный плеер, пауза, таймер сна, своя станция по URL, поиск SomaFM + сердце, Венгрия+Джаз, возврат в поиск с результатами, крупный шрифт 1.5 (вкладки), имена для TalkBack. Не проверено на устройстве: экран ошибки сети с «Повторить»; точное восстановление прокрутки после Назад из плеера; правки после ревью (сброс прокрутки, повтор страницы, ошибка загрузки библиотеки).
- Палас: пока заряжен до 100% на экране бывают фантомные касания (внизу слева, попадают во вкладку «Библиотека»); матрица может быть погашена (`phones.py screen palace on`), первое касание после простоя глотается; ставить APK по Wi-Fi иногда рвётся — повторять `adb connect` и `install --no-streaming -r`. Никогда не переключать Wi-Fi/данные через adb.

## Открытые вопросы пользователю
- Локальные коммиты со STATE.md не отправлены на GitHub (push только по прямой просьбе). Спросить, пушить ли.
- Ветку feat/mobile-library-search: пушить и открывать PR только после «да».

## Известное
- Станции, которые играют с домашнего интернета, но не с мобильного (например, 181.fm), — это сеть оператора режет зарубежные серверы; помогают прокси / ByeDPI / белое имя сервера.
