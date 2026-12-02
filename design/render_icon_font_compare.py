"""Compares our 8x8 pixel mask against a real icon font at in-game size."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
INTER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = r"C:\Windows\Fonts\SegoeIcons.ttf"
os.makedirs(OUT, exist_ok=True)

BG = (11, 12, 16)
PILL = (30, 32, 40)
BORDER = (70, 72, 84)
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)

MASK_B1 = [
    "........",
    "..####..",
    ".#....#.",
    "#...##.#",
    "#..##..#",
    "########",
    "........",
    "........",
]

GLYPHS = [
    ("E7F4", "монитор"),
    ("E823", "часы"),
    ("E9D9", "скорость?"),
    ("E77B", "игрок"),
]


def draw_mask(draw, mask, x, y, scale, color):
    for row, line in enumerate(mask):
        for col, ch in enumerate(line):
            if ch == "#":
                draw.rectangle([x + col * scale, y + row * scale,
                                x + (col + 1) * scale - 1, y + (row + 1) * scale - 1],
                               fill=color)


def main():
    label = ImageFont.truetype(os.path.join(INTER, "inter_medium.ttf"), 14)
    small_label = ImageFont.truetype(os.path.join(INTER, "inter_medium.ttf"), 12)
    value = ImageFont.truetype(os.path.join(INTER, "inter_semibold.ttf"), 18)
    icon_small = ImageFont.truetype(ICONS, 10)
    icon_big = ImageFont.truetype(ICONS, 44)
    icon_pill = ImageFont.truetype(ICONS, 9)

    width, height = 640, 300
    img = Image.new("RGB", (width, height), BG)
    draw = ImageDraw.Draw(img)

    draw.text((16, 12), "Наш пиксель-арт (8x8, без сглаживания)", font=label, fill=TEXT)
    draw.rounded_rectangle([16, 36, 166, 68], radius=16, fill=PILL, outline=BORDER)
    draw_mask(draw, MASK_B1, 22, 46, 2, ACCENT)
    draw.text((48, 42), "5.7", font=value, fill=ACCENT)
    big_y = 44
    draw_mask(draw, MASK_B1, 200, big_y, 10, ACCENT)

    draw.text((16, 126), "Иконочный шрифт Segoe Fluent Icons (вектор, сглаживание)", font=label, fill=TEXT)
    y = 150
    for code, name in GLYPHS:
        ch = chr(int(code, 16))
        draw.rounded_rectangle([16, y, 166, y + 32], radius=16, fill=PILL, outline=BORDER)
        draw.text((22, y + 6), ch, font=icon_pill, fill=ACCENT)
        draw.text((48, y + 6), "5.7", font=value, fill=ACCENT)
        draw.text((200, y - 6), ch, font=icon_big, fill=ACCENT)
        draw.text((262, y + 8), f"{code} — {name}", font=small_label, fill=TEXT)
        y += 36

    path = os.path.join(OUT, "icon-font-compare.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
