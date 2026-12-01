# Handoff: CheatClient (Fabric 1.21.11)

Дата: 2026-11-28  
Проект: `C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient`  
Профиль Modrinth: `C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11`  
Установленный jar: `...\mods\cheatclient-1.0.0.jar` — 849 225 байт, SHA-256 `79BF52774D7224403495CC5C0DB072A6EAFB19DF3290999B584BD305EAFDCEA0`

## 0. TL;DR для DSH

- Проект — клиентский Fabric-мод для Minecraft 1.21.11, Java 21, Gradle/Loom. Сборка: `.\gradlew.bat build`.
- В `Extras` добавлены 16 модулей: 5 чатовых (`ChatFilter`, `ChatTimestamp`, `AntiSpam`, `ChatPrefix`, `DeathCoords`) и 11 «Meteor-style» (`AutoTotem`, `AutoArmor`, `AutoLog`, `NoSlow`, `MiddleClickPearl`, `TargetHUD`, `Nametags`, `NoHurtCam`, `HitMarker`, `AutoReconnect`, `InventoryMove`).
- Добавлен общий `TextInputScreen` для редактирования TextSetting; `SettingRow` открывает его по клику.
- Исправлен баг: медиа-клавиши (крутилка громкости) приходили как `GLFW_KEY_UNKNOWN = -1` и совпадали с пустыми биндами (`-1`) у всех модулей — включались все модули сразу. Теперь `key <= 0` игнорируется, а переключаются только реально забинженные модули.
- Исправлен краш `DeathCoords`: чат/буфер нельзя трогать из packet-handler потока; теперь смерть только сохраняет поля, а вывод идёт в `onTick` (поля `volatile`).
- Чат-функции и `DeathCoords` протестированы на локальном Paper 1.21.11. 11 ранних модулей в рантайме не тестировались — это главный оставшийся чек-лист.
- Изменения **не закоммичены**: в git только один initial commit, все наработки — modified/untracked. Если DSH на другой машине, переноси всю папку проекта, а не только этот файл.

## 1. Среда и пути

