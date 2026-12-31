from PIL import Image, ImageDraw, ImageFont
from pathlib import Path

SIZE = 512
image = Image.new("RGB", (SIZE, SIZE), "#10131A")
pixels = image.load()
top = (30, 37, 54)
bottom = (16, 19, 26)
for y in range(SIZE):
    t = y / (SIZE - 1)
    color = tuple(round(top[i] * (1 - t) + bottom[i] * t) for i in range(3))
    for x in range(SIZE):
        pixels[x, y] = color

draw = ImageDraw.Draw(image)
draw.rounded_rectangle((34, 34, 478, 478), radius=112, fill="#252D3B", outline="#9385FF", width=9)
draw.rounded_rectangle((104, 86, 408, 426), radius=48, fill="#191F2B", outline="#46516A", width=5)

try:
    font_big = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 104)
    font_small = ImageFont.truetype("/usr/share/fonts/truetype/dejavu/DejaVuSans-Bold.ttf", 76)
except OSError:
    font_big = ImageFont.load_default()
    font_small = ImageFont.load_default()

def centered(text, y, font, fill):
    box = draw.textbbox((0, 0), text, font=font)
    x = (SIZE - (box[2] - box[0])) / 2
    draw.text((x, y), text, font=font, fill=fill)

centered("1", 112, font_big, "#F4F5FA")
draw.rounded_rectangle((156, 247, 356, 263), radius=8, fill="#9385FF")
centered("2", 274, font_big, "#F4F5FA")
draw.ellipse((352, 90, 424, 162), fill="#53CFA0")
draw.text((365, 99), "+", font=font_small, fill="#10131A")
image.save(Path(__file__).with_name("icon.png"), format="PNG", optimize=True)
