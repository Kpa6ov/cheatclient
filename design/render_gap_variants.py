"""Renders pill variants with different icon-to-text gaps for the user to pick."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
FONT_DIR = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")
os.makedirs(OUT, exist_ok=True)

SS = 4
BG = (11, 12, 16)
PILL = (11, 12, 16, 138)
BORDER = (255, 255, 255, 34)
TEXT = (232, 232, 236)
ACCENT = (107, 217, 138)

VARIANTS = [-2, -1, 0, 1, 2]


def render(delta, label_text, glyph):
    height = 12 * SS
    pad = 4 * SS
    f_text = ImageFont.truetype(os.path.join(FONT_DIR, "inter_medium.ttf"), int(8.5 * SS))
    f_icon = ImageFont.truetype(ICONS, int(9.5 * SS))

    icon_x = pad - 3 * SS
    advance = f_icon.getlength(glyph)
    text_x = icon_x + advance + delta * SS
    width = int(text_x + f_text.getlength(label_text) + pad)

    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([0, 0, width - 1, height - 1], radius=height // 2,
                           fill=PILL, outline=BORDER)
    draw.text((icon_x, height // 2), glyph, font=f_icon, fill=ACCENT, anchor="lm")
    draw.text((text_x, height // 2), label_text, font=f_text, fill=TEXT, anchor="lm")
    return img


def main():
    rows = [("100 FPS", "\ue30c")] * 1
    images = [(d, render(d, "100 FPS", "\ue30c")) for d in VARIANTS]

    label_font = ImageFont.truetype(os.path.join(FONT_DIR, "inter_medium.ttf"), 13)
    width = 420
    row_h = 92
    canvas = Image.new("RGBA", (width, 20 + row_h * len(images)), BG)
    draw = ImageDraw.Draw(canvas)

    y = 12
    for delta, img in images:
        caption = f"зазор {delta:+d} px от глифа" if delta else "зазор 0 px (вплотную к глифу)"
        draw.text((16, y), caption, font=label_font, fill=(150, 152, 160))
        pill = img.resize((img.width // SS, img.height // SS), Image.LANCZOS)
        zoom = img.resize((img.width // SS * 3, img.height // SS * 3), Image.LANCZOS)
        canvas.alpha_composite(pill, (16, y + 18))
        canvas.alpha_composite(zoom, (150, y + 4))
        y += row_h

    path = os.path.join(OUT, "pill-gap-variants.png")
    canvas.convert("RGB").save(path)
    print(path)


if __name__ == "__main__":
    main()
