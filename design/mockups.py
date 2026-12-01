"""Design mockups for the ClickGUI rework: grouped settings, accent cards, presets."""

from PIL import Image, ImageDraw, ImageFont
import os

FONT_DIR = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
OUT_DIR = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
os.makedirs(OUT_DIR, exist_ok=True)

BG = (14, 15, 18, 255)
SURFACE = (21, 23, 28, 255)
SURFACE_ALT = (26, 29, 35, 255)
HEADER = (25, 28, 34, 255)
BORDER = (35, 37, 44, 255)
TEXT = (232, 232, 236, 255)
DIM = (138, 140, 148, 255)
ACCENT = (107, 217, 138, 255)
DANGER = (224, 90, 90, 255)


def font(name, size):
    return ImageFont.truetype(os.path.join(FONT_DIR, name), size)


def rounded(draw, box, radius, fill=None, outline=None, width=1):
    draw.rounded_rectangle(box, radius=radius, fill=fill, outline=outline, width=width)


def text(draw, xy, value, f, fill):
    draw.text(xy, value, font=f, fill=fill)


def panel(draw, box, radius=8):
    rounded(draw, (box[0] + 2, box[1] + 4, box[2] + 2, box[3] + 4), radius, fill=(0, 0, 0, 60))
    rounded(draw, box, radius, fill=SURFACE, outline=BORDER)


def toggle(draw, x, y, on):
    track = ACCENT if on else (42, 45, 52, 255)
    rounded(draw, (x, y, x + 26, y + 14), 7, fill=track)
    knob_x = x + 13 if on else x + 1
    draw.ellipse((knob_x, y + 1, knob_x + 12, y + 13), fill=(240, 240, 245, 255))


def slider(draw, x, y, w, ratio):
    rounded(draw, (x, y, x + w, y + 3), 2, fill=(42, 45, 52, 255))
    filled = int(w * ratio)
    if filled > 2:
        rounded(draw, (x, y, x + filled, y + 3), 2, fill=ACCENT)
    cx = x + filled
    draw.ellipse((cx - 5, y - 5, cx + 5, y + 5), fill=ACCENT)


F_TITLE = font("inter_semibold.ttf", 19)
F_HEAD = font("inter_semibold.ttf", 14)
F_BODY = font("inter_medium.ttf", 13)
F_SMALL = font("inter_medium.ttf", 11)
F_TINY = font("inter_semibold.ttf", 10)


