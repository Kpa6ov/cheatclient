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
        HINTS.put("Scale", "Масштаб всего интерфейса.");
        HINTS.put("Case Sensitive", "Учитывать регистр: «Хуй» и «хуй» станут разными словами.");
        HINTS.put("Regex", "Считать строку регулярным выражением, а не обычным текстом.");
        HINTS.put("Open File", "Открыть список в блокноте. Файл перечитывается каждую секунду.");
        HINTS.put("File", "Имя файла в папке config. Кириллица и пробелы допустимы.");
        HINTS.put("Item", "Предмет-триггер: с него начинается своп на копьё.");
        HINTS.put("Action", "Что отправлять на копье: удар, использование или оба пакета.");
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

    static String of(String name) {
        return HINTS.get(name);
    }

    record Hint(String name, String text) {
    }
}
