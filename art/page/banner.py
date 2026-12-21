"""Title banner of the Hands-On Cobblemon page: a workshop shot taken in the game (out of focus and darkened behind the
title, the pot, the Healing Machine and the PC sharp on the right) and the name in Fraunces (OFL, fonts/).

Usage (from art/page): python banner.py <shot.png> <out base> [top 0..1]
Writes <out base>.png (1600x520) and <out base>_834.png (the size CurseForge takes).
"""
import sys

import numpy as np
from PIL import Image, ImageDraw, ImageFilter, ImageFont

W, H = 1600, 520
TITLE = "Hands-On Cobblemon"
TEXT = "An addon for Cobblemon"


def scene(src, top):
    x = np.linspace(0, 1, W)[None, :, None]
    y = np.linspace(0, 1, H)[:, None, None]
    focus = np.clip((x - 0.46) / 0.16, 0, 1)
    shade = np.clip(1.0 - 0.8 * np.clip((0.76 - x) / 0.6, 0, 1) ** 1.1, 0.2, 1.0)
    shade = shade * (1.0 - 0.3 * np.clip((y - 0.75) / 0.25, 0, 1))
    src = src.resize((W, round(src.height * W / src.width)), Image.LANCZOS)
    y0 = max(0, min(src.height - H, int(src.height * top)))
    crop = src.crop((0, y0, W, y0 + H))
    sharp = np.array(crop, np.float32)
    soft = np.array(crop.filter(ImageFilter.GaussianBlur(7)), np.float32)
    tint = np.array([34, 16, 12], np.float32)
    bg = (soft * (1 - focus) + sharp * focus) * shade + tint * (1 - shade)
    return Image.fromarray(np.clip(bg, 0, 255).astype(np.uint8), "RGB").convert("RGBA")


def title_layer():
    layer = Image.new("RGBA", (W, H), (0, 0, 0, 0))
    font = ImageFont.truetype("fonts/Fraunces.ttf", 100)
    font.set_variation_by_axes([144, 700, 100, 1])
    small = ImageFont.truetype("fonts/Fraunces.ttf", 29)
    small.set_variation_by_axes([24, 500, 50, 0])
    tx, ty = 70, 144
    mask = Image.new("L", (W, H), 0)
    ImageDraw.Draw(mask).text((tx, ty), TITLE, font=font, fill=255)
    glow = Image.new("RGBA", (W, H), (255, 110, 80, 0))
    glow.putalpha(mask.filter(ImageFilter.GaussianBlur(22)).point(lambda a: int(a * 0.45)))
    layer.alpha_composite(glow)
    shadow = Image.new("RGBA", (W, H), (20, 6, 4, 0))
    shadow.putalpha(mask.filter(ImageFilter.GaussianBlur(3)).point(lambda a: int(a * 0.85)))
    layer.alpha_composite(shadow, (4, 6))
    grad = np.zeros((H, W, 4), np.uint8)
    gy = np.clip((np.arange(H)[:, None] - ty - 25) / 130.0, 0, 1)
    top_c, bot_c = np.array([255, 240, 214]), np.array([232, 84, 66])
    grad[..., :3] = (top_c * (1 - gy[..., None]) + bot_c * gy[..., None]).astype(np.uint8)
    grad[..., 3] = np.array(mask)
    layer.alpha_composite(Image.fromarray(grad, "RGBA"))
    d = ImageDraw.Draw(layer)
    line_y = ty + 150
    end = tx + font.getbbox(TITLE)[2]
    d.line([(tx + 6, line_y), (end, line_y)], fill=(232, 104, 84, 210), width=2)
    d.text((tx + 6, line_y + 20), TEXT, font=small, fill=(255, 228, 208, 255))
    print("title ends at", end)
    return layer


if __name__ == "__main__":
    top = float(sys.argv[3]) if len(sys.argv) > 3 else 0.2
    img = scene(Image.open(sys.argv[1]).convert("RGB"), top)
    img.alpha_composite(title_layer())
    img = img.convert("RGB")
    img.save(sys.argv[2] + ".png", optimize=True)
    img.resize((834, round(H * 834 / W)), Image.LANCZOS).save(sys.argv[2] + "_834.png", optimize=True)