def mock_settings():
    img = Image.new("RGB", (1120, 780), (18, 20, 24))
    draw = ImageDraw.Draw(img, "RGBA")

    # window
    panel(draw, (40, 30, 1080, 750), 10)

    # sidebar
    rounded(draw, (40, 30, 300, 750), 10, fill=HEADER)
    text(draw, (62, 52), "cheatclient", F_TITLE, TEXT)
    text(draw, (62, 78), "combat · 12", F_SMALL, DIM)

    cats = [("Combat", True), ("Movement", False), ("Render", False), ("World", False),
            ("Misc", False), ("Extras", False)]
    y = 120
    for name, active in cats:
        if active:
            rounded(draw, (54, y - 6, 286, y + 20), 6, fill=(38, 60, 46, 255))
            rounded(draw, (54, y - 6, 57, y + 20), 2, fill=ACCENT)
            text(draw, (70, y - 2), name, F_HEAD, ACCENT)
        else:
            text(draw, (70, y - 2), name, F_HEAD, DIM)
        y += 36

    # search field
    rounded(draw, (320, 46, 1060, 78), 6, fill=SURFACE_ALT, outline=BORDER)
    text(draw, (336, 53), "поиск по модулям и настройкам", F_BODY, (110, 112, 120, 255))
    text(draw, (1012, 53), "Ctrl+F", F_SMALL, DIM)

    # module list (left column)
    modules = [("KillAura", True), ("AimAssist", False), ("AutoClicker", False),
               ("Criticals", True), ("Reach", False), ("Velocity", False), ("MaceKiller", False)]
    y = 96
    for name, on in modules:
        rounded(draw, (320, y, 560, y + 40), 6, fill=SURFACE if not on else (24, 32, 27, 255),
                outline=None if not on else (44, 74, 52, 255))
        if on:
            rounded(draw, (320, y, 323, y + 40), 2, fill=ACCENT)
        text(draw, (334, y + 11), name, F_HEAD, TEXT if on else DIM)
        toggle(draw, 520, y + 13, on)
        y += 46

    # expanded card with groups
    card = (580, 96, 1060, 720)
    panel(draw, card, 8)
    text(draw, (598, 110), "KillAura", F_TITLE, TEXT)
    text(draw, (598, 136), "Attacks nearby entities", F_SMALL, DIM)
    toggle(draw, 1010, 116, True)

    groups = [
        ("TARGET", [("FOV", "slider", 0.55, "72"), ("Range", "slider", 0.5, "3.0"),
                    ("Players", "toggle", 1, ""), ("Villagers", "toggle", 1, "")]),
        ("TIMING", [("Attack Chance", "slider", 0.85, "100"), ("Randomize Delay", "text", 0, "Vulcan"),
                    ("Shield Breaker", "toggle", 1, "")]),
        ("AIM", [("Silent Aim", "toggle", 1, ""), ("Trigger Lock", "toggle", 1, ""),
                 ("Lock Angle", "slider", 0.3, "5")]),
        ("BEHAVIOUR", [("Sort", "text", 0, "FOV"), ("Pause In Creative", "toggle", 0, "")]),
    ]

    y = 176
    for title, rows in groups:
        text(draw, (598, y), title, F_TINY, (100, 103, 112, 255))
        draw.line((598, y + 16, 1042, y + 16), fill=(30, 33, 39, 255))
        y += 28
        for name, kind, value, label in rows:
            text(draw, (598, y + 2), name, F_BODY, DIM)
            if kind == "slider":
                slider(draw, 800, y + 8, 150, value)
                text(draw, (965, y), label, F_BODY, TEXT)
            elif kind == "toggle":
                toggle(draw, 1016, y + 2, bool(value))
            else:
                text(draw, (1010 - draw.textlength(label, font=F_BODY), y), label, F_BODY, TEXT)
            y += 30
        y += 10

    img.save(os.path.join(OUT_DIR, "mock-1-settings.png"))


def mock_browser():
    img = Image.new("RGB", (1120, 700), (18, 20, 24))
    draw = ImageDraw.Draw(img, "RGBA")
    panel(draw, (40, 30, 1080, 670), 10)

    text(draw, (64, 52), "cheatclient", F_TITLE, TEXT)
    text(draw, (64, 80), "модулей активно: 7", F_SMALL, DIM)

    rounded(draw, (280, 46, 700, 78), 6, fill=SURFACE_ALT, outline=BORDER)
    text(draw, (296, 53), "killa", F_BODY, TEXT)
    draw.rectangle((296 + draw.textlength("killa", font=F_BODY), 53, 296 + draw.textlength("killa", font=F_BODY) + 1, 72), fill=ACCENT)

    tabs = ["Combat", "Movement", "Render", "World", "Misc", "Extras"]
    x = 720
    for index, tab in enumerate(tabs):
        active = index == 0
        text(draw, (x, 53), tab, F_BODY, ACCENT if active else DIM)
        if active:
            draw.line((x, 74, x + draw.textlength(tab, font=F_BODY), 74), fill=ACCENT, width=2)
        x += 14 + draw.textlength(tab, font=F_BODY)

    cards = [
        ("KillAura", "Attacks nearby entities", True, ["FOV", "Range", "Silent Aim"]),
        ("AimAssist", "Gently pulls the crosshair", False, ["FOV", "Speed"]),
        ("AutoClicker", "Clicks at a configured rate", False, ["CPSMin", "CPSMax"]),
        ("Criticals", "Forces critical hits", True, ["Mode"]),
        ("Reach", "Extends attack distance", False, ["EntityReach"]),
        ("Velocity", "Cancels knockback", False, ["Horizontal"]),
    ]
    x, y = 64, 118
    for name, desc, on, tags in cards:
        w, h = 320, 96
        rounded(draw, (x, y, x + w, y + h), 8, fill=(24, 32, 27, 255) if on else SURFACE,
                outline=(44, 74, 52, 255) if on else BORDER)
        if on:
            rounded(draw, (x, y, x + 3, y + h), 2, fill=ACCENT)
        text(draw, (x + 16, y + 14), name, F_HEAD, TEXT if on else DIM)
        text(draw, (x + 16, y + 36), desc, F_SMALL, (110, 112, 120, 255))
        tag_x = x + 16
        for tag in tags:
            tw = draw.textlength(tag, font=F_TINY) + 14
            rounded(draw, (tag_x, y + 62, tag_x + tw, y + 80), 4, fill=(30, 33, 39, 255))
            text(draw, (tag_x + 7, y + 64), tag, F_TINY, DIM)
            tag_x += tw + 6
        toggle(draw, x + w - 42, y + 14, on)
        x += w + 24
        if x > 900:
            x = 64
            y += h + 20

    img.save(os.path.join(OUT_DIR, "mock-2-browser.png"))


