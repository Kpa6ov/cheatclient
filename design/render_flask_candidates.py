"""Shows flask glyph candidates from different icon fonts."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
INTER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font\inter_medium.ttf"
TMP = os.path.join(os.environ["TEMP"], "fonts")
FA = os.path.join(TMP, "fa_solid.ttf")
MS = os.path.join(TMP, "material_symbols_outlined.ttf")
MI = os.path.join(TMP, "material_icons_outlined.otf")

BG = (11, 12, 16)
PILL = (30, 32, 40)
BORDER = (70, 72, 84)
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)

CANDIDATES = [
    ("Font Awesome flask (f0c3)", FA, "\uf0c3"),
    ("Font Awesome vial (f492)", FA, "\uf492"),
    ("Font Awesome flask-vial (e4f4)", FA, "\ue4f4"),
    ("Material Symbols «science»", MS, "science"),
    ("Material Icons «science»", MI, "science"),
]


def main():
    label = ImageFont.truetype(INTER, 13)
    small = ImageFont.truetype(INTER, 11)
    value = ImageFont.truetype(INTER, 18)

    width, height = 560, 40 + len(CANDIDATES) * 58
    img = Image.new("RGB", (width, height), BG)
    draw = ImageDraw.Draw(img)
    draw.text((16, 10), "Кандидаты в иконку зелий", font=label, fill=TEXT)

    y = 44
    for title, path, glyph in CANDIDATES:
        if not os.path.exists(path):
            continue
        try:
            small_icon = ImageFont.truetype(path, 9)
            big_icon = ImageFont.truetype(path, 40)
        except Exception:
            continue
        draw.rounded_rectangle([16, y, 150, y + 44], radius=22, fill=PILL, outline=BORDER)
        draw.text((24, y + 12), glyph, font=small_icon, fill=ACCENT)
        draw.text((50, y + 10), "3:41", font=value, fill=ACCENT)
        draw.text((170, y - 4), glyph, font=big_icon, fill=ACCENT)
        draw.text((222, y + 14), title, font=small, fill=TEXT)
        y += 58

    path = os.path.join(OUT, "flask-candidates.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
