"""Shows how the same GUI line reads in different text fonts."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
INTER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font\inter_semibold.ttf"
WIN = r"C:\Windows\Fonts"
os.makedirs(OUT, exist_ok=True)

BG = (11, 12, 16)
CARD = (22, 24, 30)
BORDER = (48, 50, 60)
TEXT = (232, 232, 236)
DIM = (138, 140, 148)
ACCENT = (107, 217, 138)

FONTS = [
    ("Inter (сейчас)", INTER),
    ("Bahnschrift", os.path.join(WIN, "bahnschrift.ttf")),
    ("Segoe UI Semibold", os.path.join(WIN, "seguisb.ttf")),
    ("Corbel Bold", os.path.join(WIN, "corbelb.ttf")),
    ("Franklin Gothic", os.path.join(WIN, "framd.ttf")),
]


def main():
    width, height = 620, 60 + len(FONTS) * 62
    img = Image.new("RGB", (width, height), BG)
    draw = ImageDraw.Draw(img)

    title_font = ImageFont.truetype(INTER, 14)
    draw.text((16, 12), "Одна и та же строка интерфейса разными шрифтами", font=title_font, fill=DIM)

    y = 44
    for name, path in FONTS:
        if not os.path.exists(path):
            continue
        draw.rounded_rectangle([16, y, 604, y + 50], radius=8, fill=CARD, outline=BORDER)
        f_title = ImageFont.truetype(path, 18)
        f_body = ImageFont.truetype(path, 14)
        draw.text((32, y + 8), "KillAura", font=f_title, fill=TEXT)
        draw.text((32, y + 28), "Range 3.0 · Trigger Lock · 67 ms", font=f_body, fill=DIM)
        draw.text((470, y + 16), "3.0", font=f_title, fill=ACCENT)
        draw.text((516, y + 20), name, font=ImageFont.truetype(INTER, 11), fill=DIM)
        y += 62

    path = os.path.join(OUT, "text-font-compare.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