def mock_preset():
    img = Image.new("RGB", (1120, 640), (18, 20, 24))
    draw = ImageDraw.Draw(img, "RGBA")
    panel(draw, (40, 30, 1080, 610), 10)

    text(draw, (64, 52), "KillAura", F_TITLE, TEXT)
    text(draw, (64, 80), "пресеты модуля", F_SMALL, DIM)

    presets = [("arena-1.9", "601 мс · FOV 72 · Trigger Lock"), ("lobby-clean", "без silent, FOV 30"),
               ("test-orbit", "FOV 180 · Range 2.8")]
    y = 118
    for name, desc in presets:
        rounded(draw, (64, y, 560, y + 56), 8, fill=SURFACE, outline=BORDER)
        text(draw, (82, y + 12), name, F_HEAD, TEXT)
        text(draw, (82, y + 32), desc, F_SMALL, DIM)
        rounded(draw, (448, y + 16, 528, y + 40), 5, fill=(30, 33, 39, 255))
        text(draw, (462, y + 19), "загрузить", F_SMALL, ACCENT)
        y += 68

    rounded(draw, (64, y + 6, 240, y + 42), 6, fill=ACCENT)
    text(draw, (86, y + 14), "Сохранить пресет", F_BODY, (11, 12, 15, 255))

    # tooltip
    rounded(draw, (620, 140, 1050, 260), 8, fill=(22, 24, 30, 255), outline=(44, 74, 52, 255))
    text(draw, (640, 156), "Trigger Lock", F_HEAD, ACCENT)
    lines = ["Пока хитбокс цели под курсором, аура не наводит", "и только атакует. Прицел сдвинулся —",
             "наведение возвращается."]
    ly = 182
    for line in lines:
        text(draw, (640, ly), line, F_SMALL, (170, 172, 180, 255))
        ly += 20

    img.save(os.path.join(OUT_DIR, "mock-3-presets.png"))


mock_settings()
mock_browser()
mock_preset()
print("done")


