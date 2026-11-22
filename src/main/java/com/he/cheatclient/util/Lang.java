package com.he.cheatclient.util;

import java.util.HashMap;
import java.util.Map;

/**
 * Display-only Russian hints. Module and setting names stay English so config
 * keys and code comparisons never depend on the language.
 */
public final class Lang {
    private static final Map<String, String> HINTS = new HashMap<>();

    static {
        HINTS.put("KillAura", "Бьёт цели в FOV, плавно доворачивая камеру; движение мышью отпускает цель на время; FOV 0 — только под прицелом; Reaction — задержка реакции, Rhythm — разброс интервалов; друзья игнорируются");
        HINTS.put("MaceKiller", "Legit — автоатака булавой в падении: ждёт последний момент перед приземлением или выходом цели из радиуса, чтобы смаш был максимальным; Force — без автоатаки, подделывает падение на SpoofFall блоков при твоём ударе (палится на Grim/Vulcan)");
        HINTS.put("Hitboxes", "Увеличивает хитбоксы игроков и мобов только на клиенте; срабатывает удар, даже если прицел чуть мимо; сервер видит настоящий хитбокс");
        HINTS.put("AimAssist", "Тянет прицел к ближайшей точке хитбокса в пределах FOV");
        HINTS.put("AutoClicker", "Автоматически кликает с заданной скоростью");
        HINTS.put("Reach", "Увеличивает дальность удара и взаимодействия");
        HINTS.put("Criticals", "Packet — криты сразу, но с подменой пакетов; Legit — обычные прыжки");
        HINTS.put("Velocity", "Уменьшает отбрасывание от ударов");
        HINTS.put("Sprint", "Держит спринт без удержания клавиши");
        HINTS.put("Fly", "Полёт в творческом стиле");
        HINTS.put("Speed", "Ускоряет движение по земле");
        HINTS.put("NoFall", "Убирает урон от падения");
        HINTS.put("Step", "Позволяет подниматься на блоки выше");
        HINTS.put("Jesus", "Ходьба по воде и лаве");
        HINTS.put("Spider", "Лазание по стенам");
        HINTS.put("HUD", "Водяной знак и список включённых модулей");
        HINTS.put("PlayerESP", "Рамки: красный вдали и зелёный вблизи, радуга, свой цвет у друзей; окно с иконками и зачарованиями");
        HINTS.put("ChestESP", "Подсвечивает сундуки, бочки, шалкеры и предметы");
        HINTS.put("StorageESP", "Подсвечивает воронки, печи и раздатчики");
        HINTS.put("Tracers", "Стрелки у прицела показывают направление на игроков");
        HINTS.put("Freecam", "Камера отлетает, а тело остаётся на месте как точка возврата");
        HINTS.put("Fullbright", "Максимальная яркость мира без изменения настроек игры");
        HINTS.put("Scaffold", "Ставит блоки под ноги и вперёд");
        HINTS.put("AutoTool", "Выбирает лучший инструмент для блока");
        HINTS.put("Nuker", "Ломает только блок под прицелом в пределах дальности");
        HINTS.put("FastPlace", "Убирает задержку между установками");
        HINTS.put("Timer", "Ускоряет или замедляет игровое время");
        HINTS.put("XRay", "Показывает все руды и хранилища сквозь блоки");
        HINTS.put("AntiAFK", "Периодически двигается, чтобы не кикнуло за АФК");
        HINTS.put("AutoRespawn", "Мгновенно возрождает после смерти");
        HINTS.put("ChatSpammer", "Отправляет сообщения из файла; задержка в тиках");
        HINTS.put("NameProtect", "Скрывает ваш ник в подписях");
        HINTS.put("PacketLogger", "Пишет пакеты в файл; путь показывается при включении");
        HINTS.put("Multiacc", "Несколько оффлайн-аккаунтов в одном окне: все остаются онлайн в фоне, Menu Key — окно аккаунтов, Chat Key — чат со всех аккаунтов сразу; команды -acc add|connect|switch|stop");
    }

    private Lang() {
    }

    public static String hint(String name) {
        return HINTS.getOrDefault(name, "");
    }
}
