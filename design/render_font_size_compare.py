"""Compares HUD text at 10 px and 8.6 px inside the pill style."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
FONT_DIR = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")
os.makedirs(OUT, exist_ok=True)

SS = 4  # supersample factor

BG = (11, 12, 16)
PILL = (11, 12, 16, 138)
BORDER = (255, 255, 255, 34)
TEXT = (232, 232, 236)
ACCENT = (107, 217, 138)

ROWS = [
    ("10 px (сейчас)", 10.0),
    ("8.6 px (предлагаю)", 8.6),
]


def render_variant(size, scale):
    """Draws one pill at 4x and returns a cropped image."""
    height = 12 * SS
    pad = 4 * SS
    icon = 8 * SS
    text_px = int(round(size * SS))
    f_text = ImageFont.truetype(os.path.join(FONT_DIR, "inter_medium.ttf"), text_px)
    f_icon = ImageFont.truetype(ICONS, int(round(9.5 * SS)))

    label = "X:-67 Y:-14 Z:-88"
    width = pad * 2 + icon + 6 * SS + int(f_text.getlength(label)) + 6 * SS

    img = Image.new("RGBA", (width, height), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([0, 0, width - 1, height - 1], radius=height // 2,
                           fill=PILL, outline=BORDER)
    draw.text((pad - 1 * SS, height // 2), "\ue87a", font=f_icon,
              fill=ACCENT, anchor="lm")
    draw.text((pad + icon + 4 * SS, height // 2), label, font=f_text,
              fill=TEXT, anchor="lm")
    return img


def main():
    rows = []
    for title, size in ROWS:
        rows.append((title, size, render_variant(size, SS)))

    max_w = max(max(img.width // SS, img.width // SS * 3) for _, _, img in rows)
    label_h = 18
    canvas_w = max_w + 32
    canvas_h = 16 + len(rows) * (label_h + 12 + 12 * 3 + 10)
    canvas = Image.new("RGBA", (canvas_w, canvas_h), BG)
    draw = ImageDraw.Draw(canvas)
    f_cap = ImageFont.truetype(os.path.join(FONT_DIR, "inter_medium.ttf"), 12)

    y = 12
    for title, size, img in rows:
        draw.text((16, y), title, font=f_cap, fill=(150, 152, 160))
        y += label_h
        pill = img.resize((img.width // SS, img.height // SS), Image.LANCZOS)
        canvas.alpha_composite(pill, (16, y))
        # zoomed copy at 3x for inspection
        zoom = img.resize((img.width // SS * 3, img.height // SS * 3), Image.LANCZOS)
        y += 12 + 12
        canvas.alpha_composite(zoom, (16, y))
        y += zoom.height + 8

    canvas = canvas.convert("RGB")
    path = os.path.join(OUT, "hud-font-size-compare.png")
    canvas.save(path)
    print(path)


if __name__ == "__main__":
    main()
