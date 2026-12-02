"""Renders HUD icon candidates at 10x and 4x on a pill background for visual review."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
FONT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
os.makedirs(OUT, exist_ok=True)

SCALE = 10
PAD = 8
ROW_H = 108
BG = (11, 12, 16)
PILL = (30, 32, 40)
BORDER = (70, 72, 84)
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)

CANDIDATES = [
    ("A2: стрелка + дуга", [
        "........",
        ".....##.",
        ".....##.",
        "....#...",
        "...#....",
        "........",
        ".#....#.",
        "..####..",
    ]),
    ("B1: циферблат со стрелкой", [
        "........",
        "..####..",
        ".#....#.",
        "#...##.#",
        "#..##..#",
        "########",
        "........",
        "........",
    ]),
    ("B2: шевроны вперёд", [
        "........",
        "#...#...",
        "##..##..",
        "###.###.",
        "##..##..",
        "#...#...",
        "........",
        "........",
    ]),
    ("B3: молния", [
        "....##..",
        "...##...",
        "..##....",
        ".#####..",
        "....##..",
        "...##...",
        "..##....",
        ".##.....",
    ]),
]


def draw_mask(draw, mask, x, y, scale, color):
    for row, line in enumerate(mask):
        for col, ch in enumerate(line):
            if ch == "#":
                draw.rectangle(
                    [x + col * scale, y + row * scale,
                     x + (col + 1) * scale - 1, y + (row + 1) * scale - 1],
                    fill=color)


def main():
    label_font = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), 15)
    value_font = ImageFont.truetype(os.path.join(FONT, "inter_semibold.ttf"), 20)

    width = 620
    height = ROW_H * len(CANDIDATES) + 16
    img = Image.new("RGB", (width, height), BG)
    draw = ImageDraw.Draw(img)

    for index, (title, mask) in enumerate(CANDIDATES):
        top = 8 + index * ROW_H
        pill_h = 40
        pill_w = 150
        draw.rounded_rectangle([14, top, 14 + pill_w, top + pill_h],
                               radius=pill_h // 2, fill=PILL, outline=BORDER)
        draw_mask(draw, mask, 14 + PAD, top + (pill_h - 8 * 4) // 2, 4, ACCENT)
        draw.text((14 + 48, top + 10), "5.7", font=value_font, fill=ACCENT)

        big_x = 210
        big_y = top + (ROW_H - 8 * SCALE) // 2 + 4
        draw.rounded_rectangle([big_x - 10, big_y - 10,
                                big_x + 8 * SCALE + 10, big_y + 8 * SCALE + 10],
                               radius=8, fill=(18, 20, 26), outline=BORDER)
        draw_mask(draw, mask, big_x, big_y, SCALE, ACCENT)
        draw.text((big_x + 8 * SCALE + 22, top + 40), title, font=label_font, fill=TEXT)

    path = os.path.join(OUT, "icon-speed-all.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
