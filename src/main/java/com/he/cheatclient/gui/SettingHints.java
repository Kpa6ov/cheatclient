package com.he.cheatclient.gui;

import java.util.HashMap;
import java.util.Map;

/** One-line explanations shown when the cursor rests on a setting name. */
final class SettingHints {
    private static final Map<String, String> HINTS = new HashMap<>();

    static {
        HINTS.put("Range", "Дистанция удара. Выше 2.9 сервер может посчитать Reach.");
        HINTS.put("FOV", "Угол обзора ауры. 180 — цель со спины, 30 — только перед собой.");
        HINTS.put("Silent Aim", "Поворот уходит серверу, камера остаётся твоей.");
        HINTS.put("Trigger Lock", "Стоишь на цели — аура только бьёт, не наводит.");
        HINTS.put("Lock Angle", "Насколько точно надо смотреть, чтобы включился триггер.");
        HINTS.put("MinFall", "Минимальная высота падения для булавы.");
        HINTS.put("MinCharge", "Заряд удара, при котором бьёт сразу; ниже — только в последний шанс.");
        HINTS.put("Cone", "Угол, в котором ищется цель для смаша.");
        HINTS.put("Delay", "Пауза перед действием, мс.");
        HINTS.put("Attempts", "Сколько попыток делает модуль.");
        HINTS.put("Sort", "Как выбирается цель: ближайшая, по здоровью, по углу.");
        HINTS.put("Ignore Walls", "Бить сквозь стены без проверки видимости.");
        HINTS.put("Ignore Vanished", "Не брать игроков, которых нет в списке сервера.");
        HINTS.put("Pause In Creative", "Не работать в креативе — полезно на спавне.");
        HINTS.put("Disable On Death", "Выключаться после смерти.");
        HINTS.put("Hue", "Цвет акцента интерфейса.");
        HINTS.put("Opacity", "Прозрачность фона панелей.");
        HINTS.put("Auto Collapse", "Сворачивает плеер на паузе. Наведи на плеер в инвентаре, чтобы открыть перемотку.");
        HINTS.put("Host", "После смены адреса relay включите ClientChat заново.");
        HINTS.put("Редактор прицела", "Открыть редактор. Предпросмотр не включает модуль.");
        HINTS.put("Оформление HUD", "Предпросмотр экипировки и плашки имени. Редактор не включает модули.");
        HINTS.put("ItemHudScale", "Масштаб экипировки и плашки имени, 70–150%.");
        HINTS.put("Share Server", "Показывать участникам текущий публичный сервер и его адрес. По умолчанию выключено.");
        HINTS.put("Message Sound", "Звук входящих сообщений: Minecraft, свой файл или без звука.");
        HINTS.put("Message Volume", "Громкость только уведомлений ClientChat.");
        HINTS.put("Sound File", "Выбрать локальный WAV или OGG, прослушать или сбросить.");
        HINTS.put("Scale", "Масштаб всего интерфейса.");
        HINTS.put("Case Sensitive", "Учитывать регистр: «Хуй» и «хуй» станут разными словами.");
        HINTS.put("Regex", "Считать строку регулярным выражением, а не обычным текстом.");
        HINTS.put("Open File", "Открыть список в блокноте. Файл перечитывается каждую секунду.");
        HINTS.put("File", "Имя файла в папке config. Кириллица и пробелы допустимы.");
        HINTS.put("Item", "Предмет-триггер: с него начинается своп на копьё.");
        HINTS.put("Action", "Выбрать действие для совпавшего сообщения.");
        HINTS.put("Restore After", "Через сколько тиков вернуть прежний слот. 1 — рано, 2 обычно хватает.");
        HINTS.put("Air Swing", "Срабатывать по воздуху, без цели под прицелом.");
        HINTS.put("Hold", "Сколько тиков держать кнопку использования на копье.");
        HINTS.put("Double Click", "Окно двойного клика: быстрее — цель ауры, медленнее — друг.");
        HINTS.put("On Ground", "Клик по блоку — ветряной заряд.");
        HINTS.put("On Air", "Клик по воздуху — эндер-пёрл.");
        HINTS.put("On Entity", "Клик по игроку: один — в друзья, два — цель для ауры.");
        HINTS.put("Window", "Сколько секунд считать повторы одним сообщением.");
        HINTS.put("DelayTicks", "Пауза между сообщениями в тиках. 20 тиков = 1 секунда.");
        HINTS.put("Priority Manual", "Цель под прицелом важнее сортировки.");
    }

    private SettingHints() {
    }

