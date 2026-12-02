"""Renders candidate Material Icons codepoints with labels so we can pick ours."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
INTER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font\inter_medium.ttf"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")

CODES = [
    "e8f6", "e1a1", "e1a6", "e40e", "e0e6", "e2b6", "e4e2", "e405", "e8d6", "e1d7", "e3c9", "e8b9", "e6c4", "e02f", "e1a9", "e8e9",
]


def main():
    cols = 8
    cell_w, cell_h = 96, 92
    rows = (len(CODES) + cols - 1) // cols
    img = Image.new("RGB", (cols * cell_w, rows * cell_h), (14, 15, 19))
    draw = ImageDraw.Draw(img)
    label = ImageFont.truetype(INTER, 12)
    big = ImageFont.truetype(ICONS, 40)

    for index, code in enumerate(CODES):
        x = (index % cols) * cell_w
        y = (index // cols) * cell_h
        draw.text((x + 10, y + 6), code, font=label, fill=(150, 152, 160))
        try:
            draw.text((x + 24, y + 24), chr(int(code, 16)), font=big, fill=(107, 217, 138))
        except Exception:
            pass

    path = os.path.join(OUT, "material-codepoints.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