def mock_hover():
    """Hover tooltip to the right of the module list; the settings panel never moves."""
    img = Image.new("RGB", (1120, 700), (18, 20, 24))
    draw = ImageDraw.Draw(img, "RGBA")
    panel(draw, (40, 30, 1080, 670), 10)

    text(draw, (64, 52), "Combat", F_TITLE, TEXT)
    text(draw, (64, 80), "7 модулей", F_SMALL, DIM)

    modules = [("KillAura", True, False), ("AimAssist", False, True),
               ("AutoClicker", False, False), ("Criticals", True, False),
               ("Reach", False, False), ("Velocity", False, False)]
    y = 112
    for name, on, hovered in modules:
        rounded(draw, (64, y, 344, y + 42), 6,
                fill=(26, 34, 28, 255) if hovered else (SURFACE if not on else (23, 30, 26, 255)),
                outline=(44, 74, 52, 255) if (hovered or on) else None)
        if on:
            rounded(draw, (64, y, 67, y + 42), 2, fill=ACCENT)
        text(draw, (78, y + 12), name, F_HEAD, TEXT if (on or hovered) else DIM)
        toggle(draw, 306, y + 14, on)
        y += 48

    # tooltip, right of the list, overlaying nothing that moves
    tip = (368, 112, 700, 322)
    rounded(draw, tip, 8, fill=(22, 24, 30, 245), outline=(44, 74, 52, 255))
    text(draw, (388, 128), "AimAssist", F_HEAD, ACCENT)
    text(draw, (388, 152), "Gently pulls the crosshair toward targets", F_SMALL, (170, 172, 180, 255))
    draw.line((388, 176, 680, 176), fill=(36, 39, 46, 255))
    text(draw, (388, 188), "БЫСТРЫЕ НАСТРОЙКИ", F_TINY, (100, 103, 112, 255))
    rows = [("FOV", "35°"), ("Range", "8"), ("Speed", "0.12")]
    ry = 210
    for name, value in rows:
        text(draw, (388, ry), name, F_BODY, DIM)
        text(draw, (680 - draw.textlength(value, font=F_BODY), ry), value, F_BODY, TEXT)
        ry += 24
    text(draw, (388, 286), "ЛКМ — включить · ПКМ — открыть", F_SMALL, (110, 112, 120, 255))

    # fixed settings panel stays where it is
    panel(draw, (720, 112, 1056, 640), 8)
    text(draw, (740, 128), "KillAura", F_TITLE, TEXT)
    text(draw, (740, 156), "Attacks nearby entities", F_SMALL, DIM)
    toggle(draw, 1006, 132, True)
    text(draw, (740, 196), "TARGET", F_TINY, (100, 103, 112, 255))
    draw.line((740, 212, 1036, 212), fill=(30, 33, 39, 255))
    yy = 226
    for name, ratio, label in [("FOV", 0.55, "72"), ("Range", 0.5, "3.0")]:
        text(draw, (740, yy + 2), name, F_BODY, DIM)
        slider(draw, 860, yy + 8, 110, ratio)
        text(draw, (1000, yy), label, F_BODY, TEXT)
        yy += 30
    text(draw, (740, yy), "Players", F_BODY, DIM)
    toggle(draw, 1010, yy + 2, True)
    yy += 30
    text(draw, (740, yy), "Villagers", F_BODY, DIM)
    toggle(draw, 1010, yy + 2, True)
    yy += 44
    text(draw, (740, yy), "AIM", F_TINY, (100, 103, 112, 255))
    draw.line((740, yy + 16, 1036, yy + 16), fill=(30, 33, 39, 255))
    yy += 30
    for name in ("Silent Aim", "Trigger Lock"):
        text(draw, (740, yy), name, F_BODY, DIM)
        toggle(draw, 1010, yy + 2, True)
        yy += 30
    text(draw, (740, yy), "Lock Angle", F_BODY, DIM)
    slider(draw, 860, yy + 8, 110, 0.3)
    text(draw, (1000, yy), "5", F_BODY, TEXT)

    img.save(os.path.join(OUT_DIR, "mock-4-hover.png"))

mock_hover()
print('hover done')


