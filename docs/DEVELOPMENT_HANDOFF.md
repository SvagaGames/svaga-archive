# Svaga Archive — рабочая передача контекста

Этот файл — постоянная точка восстановления контекста разработки. Перед продолжением работы сначала прочитать его, затем проверить актуальные GitHub PR, ветку и CI: статусы и SHA в этом документе являются снимком на момент последнего обновления и могут устареть.

## Актуальная точка продолжения — 2026-12-21

- PR #1 уже объединён с main. Исторические указания ниже о его открытом состоянии больше не актуальны.
- Текущая рабочая ветка: `fix/offline-shell-cache-isolation`, [PR #7](https://github.com/SvagaGames/svaga-archive/pull/7). PR открыт; merge только по отдельному разрешению владельца.
- На предыдущем head `4c8d81837443ed8a906091931754217705ce921f` Automated tests (Android, Windows, Web) и Build APK завершились успешно.
- В этом этапе исправлена обработка ошибок Cache Storage для обложек IGDB и статической оболочки: ошибки открытия, чтения и записи кэша не должны блокировать успешный сетевой ответ; сбой чтения при отсутствии сети возвращает корректную сетевую ошибку. Записи ожидаются с обработкой отказа, а не оставляются незавершёнными.
- Добавлены три регрессионных теста; результат CI нового head требуется проверить отдельно. Реальный WebView и production не проверены. Сервер, API, база и пользовательские данные не менялись.
- Следующий этап: проверить CI PR #7, затем проверить фактические сценарии на Web, Telegram и MAX; не объединять PR без согласования.

## 2026-12-21 — единая очередь изменений Web / Telegram / MAX

- Automated tests на предыдущем head `9bc85ba32d6e9d4027ccccda52dcadc04b1a9926` завершились success (run 50689269166); APK build на момент проверки in_progress (50689263368).
- Найден дефект: после объединения старой офлайн-правки и новой правки прямой PUT отправлял только новые поля, но подтверждал всю объединённую запись; старые поля могли потеряться на сервере.
- Для известного аккаунта setEntry, removeEntry и setHoursOffline теперь используют единственный ordered replay через sync(), без прямого обхода очереди; новая правка ждёт уже выполняющуюся синхронизацию и запрашивает повторный проход. При отказе сервера запись остаётся локальной и ошибка видима; legacy session без id сохраняет прямой сетевой путь без анонимного хранения.
- Добавлены три теста: отправка объединённых полей; сохранение очереди при отказе ранней записи; новая правка во время незавершённой отправки.
- Новые проверки CI ещё необходимо подтвердить. Межвкладочные и межустройственные конфликты, восстановление при аварийном завершении и реальные WebView остаются отдельными задачами. Сервер и пользовательские данные не изменены; PR #7 не объединять без разрешения.

## 2026-12-21 — восстановление после прерывания синхронизации

- CI предыдущего head `17e152bb8813f9fe9e8b9cf9d8e1f54521c2a963`: Android, Windows и Web — success (run 50689736341). APK на момент проверки in_progress.
- Web / Telegram / MAX: подтверждение отправленной операции теперь атомарно обновляет локальный snapshot и удаляет только соответствующую запись очереди. Если приложение закрывается до следующего GET, успешно отправленная операция остаётся в локальном snapshot.
- При отказе записи checkpoint очередь сохраняется для повторной отправки. Устаревшее подтверждение не удаляет заменившую операцию или очищенные данные аккаунта.
- Ошибки чтения fallback localStorage больше не трактуются как пустой аккаунт; повреждённая запись сохраняется для восстановления вместо перезаписи.
- Добавлено пять регрессионных тестов, включая восстановление через новую instance репозитория, прерванную транзакцию и частичную отправку. Исправлен старый тест, который назывался recreation, но не создавал новый экземпляр.
- Это моделирование с локальными адаптерами, не испытание физического отключения питания; гарантия exactly-once серверных побочных эффектов требует отдельной серверной поддержки. Реальные IndexedDB/WebView и конфликты между устройствами остаются отдельными задачами. CI нового head ещё не подтверждён. Сервер не менялся; PR #7 не объединять без разрешения.

## 2026-12-21 — клиентская обработка конфликтов

- Предыдущий клиентский head `2120f270e559b1d01be66bf560e199cc6ca58282`: Automated tests и Build APK — success. Серверный [PR #6](https://github.com/SvagaGames/Svaga/pull/6), head `ad057dff6fc87387e5bc2ebb925131601672f66f`: unit и два PostgreSQL integration jobs — success, сервер ещё не развёрнут.
- Web / Telegram / MAX сохраняют последнюю подтверждённую серверную версию отдельно от оптимистичного snapshot. Новые операции библиотеки после обнаружения capability conditionalWrites получают baseRevision. Перед отправкой защищённой очереди capability повторно проверяется; при откате API запрос не отправляется без условия.
- При HTTP 409 сохраняется очередь; библиотека показывает первый конфликт с локальными полями и серверной версией. Выбор сервера отбрасывает только проверенную операцию; выбор локальной правки отправляет её с просмотренной версией. Повторное изменение на сервере создаёт новый конфликт.
- Добавлены три клиентских регрессионных сценария. Старые операции без baseRevision сохраняют legacy-поведение; автоматическое слияние разных полей, native Android/Windows adoption, межвкладочные блокировки, игровое время и exactly-once остаются отдельными этапами. Возможны консервативные конфликты последовательных правок одной игры; не переписывать версию автоматически.
- CI нового head не подтверждён. Рабочий сервер, данные, main обеих репозиториев не изменялись.

## 2026-12-21 — Windows: условная синхронизация

- Предыдущий Web head `de4c7bb2b6bf96cc94449f10971c5228eb2f3803`: Automated tests success (50691621877); APK ещё выполнялся при проверке. Серверный PR #6 остаётся открытым.
- Windows: API envelope/capability, сохранение базовой версии в локальной очереди, условные PUT/DELETE, удержание очереди при конфликте/откате API, ручной выбор в библиотеке. Прямые записи Windows переведены на общий replay, чтобы не отправлять только часть объединённых полей.
- Два сценария Windows repository tests: конфликт после перезапуска с выбором сервера и откат API при защищённом удалении. Новый CI требуется проверить.
- Android остаётся следующим самостоятельным этапом: у него другая очередь и обработка 4xx; не включать условные запросы до сохранения версии и обработки 409. Игровое время пока без межустройственной защиты. Нативные UI и реальные устройства не проверены, production не изменён.

## 2026-12-21 — Android: условная синхронизация библиотеки

- Windows head `86cf0f2477e7d8a36f78d13f0ed4746ae2cfa44b`: Automated tests, Build Windows и Build APK — success (50692194700, 50692187896, 50692187902).
- Android: отдельное хранение подтверждённых ревизий, baseRevision и стабильный ID очереди, повторная проверка capability перед защищённым PUT, удержание 409 и любых отказов защищённых операций, ручной выбор локальной/серверной версии в LibraryScreen (RU/EN).
- Подтверждение операции сохраняет серверную запись и удаляет соответствующий ID одной SharedPreferences commit; старые записи очереди без ревизии остаются совместимыми. Добавлена проверка поколения локального хранилища после сетевых ожиданий; это не полная переработка Android session/account isolation.
- Три новых Robolectric сценария: перезапуск с конфликтом и выбор сервера, отключение capability, повторный конфликт после ещё одной правки сервера. Новый CI не подтверждён.
- Android использует PUT статусов/полей, не отдельный DELETE записи. Игровое время, автоматическое слияние разных полей, межвкладочные блокировки и проверка реальных устройств остаются отдельными этапами. Production, база данных, main и серверный PR #6 не менялись.

## 2026-12-21 — межвкладочная координация Web / Mini Apps

- Android head `081672bab7eb941245284a0bdbbc5585eb3b6d83`: Automated tests и Build Windows — success; APK ещё выполнялся при проверке. Серверный PR #6 не развёрнут.
- Web Locks: один полный sync (replay, GET и сохранение checkpoint) на origin/account; после ожидания заново читается локальная очередь. Выбор конфликтующей версии использует тот же lock. Отдельный lock для fallback localStorage не блокирует ввод новых правок во время сетевого запроса.
- Вкладки уведомляют соседей через storage marker; получатель перечитывает свой snapshot без повторного сетевого запроса. Каталожные карточки больше не сохраняют устаревшую библиотеку; оптимистичные правки остаются в durable queue вместо перезаписи общего checkpoint.
- Исправлена обработка исключений внутри IndexedDB transaction callback; обновлён shell cache v34.
- Четыре новых теста с моделью Web Locks и storage events. Без Web Locks сохраняется прежняя локальная координация, а не гарантия межвкладочной эксклюзивности. Разные origins/изолированные WebViews не разделяют lock. Ротация токенов и смена аккаунта между вкладками — отдельный следующий этап; exactly-once после разрыва соединения требует серверного протокола. Новый CI и реальные браузеры пока не проверены. Production не изменялся.

## 2026-12-21 — Svaga ID: межвкладочная надёжность сессий

- Web / Telegram / MAX: сохранённый идентификатор конкретного входа меняется при новом login, но не при refresh; просроченный ответ предыдущего входа (даже того же аккаунта) отклоняется.
- Web Locks координирует одноразовый refresh token между вкладками; logout ждёт refresh и отзывает актуальный token. Сетевые сбои, 5xx и некорректные ответы не удаляют сессию. При окончательном отказе refresh очищается только текущая сессия.
- Storage event очищает приватное состояние при другом входе/выходе, не удаляя durable account queue; token rotation не сбрасывает экран. Проверка sessionEpoch блокирует работу со старым UI до получения события.
- Пять тестов с двумя независимыми модулями API, общей моделью browser storage и Web Locks. Shell cache v35. CI нового head не подтверждён; CI предыдущего межвкладочного head завершился: Android/Windows success; Web 56 passed, 1 failed (50693658644). Причина — слишком строгий тест импорта offline.js, требовавший ровно два имени. Контрактный тест исправлен: проверяет оба необходимых имени независимо от дополнительных импортов. Повторный CI ещё не подтверждён.
- Без Web Locks нет межвкладочной гарантии refresh; legacy сессии до следующего login не различают повторные входы старых клиентов в тот же аккаунт. Реальные браузеры, Android/Windows и серверный протокол безопасного повторного refresh после потерянного ответа остаются отдельными задачами. Production и данные не менялись.

## 2026-12-21 — Svaga ID Android

- Раздельные локальные очереди, библиотеки, карточки и игровое время по SHA-256 идентификатора аккаунта; logout/истечение сессии отсоединяет аккаунт, подтверждённое удаление очищает его хранилище. Миграция legacy только при известном владельце на запуске; неизвестный legacy-кэш помечается unclaimed и не присваивается новому входу даже после перезапуска.
- Атомарная пара токенов и идентификатор входа, общий refresh-lock процесса, проверка поздних ответов и захваченный access token. Исправлено пересечение SharedPreferences таймера с авторизацией. Ошибки session_changed и невалидные ответы не удаляют очередь.
- Три Robolectric теста. CI и реальное устройство не проверены; полный аудит фоновых экранов и серверная идемпотентность refresh остаются отдельными задачами. Production не менялся.

## 2026-12-21 — Svaga ID Windows

- Session file: атомарная запись полной пары токенов и идентификатора входа, сохранение настроек, общий refresh lock процесса, проверка запоздалых ответов и logout. Некорректный успешный HTTP-ответ не подтверждает операцию.
- AppState связывает offline repository с конкретным аккаунтом и входом, прекращает replay/обновление UI после смены сессии. Выход сохраняет очередь, удаление аккаунта очищает только его кэш. Повреждённый offline JSON не перезаписывается.
- Три регрессионных сценария: ротация/повторный вход, повреждённый кэш, смена аккаунта во время replay. CI нового head и реальный Windows не проверены; предыдущие CI на начало этапа ещё выполнялись. Несколько процессов Windows и DPAPI не реализованы. Production/main не изменялись.

## 2026-12-21 — Svaga ID: активные сессии

- Web/Telegram/MAX, Android и Windows: отдельная карточка безопасности, ручная загрузка списка, отметка текущего входа, три даты, подтверждение завершения других сессий, повторная загрузка. RU/EN, неизвестная текущая legacy-сессия блокирует отзыв через UI до повторного входа. Текущий вход завершается обычным logout.
- Строгая валидация ID/типов/дат, отсутствие токенов в моделях, проверка подтверждения сервера. Ошибка/404 не означает успешное завершение. Нет названий устройств, IP и настоящего last activity: сервер их не предоставляет.
- Серверный PR Svaga #7: предыдущий CI 2/3 success, startup fixture failed из-за повторного объявления child; исправлено коммитом 2ac77db, повторная проверка требуется. Клиентский CI предыдущего Windows head ещё выполнялся, Windows build success. Shell v36; два Web теста и контракт паритета. Нативные тесты интерфейса и production не проверены; не объединять ветки до CI.

## 2026-12-21 — этап 6.6: стабилизация 1–6

- Серверные PR Svaga #6 (conditional library writes) и #7 (session families) имеют успешные CI 50690950731 и 50696262626 соответственно; не объединены и не развёрнуты. Клиентский head c39e9f7: Android/Windows unit jobs success (50696419624), Windows build success (50696413673); Web job и APK ещё выполнялись на момент проверки. Предыдущие Web jobs зависли либо ещё не завершились; точная причина не подтверждена, live logs недоступны.
- Исправлено окно скрытого rebase: revision для локальной правки берётся из отображённого состояния, а не более нового durable checkpoint соседней вкладки. Подтверждённая библиотека и её revisions пишутся одной транзакцией, очередь остаётся отдельно. Старая вкладка без revision не отправляет безусловную правку, если хранилище уже защищено. Rollback сервера сохраняет защищённый checkpoint.
- Подтверждённый PUT сохраняет возвращённые сервером поля вместе с revision; при ошибке чтения очереди не показываем ложный нулевой счётчик. Три регрессионных сценария, shell v37.
- CI: Web по файлам, таймаут каждого теста 15 с и процесса 90 с, общий лимит job 10 минут, остальные файлы проверяются и при ошибке. Web fixture по умолчанию блокирует реальную сеть. Новые результаты ещё не подтверждены.
- Gate: до релиза проверить полный CI, конфликты при откате API, реальный Android/Windows/PWA/Telegram/MAX, миграцию и совместный rollout обоих server PR. Проверить сохранность season/bingo/achievements/notifications/cosmetics. Production, main и данные не изменены. Ревизии native-клиентов и exactly-once игрового времени остаются отдельными рисками.

## 2026-12-21 — этап 7.1: аудит паритета

- Инвентарь 181 уникальных шаблонов /v1 (Android 167, Windows 109, Web 121), 44 детально отмеченных сценариев и очередность 7.2–7.8: docs/architecture/client-parity-audit-7.1.md. Статический маршрут не равен функции; проверка дрейфа добавлена в CI.
- CI 34624d2: Web job 156436976390 завершился failure из-за timeout файла web-reliability.test.mjs после 33 успешно завершившихся сценариев; offline 14, SW 7, account contract 3, API contract 4, parity 6, REST integration 1 — success. Нельзя считать job зелёным. Новая фикстура ответа без настоящего Response/stream, диагностика активных ресурсов при завершении, отдельный timeout процесса. Причина оставшегося ресурса пока не подтверждена; повторная проверка нужна.
- Серверные PR #6/#7 не merged; production не менялся. Не переходить к стабильному релизу до прохождения release gate. Этап 7.2 — безопасность/модерация Windows/Web.

## 2026-12-21 — этап 7.2: безопасность общения

- Windows/Web/TG/MAX: блокировка/разблокировка в переписке (canWrite и blockedByMe из API), жалобы на полученные сообщения и чужие игровые/новостные комментарии, скрытие своего сообщения для обоих участников. Сервер не реализует локальное скрытие; подтверждение явно объясняет действие. Проверка ID/ответа, подтверждение, RU/EN, защита от смены сессии. Web shell v38; инвентарь API обновлён.
- Предыдущий CI 50697423367: Windows success; Web 33 сценария прошли, но worker не завершился (Timeout resources); Android 18 failures на загрузке Robolectric Maven artifact, не подтверждён дефект прикладного кода. Не выпускать до успешного CI. Новый регрессионный тест API, реальный UI не проверен. Production/main не изменялись.
- Блокировка в UI доступна из диалога; управление полным списком блокировок и отдельная блокировка на публичном профиле не реализованы. Следующий этап 7.3 — каталог, релизы, «В этот день».

## 2026-12-21 — этап 7.3: каталог и релизы

- Windows/Web/TG/MAX: вкладки каталога «Релизы», «В этот день», «Рекомендации»; фильтры все/библиотека/подписки, загрузка страниц, переход к игре, отметки юбилеев игр и платформ, серверные рекомендации с пояснением fallback. Подписка/отписка из карточки и календаря, проверка ответа; RU/EN. Только будущие даты по Москве на загруженных страницах, не полный календарь Android с прошедшими 30 днями.
- Четыре новых маршрута в обоих транспортах; инвентарь обновлён, Web shell v39, тест API. Реальный UI, полнота календаря и доставка уведомлений не подтверждены. Production не изменялся.
- Предыдущий CI 50698026954: Windows unit success, Web failure, Android job ещё выполнялся при проверке. Предыдущий APK 50697419137 success. Не выпускать до полного CI и smoke. Следующий этап 7.4 — библиотека, коллекции и списки.

## 2026-12-21 — этап 7.4.1: пользовательские списки

- Windows/Web/TG/MAX: редактирование названия, описания и приватности личного списка, ручное перемещение игр вверх/вниз с отдельным сохранением и отменой. Проверка полного набора и текущего порядка перед PUT, повторный GET для подтверждения. RU/EN; максимум 200 игр по существующему API. Server order endpoint не транзакционный; GET/PUT не CAS, возможна гонка — не гарантируем отсутствие конфликта. Два новых Web-теста, shell v40, обновлённый инвентарь.
- Предыдущий CI 863b47f: APK и Windows build success, Android/Windows unit success, Web 35 сценариев success, worker timeout 45 секунд. Диагностика показывает оставшиеся Timeout resources; причина не устранена. Новый CI не подтверждён. Production/main не тронуты.
- Физическая коллекция уже имеет CRUD; не переписываем его без необходимости. Платформы прохождения, сохранение коллекций и полный паритет остаются 7.4.2. Проверка на устройствах обязательна.

## 2026-12-21 — этап 7.4.2: платформы прохождения и физические экземпляры

- Windows/Web/TG/MAX: выбор нескольких платформ прохождения для completed, очистка, сохранение через существующую offline queue. Канонический completedOnList, совместимость со старой строкой, сброс при смене статуса, предотвращение восстановления прежней платформы при компактации. Windows: поля подтверждённого PUT и revision в checkpoint, отображение платформ в конфликте.
- Коллекции: сохранение дробной цены без округления при открытии редактора, корректные серверные значения состояния mint/good/fair/poor, дата приобретения, ручной ввод платформы/региона, валидация сохранённого id. CRUD уже существовал. Физические экземпляры по-прежнему online-only; сервер не гарантирует CAS и идемпотентность создания. Нет изменения схемы или пользовательских данных.
- Два регрессионных теста, shell v41. Предыдущий CI dd714f5 failure; Windows сборка 60689e8 success. Новые сборки и реальные устройства не подтверждены. Следующий этап 7.5: социальные функции и профили.

## 2026-12-21 — этап 7.5.1: расширенные профили

- Windows/Web/TG/MAX: публичные списки (собственные приватные видны владельцу), комментарии игрока с offset по 30, совместимость на основе библиотек, общие любимые игры и две группы рекомендаций. Закрытая библиотека не раскрывается; hidden ответ не содержит данных в клиентской модели. Смена профиля/сессии пересоздаёт экран, валидация маршрутов и ответа; RU/EN. Общие друзья уже были реализованы.
- Три маршрута, два регрессионных теста, shell v42, актуальный инвентарь. Новые сборки не подтверждены. CI 154e499 на начало этапа выполнялся; предыдущий Windows build и APK 60689e8 success, Web CI dd714f5 failure. Реальный UI не проверен. Production/main не изменены.
- Следующий этап 7.5.2: приглашения и лайки комментариев Журнала; затем 7.6. Не выпускать до успешного CI.

## Репозиторий и рабочая ветка (исторический снимок)

- Репозиторий: `SvagaGames/svaga-archive`.
- Рабочая ветка: `feature/offline-sync-tests-parity`.
- Pull request: [#1 — Offline library sync, cross-client parity and automated tests](https://github.com/SvagaGames/svaga-archive/pull/1).
- Базовая ветка: `main`.
- На момент записи PR открыт и не объединён. Не выполнять merge без отдельного явного разрешения владельца.
- Последний проверенный head SHA перед этим обновлением: `39712490ef88f5e30b090cb166a82d4117ddd2f8`. Сам файл передачи контекста тоже обновляется коммитами, поэтому перед продолжением всегда получить актуальный SHA непосредственно из GitHub.
- Все изменения этой задачи должны коммититься в рабочую ветку и PR, а не напрямую в `main`.

## Цель работы

Повысить надёжность Svaga Archive на Android, Windows, Web и Telegram Mini App:
1. Офлайн-снимок библиотеки и данных игр.
2. Долговременная очередь локальных изменений и повторная синхронизация после восстановления сети.
3. Сохранение игрового времени и прогресса.
4. Одинаковое поведение фильтра «Скрыть добавленные мной».
5. Автоматические unit, API contract, integration и cross-client parity tests.
6. Постепенное разделение крупных API-классов и ViewModel на доменные модули без массового переписывания.
7. Проверенная матрица соответствия функций клиентов.

## Что уже сделано в PR #1

### Windows
- `OfflineStore`: локальный аккаунтно-изолированный снимок, атомарная запись JSON, очередь изменений.
- `LibraryRepository`: локальные изменения, очередь, восстановление после перезапуска и replay на сервер.
- `LibraryApi`: интерфейс для подмены сетевого API в тестах.
- Фильтр «Скрыть добавленные мной».
- Обработка ошибок записи не маскируется под успешное сохранение.
- Replay прекращается при первой неудачной мутации, чтобы сохранить порядок операций.
- Unit/integration тесты репозитория и хранилища, включая ошибку создания каталога хранилища.

### Web и Telegram Mini App
- `docs/app/js/offline.js`: IndexedDB-хранилище с localStorage fallback только при отсутствии IndexedDB, снимок и долговременная очередь.
- Telegram Mini App использует тот же Web-клиент и offline repository на общем origin.
- Service Worker кэширует Telegram entry page и offline module.
- Удаление из библиотеки и сохранение игрового времени используют офлайн-очередь.
- Фильтр «Скрыть добавленные мной» восстановлен.
- При ошибке существующей IndexedDB транзакции не происходит незаметного перехода в localStorage (избегаем split-brain).
- Replay прекращается на первой ошибке; операции остаются в очереди.
- Unit, API contract, REST mock integration и parity tests.

### Android
- Существующий `OfflineStore` принят как эталон поведения.
- Добавлены JUnit и Robolectric зависимости и `OfflineStoreTest.kt`.
- Проверяются сохранение/восстановление снимка библиотеки, карточек игр, времени, очереди, объединение последовательных изменений и overlay локальных правок.

### Документация и CI
- `docs/architecture/client-feature-parity.md` — матрица Android / Windows / Web / Telegram.
- `docs/architecture/feature-modules.md` — целевые доменные границы и порядок декомпозиции.
- Добавлен GitHub Actions workflow `.github/workflows/tests.yml`.
- Обновлены README и CHANGELOG.

## Последующие изменения после успешного CI

- Android-модели вынесены из `Api.kt` в `CatalogModels.kt` (`Game`, `GameVideo`, `StoreLink`, `GameLanguages`) и `LibraryModels.kt` (`LibraryItem`). Package, имена типов, свойства и конструкторы сохранены, поэтому существующие вызовы остаются совместимыми.
- Это первый небольшой шаг декомпозиции без изменения сетевого контракта. Дальше — перенос чистых парсеров/сериализаторов с round-trip тестами, затем доменные API-модули.

## Последующие исправления после успешного CI

- Android `OfflineStore.saveGames()` больше не проглатывает ошибки записи. Кэш карточек записывается во временный файл и заменяет основной через атомарное перемещение (с fallback, если файловая система не поддерживает atomic move).
- Ошибка создания каталога/записи кэша теперь возвращается как `IOException`, чтобы UI/обработчик ошибки мог обозначить офлайн-состояние, а приложение не считало данные успешно сохранёнными.
- В `OfflineStoreTest.kt` добавлен регрессионный тест на невозможность записи кэша (родительский путь занят обычным файлом).
- Android CI на коммите с документацией ранее упал не из-за исходников: Maven Central ответил HTTP 429 при загрузке JUnit и Robolectric. Windows и Web jobs на том же SHA завершились успешно. Android job был отправлен на повторный запуск; новые изменения также запускают CI заново. Не считать Android зелёным до завершения проверки последнего SHA. После последующего извлечения Android-моделей GitHub создал новые workflow runs для SHA `7ef7607dbde766b2a480bdc00c8779c9bf63b987`; на момент обновления тестовые job для SHA `7ef7607dbde766b2a480bdc00c8779c9bf63b987` оставались в очереди/выполнении; для `aac294b610ab80c05e0796e829c51a671546d313` GitHub создал новые runs, все job ещё ожидают запуска. В предыдущих run Web завершился успешно, Windows и Android оставались в процессе. Не объявлять CI зелёным до полного завершения run на последнем SHA.

## Проверенный CI на SHA aa34466

GitHub Actions run:
- Automated tests run `48965414833`: completed / success.
  - Android offline storage unit tests: success.
  - Web unit, contract and integration tests: success.
  - Windows offline repository unit tests: success.
- Build Windows run `48965411764`: completed / success.

Предыдущий тестовый run `48965408130` также завершился success; все три test jobs прошли.
Build APK run `48965408112` на предыдущем SHA `4b0296e3f4be640c509247c220168eed128e7527` на момент последней проверки оставался in_progress. Проверить его актуальный статус отдельно; не считать его ни успешным, ни проваленным без повторного опроса.

## Важные технические ограничения и честные оговорки

- REST integration tests используют mock API. Реальный production backend, его база пользователей и серверный Svaga API в этой работе не изменялись.
- Офлайн-очередь и локальное сохранение проверены автоматическими тестами, но end-to-end проверка с реальным развернутым сервером, реальной авторизацией и несколькими устройствами ещё требуется.
- Telegram Mini App не является отдельной реализацией Web-клиента: это тот же Web-код в Telegram-оболочке.
- Не обещать полную функциональную идентичность платформ там, где матрица отмечает частичную поддержку.
- Не менять серверный контракт без необходимости. Если серверные изменения всё же понадобятся, согласовать совместимость и передать обновлённый Svaga API артефакт владельцу.

## Следующие этапы

1. Перед любыми изменениями опросить PR #1, его head SHA и все последние Actions runs. Не полагаться на сохранённые run IDs.
2. Дождаться результата APK build, если он ещё актуален; при ошибке изучить логи и исправить.
3. Провести ревизию `client-feature-parity.md` по реальному коду. Исправлять оптимистичные галочки на частичные/неподдерживаемые, если реализация не подтверждена.
4. Продолжить низкорисковую декомпозицию. Android `Api.kt` (около 112 KB) и `AppViewModel.kt` (около 82 KB) остаются крупными фасадами. Не переносить сотни методов одним коммитом.
5. Первый кандидат для Android — выделить интерфейс/реализацию доменного API для Library (library, playtime, gamesByIds) за совместимым фасадом, затем подключить текущую offline/library orchestration и покрыть контрактными тестами. Сначала тщательно проверить вызовы и DI; не менять сигнатуры экранов без необходимости.
6. Для Windows продолжать выделять Auth/Catalog/Community/Progress из общего Api только небольшими логическими шагами.
7. Для Web разделять REST-методы из `api.js` на доменные модули за совместимым фасадом; не ломать глобальные вызовы существующих экранов.
8. После каждого этапа запускать полный CI (Android, Windows, Web, API contracts, integration, parity и desktop build).
9. Оставлять PR открытым до отдельного разрешения на merge.

## Правила работы

- Все существенные изменения, решения, тесты, ошибки и следующие шаги фиксировать в GitHub.
- Обновлять этот файл при изменении head SHA, CI-статусов, архитектурных решений и ограничений.
- Не сохранять в репозитории пароли, токены, приватные ключи, пользовательские данные или иные секреты.
- Сохранять существующий прогресс пользователей; не делать миграций или массовых удалений без отдельной проверки и согласования.
- При каждом новом сеансе начинать с этого файла и проверки текущего состояния GitHub.


## 2026-12-12 continuation: Android JSON adapter extraction

- Extracted the pure catalog and personal-library JSON adapters from `Api.kt` into `CatalogJson.kt`: `parseGame`, `gameToJson`, `parseLibraryItem`, and `libraryItemToJson`. Public function signatures and JSON field behavior are unchanged.
- Promoted only the shared JSON extension helpers required by the new file to `internal` visibility; no network/API request code was moved.
- Added `CatalogJsonTest.kt` to cover catalog parsing, supported cache serialization fields, library round-trip behavior, and legacy newline-delimited `completedOn` compatibility.
- Latest code commit before this follow-up: `fb8b8913ea00c250b836051b2175aa4ce11ab212`; this commit corrects the legacy newline test fixture and updates this handoff.
- CI for the new head is pending; do not treat the new adapter extraction as validated until the Android test job and the other workflow jobs finish successfully.
- Continue to preserve the open PR and do not merge without explicit user approval.


## 2026-12-12 continuation: parity audit and module map

- Updated `docs/architecture/client-feature-parity.md`: the matrix now distinguishes source-level presence from verified cross-client behavior. Unverified non-offline rows are conservatively marked partial until a shared end-to-end parity suite exists. Offline storage, mutation replay and local playtime remain marked implemented based on the dedicated test coverage.
- Updated `docs/architecture/feature-modules.md` with the new Android `CatalogJson.kt` boundary and its regression tests. Next Android step is a narrow library API interface behind the existing facade, only after CI is green.
- Branch head at this handoff update: `e424e9be1e195b3c38433ab6bbc2654d70d11f3d`. CI is still queued/in progress for this head (workflow runs 48969154613, 48969154597, 48969158849); no pass claim is made for the new JSON adapter tests yet.


## 2026-12-12 continuation: catalog envelope parser extraction

- Moved the pure catalog response-envelope parser `parseGames(JSONObject)` from `Api.kt` into `CatalogJson.kt` as an `internal` adapter. Its behavior is unchanged: missing `items` returns an empty list; present items are parsed through the existing `parseGame` adapter.
- Removed the former private duplicate from `Api.kt`; existing API methods continue calling the same package-level function name.
- Added a focused unit test covering both a missing `items` array and a populated catalog envelope.
- Commits: `7e292ad17907fc3b7d8a14c7032fa6e02162b473`, `097a0ab20ad6a51ccb5e54dc20693830a4e1c012`, `0b84f31e79498b2423fb13a881092704be4cb4f7`.
- Current branch head at this handoff update: `0b84f31e79498b2423fb13a881092704be4cb4f7`.
- CI runs for this head were queued when checked. Earlier runs for preceding heads had Web jobs completed successfully, while Android and Windows jobs were still running; APK builds were also still running. Treat the parser extraction and latest Android/Windows builds as unverified until CI reports completed success on the current head.
- GitHub Actions has accumulated duplicate queued/in-progress runs because each sequential file commit triggers workflows. Avoid further tiny commits; batch the next cohesive source/test/doc update and then inspect the current-head runs.
- PR #1 remains open and unmerged. Continue using only `feature/offline-sync-tests-parity`; do not merge without explicit owner approval.


## 2026-12-12 continuation: CI regression diagnosis and workflow de-duplication

- Latest CI runs for branch head `9d8e49c4e8d5c04b29ce1ebf9d97d3c74b391cc6` exposed a deterministic Android unit-test configuration issue: the three new `CatalogJsonTest` cases used Android's `org.json` implementation without a Robolectric runner, so the framework stub methods threw `RuntimeException`. Production Kotlin sources compiled successfully before the tests failed.
- Updated `CatalogJsonTest` to run with `RobolectricTestRunner` at SDK 34, matching the existing `OfflineStoreTest` test environment.
- The latest Windows workflow failure was a transient Maven Central HTTP 429 while resolving `com.google.errorprone:error_prone_annotations:2.27.0`; a parallel run of the Windows tests completed successfully. Treat it as dependency-rate-limit noise unless it reproduces with a source-level error.
- Reduced duplicate CI load: push-triggered tests now run only for `main`; feature branches are validated by the pull-request workflow. This avoids running the same three-job matrix twice for every PR commit while retaining push validation on the default branch.
- Current branch head before this fix: `9d8e49c4e8d5c04b29ce1ebf9d97d3c74b391cc6`. Re-run and validate all PR jobs on the new head before proceeding with the Android Library API interface extraction.
- No production endpoint, payload contract, database, signing material, or user progress data was changed.


## 2026-12-12 continuation: Android Library synchronization extraction

- Fixed the Android JSON test runner: `CatalogJsonTest` now uses `RobolectricTestRunner` with SDK 34, matching the already established `OfflineStoreTest` setup. This addresses the deterministic `org.json` framework-stub failures; production source compilation had already succeeded.
- Reduced duplicate workflow load in `.github/workflows/tests.yml`: push-triggered automated tests are restricted to `main`, while feature-branch changes are validated by the PR workflow. The separate APK build workflow remains unchanged.
- PR test workflow run `48972549600` on commit `b3eb01e41c1669de48043f1d11cb202b109daa95` completed successfully: Android Robolectric tests, Windows Kotlin tests, and Web unit/contract/integration tests all passed.
- Extracted the Android server-facing library contract to `LibraryApi.kt`; `ApiClient` implements it without changing endpoints or payload formats.
- Added `LibrarySyncRepository.kt` and moved pending-overlay, server snapshot refresh, playtime-queue replay, and ordered library-mutation replay out of `AppViewModel`. The ViewModel now applies returned state and handles UI/authentication side effects.
- Added regression coverage for snapshot/overlay separation, retention on authorization failure, permanent 4xx handling, and an important partial-success case: when one mutation is acknowledged and the following one hits an I/O failure, the acknowledged library state is written to the local snapshot before returning. The unacknowledged mutation remains queued.
- The APK release build for commit `b3eb01e41c1669de48043f1d11cb202b109daa95` was still in progress when this repository change was prepared. Re-check the build result and all PR test jobs for the new head before treating this extraction as validated.
- No server endpoints, JSON payload contracts, production database, account records, signing secrets, or user progress were modified.


## 2026-12-12 verification: Android LibrarySyncRepository

- Verified source head: `39712490ef88f5e30b090cb166a82d4117ddd2f8`.
- PR workflow `48973164112` completed with `success`: Android Robolectric unit tests, Windows Kotlin unit tests, and Web unit / API contract / integration tests all passed.
- The Android tests include the new `LibrarySyncRepositoryTest` coverage: server snapshot versus pending overlay, durable checkpoint after a successful mutation followed by an I/O failure, retention of a mutation on HTTP 401, and removal of permanent HTTP 422 rejections without blocking later queue entries.
- Release APK workflow `48973160905` for the same code head was still `in_progress` at the time of this note. Re-check its final result before reporting the current release build as complete. The preceding APK build for `b3eb01e41c1669de48043f1d11cb202b109daa95` completed successfully.
- Current PR status at this checkpoint: PR #1 open, unmerged, mergeable; base branch `main`. Keep all follow-up changes on `feature/offline-sync-tests-parity`; do not merge without explicit owner approval.

## 2026-12-16: production API endpoint migration

- Server public IPv4 changed from `45.151.106.142` to `103.114.43.66`.
- New API base URL: `https://103-114-43-66.sslip.io:8443`; internal Fastify service remains on `127.0.0.1:3300`, behind Nginx TLS on port 8443.
- The new Let's Encrypt certificate for `103-114-43-66.sslip.io` was issued successfully; it is valid through 2027-03-16 and Certbot reports scheduled renewal.
- Production health check returned HTTP 200 both locally (`http://127.0.0.1:3300/health`) and through the new public HTTPS endpoint (`https://103-114-43-66.sslip.io:8443/health`). Response identified `svaga-archive-api` version `1.0.0` and reported catalog, translation, mail, Google/VK OAuth, RetroAchievements, movies and Telegram flags as enabled; Steam, MobyGames and Vault flags were false.
- Updated the default API endpoint in Android `app/src/main/java/com/svaga/archive/Api.kt`, Windows `desktop/src/main/kotlin/com/svaga/archive/desktop/Api.kt`, and Web/Telegram shared client `docs/app/js/api.js`. Telegram Mini App uses the shared Web client.
- This is a client configuration change only: no API routes, request/response contracts, database, account records, or user progress were modified.
- Explicit exclusions remain in force: do not change `api.svagagames.ru` or any `svagagames.ru` website/DNS/configuration. The old sslip certificate and backup Nginx configurations are intentionally retained for now; do not delete them until all clients are validated and the owner approves.
- Follow-up: inspect any persisted Web `localStorage` override named `svaga.api` that may still point to the old endpoint; build and test Android, Windows, Web/PWA and Telegram Mini App against the new endpoint; verify the deployed artifacts are updated. Do not claim client migration complete based only on changing repository defaults.
- PR #1 remains open and unmerged. Keep changes on `feature/offline-sync-tests-parity`; do not merge without explicit owner approval.
