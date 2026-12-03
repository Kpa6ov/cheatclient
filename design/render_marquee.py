"""Renders a marquee (running text) example for the media player title."""

from PIL import Image, ImageDraw, ImageFont
import os

OUT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\design"
FONT = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\src\main\resources\assets\cheatclient\font"
ICONS = os.path.join(os.environ["TEMP"], "fonts", "material_icons_outlined.otf")
COVER = r"C:\Users\wwwKp\Documents\Проект по умолчанию\cheatclient\run\config\cheatclient\media-cover.png"

SCALE = 2
PANEL_W, PANEL_H, RADIUS = 320, 75, 9
COVER_POS, COVER_SIZE = (5, 5), 64
TEXT_LEFT, TEXT_RIGHT = 74, 315
CENTER = 164
ACCENT = (107, 217, 138)
TEXT = (232, 232, 236)
DIM = (154, 156, 166)
TITLE = "Стокгольмский синдром (очень длинное название трека)"
ARTIST = "Циркониевый Браслет feat. Someone Else"

FRAMES = 8
GAP_TEXT = "   •   "


def draw_frame(phase):
    w, h = PANEL_W * SCALE, PANEL_H * SCALE
    pad = 16
    img = Image.new("RGB", (w + pad * 2, h + pad * 2), (26, 34, 52))
    draw = ImageDraw.Draw(img)
    draw.rounded_rectangle([pad, pad, pad + w, pad + h], radius=RADIUS * SCALE,
                           fill=(11, 12, 16), outline=(70, 72, 84))

    def sx(v):
        return pad + v * SCALE

    if os.path.exists(COVER):
        art = Image.open(COVER).convert("RGB").resize((COVER_SIZE * SCALE, COVER_SIZE * SCALE), Image.LANCZOS)
        img.paste(art, (sx(COVER_POS[0]), sx(COVER_POS[1])))

    f_title = ImageFont.truetype(os.path.join(FONT, "inter_semibold.ttf"), int(9.4 * SCALE))
    f_body = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(9.0 * SCALE))
    f_time = ImageFont.truetype(os.path.join(FONT, "inter_medium.ttf"), int(9.5 * SCALE))
    f_btn = ImageFont.truetype(ICONS, 20 * SCALE)

    # scrolling title
    full = TITLE + GAP_TEXT + TITLE
    tw = draw.textlength(full, font=f_title) / SCALE
    limit = TEXT_RIGHT - TEXT_LEFT
    shift = phase * (tw / 2 + 20)
    layer = Image.new("RGBA", (int((tw + limit) * SCALE), 20 * SCALE), (0, 0, 0, 0))
    ld = ImageDraw.Draw(layer)
    ld.text((0, 0), full, font=f_title, fill=TEXT)
    crop_x = int((shift % (tw + 20)) * SCALE)
    visible = layer.crop((crop_x, 0, crop_x + limit * SCALE, 20 * SCALE))
    img.paste(visible, (sx(TEXT_LEFT), sx(4)), visible)

    # artist centered, truncated
    aw = draw.textlength(ARTIST, font=f_body) / SCALE
    ax = CENTER - min(aw, limit) / 2
    draw.text((sx(ax), sx(22)), ARTIST, font=f_body, fill=DIM)

    # bar + time
    draw.rounded_rectangle([sx(74), sx(41), sx(248), sx(49)], radius=4, fill=(50, 52, 62))
    draw.rounded_rectangle([sx(74), sx(41), sx(74 + 73), sx(49)], radius=4, fill=ACCENT)
    draw.text((sx(252), sx(39)), "1:23 / 3:45", font=f_time, fill=DIM)

    # buttons
    for i, glyph in enumerate(["\ue045", "\ue034", "\ue044"]):
        draw.text((sx(110 + i * 44), sx(49)), glyph, font=f_btn, fill=ACCENT)

    return img


def main():
    frames = [draw_frame(i / FRAMES) for i in range(FRAMES)]
    gif = os.path.join(OUT, "title-marquee.gif")
    frames[0].save(gif, save_all=True, append_images=frames[1:], duration=380, loop=0)

    strip = Image.new("RGB", (frames[0].width, frames[0].height * 3 + 16), (18, 20, 26))
    for i, idx in enumerate([0, 3, 6]):
        strip.paste(frames[idx], (0, i * (frames[0].height + 8)))
    png = os.path.join(OUT, "title-marquee-strip.png")
    strip.save(png)
    print(gif)
    print(png)


if __name__ == "__main__":
    main()
