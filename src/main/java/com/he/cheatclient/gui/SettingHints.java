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
    }

    private SettingHints() {
    }

    static String of(String name) {
        return HINTS.get(name);
    }

    record Hint(String name, String text) {
    }
}
