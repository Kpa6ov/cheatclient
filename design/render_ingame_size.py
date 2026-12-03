"""Composites the configured player onto the user's real screenshot at his GUI scale."""

from PIL import Image, ImageDraw, ImageFont
import os

BASE = r"C:\Users\wwwKp\AppData\Roaming\ModrinthApp\profiles\Fabric 1.21.11\screenshots\hud-debug-023211.png"
FONT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")
COVER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\run\config\cheatclient\media-cover.png"
OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design\in-game-size-preview.png"

SCALE = 3
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)
DIM = (154, 156, 166)


def build_panel():
    w, h = 320 * SCALE, 75 * SCALE
    img = Image.new("RGBA", (w, h), (0, 0, 0, 0))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([0, 0, w - 1, h - 1], radius=9 * SCALE,
                           fill=(11, 12, 16, 138), outline=(255, 255, 255, 34))

    if os.path.exists(COVER):
        art = Image.open(COVER).convert("RGB").resize((64 * SCALE, 64 * SCALE), Image.LANCZOS)
        img.paste(art, (5 * SCALE, 5 * SCALE))

    f_title = ImageFont.truetype(os.path.join(FONT, "inter_semibold.ttf"), int(9.4 * SCALE))
    f_body = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(9.0 * SCALE))
    f_time = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(9.5 * SCALE))
    f_btn = ImageFont.truetype(ICONS, 20 * SCALE)

    title = "Стокгольмский синдром"
    artist = "Циркониевый Браслет"
    center = 164 * SCALE
    tw = draw.textlength(title, font=f_title)
    aw = draw.textlength(artist, font=f_body)
    draw.text((center - tw / 2, 5 * SCALE), title, font=f_title, fill=TEXT)
    draw.text((center - aw / 2, 22 * SCALE), artist, font=f_body, fill=DIM)

    draw.rounded_rectangle([74 * SCALE, 41 * SCALE, 248 * SCALE, 49 * SCALE],
                           radius=4 * SCALE, fill=(50, 52, 62))
    draw.rounded_rectangle([74 * SCALE, 41 * SCALE, (74 + 73) * SCALE, 49 * SCALE],
                           radius=4 * SCALE, fill=ACCENT)
    draw.text((252 * SCALE, 39 * SCALE), "1:23 / 3:45", font=f_time, fill=DIM)

    for i, glyph in enumerate(["\ue045", "\ue034", "\ue044"]):
        draw.text(((110 + i * 44) * SCALE, 49 * SCALE), glyph, font=f_btn, fill=ACCENT)
    return img


def main():
    base = Image.open(BASE).convert("RGBA")
    panel = build_panel()
    x = (base.width - panel.width) // 2
    y = 8 * SCALE
    base.alpha_composite(panel, (x, y))
    base.convert("RGB").save(OUT)
    print(OUT, panel.size)


if __name__ == "__main__":
    main()