def columns_image(open_module):
    """Three columns: categories, modules, then settings or the hover hint."""
    img = Image.new("RGB", (1120, 700), (18, 20, 24))
    draw = ImageDraw.Draw(img, "RGBA")
    panel(draw, (30, 24, 1090, 676), 10)

    # column 1: categories
    rounded(draw, (30, 24, 236, 676), 10, fill=HEADER)
    text(draw, (50, 44), "cheatclient", F_HEAD, TEXT)
    text(draw, (50, 66), "модулей активно: 7", F_SMALL, DIM)
    cats = ["Combat", "Movement", "Render", "World", "Misc", "Extras"]
    y = 106
    for index, name in enumerate(cats):
        active = index == 0
        if active:
            rounded(draw, (42, y - 6, 224, y + 20), 6, fill=(38, 60, 46, 255))
            rounded(draw, (42, y - 6, 45, y + 20), 2, fill=ACCENT)
            text(draw, (58, y - 2), name, F_HEAD, ACCENT)
        else:
            text(draw, (58, y - 2), name, F_HEAD, DIM)
        y += 34

    # column 2: modules
    text(draw, (256, 44), "Combat", F_HEAD, TEXT)
    rounded(draw, (256, 68, 552, 96), 6, fill=SURFACE_ALT, outline=BORDER)
    text(draw, (270, 74), "поиск", F_SMALL, (110, 112, 120, 255))

    modules = [("KillAura", True, False), ("AimAssist", False, True), ("AutoClicker", False, False),
               ("Criticals", True, False), ("Reach", False, False), ("Velocity", False, False)]
    y = 110
    for name, on, hovered in modules:
        rounded(draw, (256, y, 552, y + 40), 6,
                fill=(26, 34, 28, 255) if hovered else (SURFACE if not on else (23, 30, 26, 255)),
                outline=(44, 74, 52, 255) if (hovered or on) else None)
        if on:
            rounded(draw, (256, y, 259, y + 40), 2, fill=ACCENT)
        text(draw, (272, y + 11), name, F_BODY, TEXT if (on or hovered) else DIM)
        toggle(draw, 512, y + 13, on)
        y += 46

    # column 3
    if open_module:
        panel(draw, (576, 24 + 0, 1090, 676), 8)
        text(draw, (596, 44), "KillAura", F_TITLE, TEXT)
        text(draw, (596, 72), "Attacks nearby entities", F_SMALL, DIM)
        toggle(draw, 1032, 48, True)
        yy = 116
        for group, rows in [
            ("TARGET", [("FOV", "slider", 0.55, "72"), ("Range", "slider", 0.5, "3.0"),
                        ("Players", "flag", 1, ""), ("Villagers", "flag", 1, "")]),
            ("AIM", [("Silent Aim", "flag", 1, ""), ("Trigger Lock", "flag", 1, ""),
                     ("Lock Angle", "slider", 0.3, "5")]),
        ]:
            text(draw, (596, yy), group, F_TINY, (100, 103, 112, 255))
            draw.line((596, yy + 16, 1068, yy + 16), fill=(30, 33, 39, 255))
            yy += 30
            for name, kind, value, label in rows:
                text(draw, (596, yy + 2), name, F_BODY, DIM)
                if kind == "slider":
                    slider(draw, 830, yy + 8, 150, value)
                    text(draw, (995, yy), label, F_BODY, TEXT)
                else:
                    toggle(draw, 1040, yy + 2, bool(value))
                yy += 32
            yy += 12
    else:
        rounded(draw, (576, 24, 1090, 676), 8, fill=(20, 22, 27, 255))
        text(draw, (596, 44), "AimAssist", F_TITLE, ACCENT)
        text(draw, (596, 74), "Gently pulls the crosshair toward targets", F_BODY, (170, 172, 180, 255))
        draw.line((596, 104, 1068, 104), fill=(34, 37, 44, 255))
        text(draw, (596, 118), "БЫСТРЫЕ НАСТРОЙКИ", F_TINY, (100, 103, 112, 255))
        yy = 146
        for name, value in [("FOV", "35°"), ("Range", "8"), ("Speed", "0.12")]:
            text(draw, (596, yy), name, F_BODY, DIM)
            text(draw, (1060 - draw.textlength(value, font=F_BODY), yy), value, F_BODY, TEXT)
            yy += 28
        draw.line((596, 238, 1068, 238), fill=(34, 37, 44, 255))
        text(draw, (596, 252), "ЛКМ — включить · ПКМ — открыть настройки", F_SMALL, (110, 112, 120, 255))
        text(draw, (596, 440), "настройки другого модуля не открыты —", F_SMALL, (90, 92, 100, 255))
        text(draw, (596, 458), "третий столбец свободен под подсказку", F_SMALL, (90, 92, 100, 255))

    return img


def mock_columns():
    columns_image(False).save(os.path.join(OUT_DIR, "mock-5-hint-column.png"))
    columns_image(True).save(os.path.join(OUT_DIR, "mock-6-settings-column.png"))

mock_columns()
print('columns done')
