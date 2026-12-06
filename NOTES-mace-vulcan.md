# MaceKiller / Vulcan — состояние на 2026-12-06

## Стенд
- Paper 1.21.11, порт 25566, RCON 25575 / пароль `labpass`
- Плагины: **Vulcan 2.9.7.30**, CombatLabSetup, orbit-target, packet-audit, packetevents
- **Grim выключен** (лежит в `anticheat-lab\plugins-disabled`)
- Аудит пакетов уже пишется: `anticheat-lab\plugins\packet-audit\audit-20261206-101724.jsonl`
  (управление: RCON `audit start|stop|status`)
- Инструменты: `cheatclient\tools\rcon.ps1` (-Command / -CommandFile), `gui-drive.ps1`, `gui-action.ps1`

## Измерения
| Тест | Урон по зомби 1000 HP |
|---|---|
| Force (SpoofFall 10.0), 5 ударов | 44.28 каждый |
| Force + KillAura (Click) | 44.28 каждый |
| Stealth (6 шагов × 0.4 = 2.4 блока) | **5.9** — смэш не срабатывает |

## Что видит Vulcan (violations.txt)
Наш клиент (Player419/563/787):
```
Jump (A/B)  deltaY=10.0   limit=0.42
Flight (F)  dY=-10.0  pre=9.72  diff=19.72
VClip (A)   deltaY=-10.0 ticks=2
Invalid (C) deltaY=10.0
Kill Aura (A) delay=49..50
```
CatLean (dogboss):
```
Jump (A)   deltaY=10.79 ticks=3 difference=10.55
Jump (B)   deltaY=10.79 limit=0.42
Flight (F) dY=-10.79 pre=10.50 diff=21.30
VClip (A)  deltaY=-10.79 ticks=4
```
**Вывод:** подход идентичен, разница только в величине спуфа (10.79 против 10.0).

## Исправлено в этой сессии
- `MinecraftClientMixin.doAttack`: клик больше не съедается, если KillAura не бьёт
  (было: «нажимаю ЛКМ — нет атаки и анимации»). `KillAura.onClick()` теперь возвращает boolean.
- `MaceKiller`: добавлен экспериментальный режим **Stealth** (не работает — смэша нет),
  `onAttackReturn` возвращает позицию после удара.
- Выпущены релизы 1.0.79 / 1.0.80 / 1.0.81.

## Незакрытое
1. `SpoofFall` по умолчанию поднять 10.0 → **10.8** (правка не применилась: `[System.IO.File]`
   в этой сессии резолвит относительные пути от `deepseek-harness\default-workspace`).
   Использовать абсолютные пути.
2. Разобрать `audit-20261206-101724.jsonl`: сравнить пакеты движения вокруг удара
   у `dogboss` и у наших игроков — тип пакета (Full/Position/Look), `onGround`,
   дельты Y, порядок относительно `PlayerInteractEntity`.
3. По результату подогнать спуф под CatLean; Stealth либо доработать, либо убрать.
4. Проверить поведение на сервере с **наказаниями** Vulcan (наш стенд на дефолте только логирует).

## Дополнение 2026-12-06, вечер

CatLean проверялся **вместе с KillAura**. Из violations.txt (13:42, dogboss):
```
Jump (B)   deltaY=10.79  limit=2.51 -> 2.27 (падает)
Flight (F) dY=+-10.79    pre=10.50  diff=21.30
```
Ключевое:
1. **KillAura-флагов у CatLean НЕТ** — аура на Vulcan не палится. У нас был `Kill Aura (A) delay=49..50`,
   значит наш удар уходит на ~50 мс позже пакета движения. Это и надо править в первую очередь.
2. `limit` у Jump(B) у него 2.3-2.5, а не 0.42: Vulcan накапливает допуск после реальных подбросов
   Wind Burst. То есть у него спуф идёт ПОСЛЕ настоящего прыжка/смэша.
3. Величина спуфа 10.8 — это его настройка, не эталон. Подгонять «до 10.8» наугад не надо.

Аудит пишется в `audit-20261206-101724.jsonl` (RCON `audit status`).
План сравнения: взять отрезок по нашему игроку с теми же модулями (KillAura + MaceKiller),
сопоставить типы пакетов, onGround, дельты Y и порядок относительно PlayerInteractEntity,
затем править тайминг удара и порядок пакетов (а не величину).