    static String of(com.he.cheatclient.module.Module owner, String name) {
        if (owner instanceof com.he.cheatclient.module.extras.AutoArmor && name.equals("Keep Elytra")) {
            return "Не заменять надетые элитры нагрудником. Остальные части брони подбираются как обычно.";
        }
        if (owner instanceof com.he.cheatclient.module.combat.SpearSwap && name.equals("Item")) {
            return "Предметы, с которыми разрешён свап на копьё. Пустой список отключает срабатывание.";
        }
        if (owner instanceof com.he.cheatclient.module.extras.MiddleClickPearl) {
            return switch (name) {
                case "Delay" -> "Пауза между использованиями пёрла и ветряного заряда, мс. На клики по игроку не влияет.";
                case "Double Click" -> "Окно двойного клика по одному игроку. Одиночный клик меняет статус друга после ожидания.";
                case "On Entity" -> "Клик по игроку: один — добавить или убрать друга, два — выбрать цель ауры.";
                default -> of(name);
            };
        }
        if (owner instanceof com.he.cheatclient.module.extras.Nametags) {
            return switch (name) {
                case "Range" -> "Дальность подписи. За пределами остаётся ванильное имя.";
                case "Ping" -> "Показывать задержку, если она известна из списка игроков.";
                case "Prefix" -> "Показывать префикс команды или списка игроков, если он задан.";
                case "PlateOpacity" -> "Прозрачность фона плашки. Текст остаётся видимым.";
                default -> of(name);
            };
        }
        if (owner instanceof com.he.cheatclient.module.render.PlayerESP && name.equals("Range")) {
            return "На каком расстоянии показывать экипировку и рамки игроков.";
        }
        if (owner instanceof com.he.cheatclient.module.combat.NoMiss) {
            return switch (name) {
                case "Players" -> "Разрешать ручные удары по игрокам.";
                case "Hostile Mobs" -> "Разрешать ручные удары по враждебным мобам.";
                case "Passive Mobs" -> "Разрешать ручные удары по остальным мобам, включая нейтральных.";
                case "Other Entities" -> "Разрешать удары по стойкам для брони, лодкам и другим сущностям.";
                case "Block Breaking" -> "Разрешать начало и удержание добычи блока.";
                case "Weapon Only" -> "Применять фильтр только с мечом, топором, копьём, булавой или трезубцем.";
                case "Swing Animation" -> "При отмене клика показывать взмах только у тебя, без отправки на сервер.";
                default -> of(name);
            };
        }
        if (owner instanceof com.he.cheatclient.module.combat.FullCharge) {
            return switch (name) {
                case "Charge" -> "Минимальный заряд для ручного удара по сущности, в процентах.";
                case "Weapon Only" -> "Проверять заряд только с мечом, топором, копьём, булавой или трезубцем.";
                case "Show Indicator" -> "Показывать готовность удара рядом с прицелом.";
                case "Swing Animation" -> "При отмене клика показывать взмах только у тебя, без отправки на сервер.";
                default -> of(name);
            };
        }
        return of(name);
    }

    static String label(com.he.cheatclient.module.Module owner, String name) {
        if (owner instanceof com.he.cheatclient.module.extras.AutoArmor && name.equals("Keep Elytra")) {
            return "Сохранять элитры";
        }
        if (owner instanceof com.he.cheatclient.module.combat.SpearSwap && name.equals("Item")) {
            return "Предметы";
        }
        if (owner instanceof com.he.cheatclient.module.combat.FullCharge && name.equals("Charge")) {
            return "Заряд, %";
        }
        if (owner instanceof com.he.cheatclient.module.extras.Nametags) {
            return switch (name) {
                case "Range" -> "Дальность";
                case "Health" -> "Здоровье";
                case "Distance" -> "Расстояние";
                case "Ping" -> "Пинг";
                case "Prefix" -> "Префикс";
                case "PlateOpacity" -> "Фон плашки";
                default -> name;
            };
        }
        if (owner instanceof com.he.cheatclient.module.render.PlayerESP) {
            return switch (name) {
                case "ItemArmor" -> "Броня";
                case "ItemOffhand" -> "Вторая рука";
                case "ItemEnchantments" -> "Зачарования";
                case "ItemHudScale" -> "Масштаб HUD";
                default -> name;
            };
        }
        return name;
    }

    static String of(String name) {
        String shared=HINTS.get(name);
        return shared!=null?shared:com.he.cheatclient.module.render.StatisticsHud.hint(name);
    }

    record Hint(String name, String text) {
    }
}