- JDK: `C:\Program Files\Java\jdk-21.0.10`
- Gradle wrapper: `gradle-9.2.0`, Fabric Loom 1.14.10
- Modrinth-профиль: `C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11`
- Конфиг клиента: `...\config\cheatclient.json`
- Лог клиента: `...\logs\latest.log`
- Моды: `...\mods\`
- Оригинальный Paper-сервер (не трогали, сейчас не запущен): `C:\Users\wwwKp\server` (порт 25565)
- Тестовый сервер (копия, сейчас запущен): `C:\Users\wwwKp\AppData\Local\Temp\opencode\cc-test-server` (порт 25566, RCON 25575)
- RCON-хелпер: `C:\Users\wwwKp\AppData\Local\Temp\opencode\cc-rcon.py`

## 2. Сборка, установка, запуск

```powershell
cd "C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient"
.\gradlew.bat build --console=plain
```

В сборку входят проверки:
- `attackTimingCheck`
- `themeColorCheck`

Установка:

1. Закрыть игру.
2. Скопировать `build\libs\cheatclient-1.0.0.jar` в `...\mods\cheatclient-1.0.0.jar`.
3. Запустить профиль Fabric 1.21.11 через Modrinth.
4. В `latest.log` должно быть `cheatclient loaded with 51 modules`, без ошибок миксинов.

## 3. Что добавлено

### 3.1 Чат (новый пакет)

- **ChatFilter** — `Filters` (StringListSetting), `Regex`, `Case Sensitive`, `Action` (Hide/Censor). Патчит входящий чат в `ChatHudMixin`. Проверено: Hide/Censor, regex, case-sensitive.
- **ChatTimestamp** — `Seconds`, `Brackets`, `Color`. Добавляет время к строкам чата. Проверено. Двойной таймстамп — это ChatTools, не баг.
- **AntiSpam** — `Window` (сек). Скрывает одинаковые строки внутри окна. Проверено: дубль подавляется, после 6 с при окне 5 с снова показывается.
- **ChatPrefix** — `Prefix`, `Suffix` (TextSetting). Патчит `ClientPlayNetworkHandler.sendChatMessage(String)`; строки, начинающиеся с `/`, не трогает; итог обрезается до 256 символов. Проверено на сервере: `<Kpa6ov> [Test] hello o/`, `/list` без префикса, 250+10 → ровно 256 (хвост `abcdef`).
- **DeathCoords** — `Clipboard`, `Dimension`. При смерти пишет `[DeathCoords] x, y, z • overworld [copy]`; `[copy]` — кликабельное копирование; `Clipboard` копирует автоматически; `Dimension` добавляет измерение. Работает с AutoRespawn. Проверено полный и минимальный вариант, буфер, отсутствие измерения.

Файлы:
- `src/main/java/com/he/cheatclient/module/extras/ChatFilter.java`
- `.../extras/ChatTimestamp.java`
- `.../extras/AntiSpam.java`
- `.../extras/ChatPrefix.java`
- `.../extras/DeathCoords.java`
- `src/main/java/com/he/cheatclient/mixin/ClientPlayNetworkHandlerMixin.java`
- `src/main/java/com/he/cheatclient/mixin/ChatHudMixin.java`

### 3.2 Инвентарь / выживание (ранний пакет, в рантайме не тестировался)

- **AutoTotem** — `Mode` (Health/Always), `Health` (10), `Delay` (120 ms). Перекладывает тотем в оффхенд через `SWAP` (button 40).
- **AutoArmor** — `Delay` (250 ms). Надевает лучшую броню из инвентаря по ARMOR/TOUGHNESS/KNOCKBACK; по одной части за тик.
- **AutoLog** — `Health` (6), `Players` (false), `Radius` (24), `Ignore Friends` (true), `Require No Totem` (true). В singleplayer не работает; на сервере делает `disconnect("AutoLog: low health")`; подавляет следующий AutoReconnect.
- **NoSlow** — `Mode` (Consumables/All). Redirect `ClientPlayerEntity.getActiveItemSpeedMultiplier()`; в `Consumables` — еда/зелья, в `All` — ещё щит/лук.
- **MiddleClickPearl** — `Delay` (300 ms). Средний клик бросает перл из оффхенда или хотбара; слот восстанавливается через 2 тика.

Файлы: `.../module/extras/AutoTotem.java`, `AutoArmor.java`, `AutoLog.java`, `NoSlow.java`, `MiddleClickPearl.java`; миксины `ClientPlayerEntityMixin.java`, `ClientPlayerEntityInvoker.java`, `MouseMixin.java`.

### 3.3 HUD / визуал (ранний пакет, в рантайме не тестировался)

- **TargetHUD** — `Health`, `Distance`, `Color`. Панель под прицелом: цель KillAura, иначе entity под crosshair; имя, HP, дистанция, полоска.
- **Nametags** — `Range` (64), `Health`, `Distance`, `Hide Vanilla`, `Color`. Свои плашки над игроками; друзья подсвечиваются; только `AbstractClientPlayerEntity`, зомби не подходят.
- **HitMarker** — `Duration` (180 ms), `Color`. Крестик в центре при ударе; красный при летальном ударе.
- **NoHurtCam** — без настроек. Отменяет `GameRenderer.tiltViewWhenHurt`.

Файлы: `.../module/extras/TargetHUD.java`, `Nametags.java`, `HitMarker.java`, `NoHurtCam.java`; рендер в `gui/HudRenderer.java`; миксины `GameRendererMixin.java`, `PlayerEntityRendererMixin.java`, `ClientPlayerInteractionManagerMixin.java`.

### 3.4 Сеть / движение (ранний пакет, в рантайме не тестировался)

- **AutoReconnect** — `Delay` (3 с), `Attempts` (3; 0 = бесконечно). Запоминает только **не-local** сервер (`!current.isLocal() && !current.isRealm()`); на `localhost` не сработает. Подавляется AutoLog.
- **InventoryMove** — без настроек. WASD/space/shift работают при открытом `HandledScreen`; не двигает, если фокус в `TextFieldWidget`. Реализовано в `KeyboardMixin`.

Файлы: `.../module/extras/AutoReconnect.java`, `InventoryMove.java`; `mixin/KeyboardMixin.java`.

### 3.5 GUI

- **TextInputScreen** (`gui/TextInputScreen.java`) — общий редактор TextSetting. Enter — сохранить, Esc — отмена, пустое значение допустимо, максимум 256.
- **SettingRow** (`gui/SettingRow.java`) — клик по TextSetting открывает редактор; TextSetting/UUID-строки подсвечиваются при наведении.
- **ClickGUI** сохраняет последнюю категорию в `config.gui.category`; сейчас там `EXTRAS`.
- Русские подсказки — `util/Lang.java`; имена модулей/настроек остаются английскими для конфига.

Регистрация модулей: `module/ModuleManager.java`, конец `init()` (ChatFilter/ChatTimestamp/AntiSpam/ChatPrefix/DeathCoords + ранний пакет). Всего 51 модуль.

## 4. Исправленные баги

### 4.1 DeathCoords: краш «RenderSystem called from wrong thread»

Симптом: при смерти `Internal Exception: java.lang.IllegalStateException: RenderSystem called from wrong thread`.  
Причина: `onDeathMessage` вызывался из packet-handler потока и сразу трогал чат.  
Решение: в `DeathCoords` packet-handler только сохраняет `pendingCoords`/`pendingDimension`/`reported` (поля `volatile`), а `flush()` (чат + клипборд) вызывается в `onTick()` на render thread. Проверено.

### 4.2 Крутилка громкости включала все модули

Симптом: при вращении регулятора громкости включались/переключались все функции.  
Причина: медиа-клавиши GLFW отдаёт как `GLFW_KEY_UNKNOWN = -1`; у всех модулей пустой бинд тоже `-1`; проверка `module.bind.get() == key` совпадала для всех.  
Решение:
- `ModuleManager.onKey`: ранний выход `if (action != GLFW.GLFW_PRESS || key <= 0) return;`
- цикл биндов: `if (module.bind.isBound() && module.bind.get() == key)`
- `Multiacc` `menuKey`/`chatKey` тоже проверяются через `isBound()`
- `KeybindSetting.isBound()` теперь `value > 0` (а не `!= -1`), т.е. `-1` и `0` — «не забинжено».

Сборка/запуск проверены (51 модуль). **Сам факт вращения крутилки после фикса в рантайме не подтверждён** — это стоит сделать первым делом.

### 4.3 ChatPrefix

- Команды не затрагиваются, потому что патчится `sendChatMessage`, а не `sendChatCommand`.
- 256-символьный лимит проверен.
- Пустые prefix/suffix не меняют сообщение.

## 5. Что реально протестировано

На локальном Paper 1.21.11 (offline, flat, peaceful, порт 25566):

- ChatFilter Hide: `secret ABC` скрыт; Censor: `***`.
- ChatFilter Regex + Case Sensitive: `secret ABC` → `***`; `SECRET ABC` не тронут; `secret ABC 123` → `*** 123`.
- AntiSpam: дубль подавлен; через 6 с при окне 5 с снова виден.
- ChatTimestamp: время рисуется.
- DeathCoords: `-1, -60, -5 • overworld [copy]`; клипборд; минимальный вариант `2, -60, 9 [copy]`; AutoRespawn; краш не повторяется.
- ChatPrefix: серверный лог `<Kpa6ov> [Test] hello o/`; `/list` — команда; 250+2 = 252, 250+10 = 256 (хвост `abcdef`).
- TextInputScreen: Prefix/Suffix введены и сохранены в `cheatclient.json`.
- Чистый запуск: `cheatclient loaded with 51 modules`, без ошибок миксинов.

## 6. Текущее состояние (2026-11-28, ~17:22 MSK)

- Игра **не запущена** (`javaw` нет).
- Тестовый сервер **запущен отдельным процессом** (не зависит от shell-сессии): PID 18644, порты 25566/25575, fresh flat world, RCON password `cc-test`, `Kpa6ov` — op. Логи: `server.out.log` / `server.err.log` в папке сервера.
- `latest.log` от прошлой сессии: 2026-11-28 01:17; в ней игрок был на сервере, чат шёл, ошибок подключения не было.
- Конфиг `cheatclient.json`: **51 модуль**, enabled: `Criticals, HUD, PlayerESP, Tracers, Fullbright, Multiacc, Profiles`; GUI category `EXTRAS`. Новые модули выключены.
- Бэкап старого конфига: `...\config\cheatclient.json.test-backup-20261126-104232` (49 модулей, до фич). Не восстанавливать без необходимости.
- Установленный jar: 849 225 байт, SHA-256 `79BF52774D7224403495CC5C0DB072A6EAFB19DF3290999B584BD305EAFDCEA0`.
- Оригинальный `C:\Users\wwwKp\server` не запущен; порт 25565 закрыт. Тестовый сервер — отдельная копия, его мир свежий (старый тестовый мир удалён при уборке).

## 7. Что не тестировалось / риски

- 11 ранних модулей (`AutoTotem`, `AutoArmor`, `AutoLog`, `NoSlow`, `MiddleClickPearl`, `TargetHUD`, `Nametags`, `NoHurtCam`, `HitMarker`, `AutoReconnect`, `InventoryMove`) — только сборка, без рантайм-теста.
- Крутилка громкости после фикса — нужен реальный тест.
- `AutoReconnect` не работает на `localhost` по коду (`isLocal()`); тестировать на public/LAN IP.
- `AutoLog` не работает в singleplayer; `Require No Totem` по умолчанию `true` — если есть тотем, лога не будет.
- `Nametags` требует второго игрока; `TargetHUD` можно проверить на зомби.
- `HitMarker` «красный на kill» зависит от локального предсказания здоровья; на некоторых серверах может не совпасть.
- ChatTools добавляет свой timestamp: двойное время — это `general.Timestamp.Enabled` в `config/chat_tools.json`, не наш баг.
- В `latest.log` были ошибки Cosmetica 403/timeout; это HTTP-сервис Cosmetica, не сеть игры. Windows-прокси включён: `127.0.0.1:10808` (INCY), прокси слушает. Если приложение использует системный прокси и он сломан — будут такие ошибки.
- Публичные серверы из `servers.dat` все отвечали по TCP 25565; локальные 25565/25566 были закрыты, пока тестовый сервер не подняли.

## 8. Чек-лист для следующего агента / пользователя

1. Запустить игру, покрутить громкость — ни один модуль не должен переключиться.
2. Проверить `Extras` → ChatPrefix: Prefix `[Test] `, Suffix ` o/`, сообщение и `/list`.
3. DeathCoords: `/kill`, клик `[copy]`, Clipboard/Dimension off, AutoRespawn.
4. Ранний пакет:
   - AutoTotem: `Mode=Always`, пустой оффхенд, тотем в инвентаре.
   - AutoArmor: броня в инвентаре, надеть лучшую.
   - NoSlow: еда/зелье/щит на ходу.
   - MiddleClickPearl: перл в хотбаре/оффхенде, средний клик.
   - TargetHUD: зомби/игрок под прицелом.
   - Nametags: второй игрок, Hide Vanilla, range, friend color.
   - HitMarker: удар/убийство зомби.
   - NoHurtCam: получить урон.
   - AutoLog: на сервере, Health 19.5, Players off, Require No Totem off, 1 урон.
   - AutoReconnect: на не-local сервере, `/kick`, Delay/Attempts.
   - InventoryMove: открыть сундук, WASD/space/shift; поиск не должен двигать.
5. Проверить, что ClickGUI открывается на последней категории (`EXTRAS`).
6. Если что-то падает — `latest.log` + точный модуль/действие.

## 9. Git

- Репозиторий: `C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient` (есть `.git`).
- Один коммит: `5a28134 Initial import: cheatclient 1.0.0`.
- Все наработки **не закоммичены**: 32 modified + новые файлы (`module/extras/*`, `TextInputScreen.java`, `StringListScreen.java`, `Profiles.java`, `MouseMixin.java`, `PlayerEntityRendererMixin.java`, `ClientPlayerEntityMixin.java`, `ClientPlayerEntityInvoker.java`, `ChatInputSuggestorMixin.java`, `CheatCommandCompletions.java`).
- Если DSH на другой машине — копировать всю папку проекта (или сделать коммит и перенести репозиторий). Один `HANDOFF.md` без исходников бесполезен.

## 10. Полезные команды

```powershell
# сборка
cd "C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient"
.\gradlew.bat build --console=plain

# статус тестового сервера
Get-NetTCPConnection -State Listen | Where-Object { $_.LocalPort -in 25566,25575 }

# RCON
python "C:\Users\wwwKp\AppData\Local\Temp\opencode\cc-rcon.py" "list" "op Kpa6ov" "difficulty peaceful"

# остановить тестовый сервер
python "C:\Users\wwwKp\AppData\Local\Temp\opencode\cc-rcon.py" "stop"
```

## 11. Ограничения проекта

- Клиентский Fabric-мод, серверная установка не нужна.
- Не копировать Catlean 1:1 — у него All Rights Reserved; брать только идеи/поведение.
- KillAura должен оставаться camera-neutral; AimAssist — единственный модуль, который целится.
- Новые функции — в `Extras`; существующую вёрстку ClickGUI не ломать.
- Имена модулей/настроек — английские (ключи конфига), подсказки — русские в `Lang.java`.
