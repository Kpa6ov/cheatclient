"""Renders the user's media player config as it would look in game."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
FONT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")
COVER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\run\config\cheatclient\media-cover.png"

CFG = {
    "panel": {"w": 327, "h": 81, "r": 9},
    "cover": {"x": 5, "y": 5, "w": 69, "h": 69},
    "title": {"x": 101, "y": 5, "size": 10.3},
    "artist": {"x": 131, "y": 22, "size": 9.0},
    "bar": {"x": 76, "y": 44, "w": 174, "h": 8},
    "time": {"x": 255, "y": 42, "size": 9.0},
    "buttons": {"x": 105, "y": 57, "size": 20, "gap": 39},
}

SCALE = 3
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)
DIM = (154, 156, 166)


def main():
    w = CFG["panel"]["w"] * SCALE
    h = CFG["panel"]["h"] * SCALE
    pad = 18
    img = Image.new("RGB", (w + pad * 2, h + pad * 2), (26, 34, 52))
    draw = ImageDraw.Draw(img)

    # panel
    draw.rounded_rectangle([pad, pad, pad + w, pad + h], radius=CFG["panel"]["r"] * SCALE,
                           fill=(11, 12, 16), outline=(70, 72, 84))

    def sx(v):
        return pad + v * SCALE

    # cover
    c = CFG["cover"]
    if os.path.exists(COVER):
        art = Image.open(COVER).convert("RGB").resize((c["w"] * SCALE, c["h"] * SCALE), Image.LANCZOS)
    else:
        art = Image.new("RGB", (c["w"] * SCALE, c["h"] * SCALE), (120, 90, 220))
    img.paste(art, (sx(c["x"]), sx(c["y"])))

    f_title = ImageFont.truetype(os.path.join(FONT, "inter_semibold.ttf"), int(CFG["title"]["size"] * SCALE))
    f_body = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(CFG["artist"]["size"] * SCALE))
    f_time = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(CFG["time"]["size"] * SCALE))
    f_btn = ImageFont.truetype(ICONS, int(CFG["buttons"]["size"] * SCALE))

    t = CFG["title"]
    draw.text((sx(t["x"]), sx(t["y"])), "Стокгольмский синдром", font=f_title, fill=TEXT)
    a = CFG["artist"]
    draw.text((sx(a["x"]), sx(a["y"])), "Циркониевый Браслет", font=f_body, fill=DIM)

    b = CFG["bar"]
    draw.rounded_rectangle([sx(b["x"]), sx(b["y"]), sx(b["x"]) + b["w"] * SCALE, sx(b["y"]) + b["h"] * SCALE],
                           radius=b["h"] * SCALE // 2, fill=(50, 52, 62))
    filled = int(b["w"] * SCALE * 0.42)
    draw.rounded_rectangle([sx(b["x"]), sx(b["y"]), sx(b["x"]) + filled, sx(b["y"]) + b["h"] * SCALE],
                           radius=b["h"] * SCALE // 2, fill=ACCENT)

    ti = CFG["time"]
    draw.text((sx(ti["x"]), sx(ti["y"])), "1:23 / 3:45", font=f_time, fill=DIM)

    bt = CFG["buttons"]
    step = bt["size"] + bt["gap"]
    for i, glyph in enumerate(["\ue045", "\ue034", "\ue044"]):
        x = sx(bt["x"] + i * step)
        y = sx(bt["y"])
        draw.text((x, y), glyph, font=f_btn, fill=ACCENT)

    path = os.path.join(OUT, "player-config-preview.png")
    img.save(path)
    print(path)


if __name__ == "__main__":
    main()
