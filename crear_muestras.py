"""Genera los diez iconos originales de EmojiCraft. Solo requiere Pillow."""
from pathlib import Path
from PIL import Image, ImageDraw

OUT = Path(__file__).parent / "src/main/resources/emojis"
OUT.mkdir(parents=True, exist_ok=True)
INK = "#412335"
GOLD = "#ffce62"
CREAM = "#fff1be"
RED = "#f05f79"
BLUE = "#55c9ff"

for name in ("risa", "amor", "llorar", "enojo", "calavera", "genial",
             "ojos", "aplauso", "fiesta", "interrogacion"):
    image = Image.new("RGBA", (96, 96))
    pen = ImageDraw.Draw(image)
    if name in {"risa", "amor", "llorar", "enojo", "genial"}:
        pen.ellipse((7, 7, 89, 89), fill=INK)
        pen.ellipse((12, 12, 84, 82), fill=RED if name == "enojo" else GOLD)
        pen.arc((17, 17, 79, 79), 200, 308, fill=CREAM, width=4)
    if name == "risa":
        for x in (24, 56):
            pen.line((x, 41, x+8, 33, x+16, 41), fill=INK, width=5)
        pen.pieslice((25, 37, 71, 73), 0, 180, fill=INK)
        pen.rounded_rectangle((30, 55, 66, 60), radius=2, fill=CREAM)
    elif name == "amor":
        for x in (22, 53):
            pen.ellipse((x, 30, x+13, 43), fill=RED)
            pen.ellipse((x+10, 30, x+23, 43), fill=RED)
            pen.polygon([(x, 37), (x+23, 37), (x+12, 52)], fill=RED)
        pen.arc((34, 42, 62, 68), 18, 162, fill=INK, width=5)
    elif name == "llorar":
        for x in (26, 57):
            pen.ellipse((x, 35, x+12, 48), fill=INK)
            pen.polygon([(x+5, 47), (x-3, 67), (x+14, 67)], fill=BLUE)
            pen.ellipse((x-3, 59, x+14, 75), fill=BLUE)
        pen.ellipse((41, 59, 54, 75), fill=INK)
    elif name == "enojo":
        for x in (29, 60):
            pen.ellipse((x, 42, x+8, 51), fill=INK)
        pen.line((20, 31, 43, 43), fill=INK, width=6)
        pen.line((53, 43, 76, 31), fill=INK, width=6)
        pen.arc((35, 58, 61, 78), 190, 350, fill=INK, width=5)
    elif name == "calavera":
        pen.rounded_rectangle((20, 12, 76, 68), 20, fill=INK)
        pen.rounded_rectangle((30, 57, 66, 82), 9, fill=INK)
        pen.rounded_rectangle((24, 16, 72, 63), 16, fill="#f6e5cb")
        pen.rounded_rectangle((35, 55, 61, 77), 5, fill="#f6e5cb")
        for x in (31, 52):
            pen.ellipse((x, 36, x+13, 50), fill=INK)
        pen.polygon([(48, 48), (44, 56), (52, 56)], fill=INK)
        pen.line((40, 68, 56, 68), fill=INK, width=3)
    elif name == "genial":
        pen.rounded_rectangle((20, 32, 76, 52), 5, fill=INK)
        pen.line((27, 45, 38, 35), fill=BLUE, width=3)
        pen.line((55, 45, 66, 35), fill=BLUE, width=3)
        pen.arc((35, 50, 63, 70), 18, 162, fill=INK, width=5)
    elif name == "ojos":
        for x in (8, 49):
            pen.ellipse((x, 24, x+39, 72), fill=INK)
            pen.ellipse((x+4, 28, x+35, 68), fill="#fff7e9")
            pen.ellipse((x+13, 37, x+31, 60), fill="#4684ae")
            pen.ellipse((x+18, 39, x+31, 57), fill=INK)
            pen.ellipse((x+20, 39, x+25, 45), fill="white")
    elif name == "aplauso":
        for points in ([(22,75),(14,60),(22,48),(26,29),(35,27),(43,47),(51,48),(56,58),(45,77)],
                       [(47,78),(50,62),(60,47),(67,28),(77,29),(79,53),(85,62),(77,78)]):
            pen.polygon(points, fill=GOLD, outline=INK, width=4)
        pen.line((48, 14, 52, 30), fill=RED, width=5)
        pen.line((64, 12, 60, 24), fill=BLUE, width=4)
    elif name == "fiesta":
        pen.polygon([(12,83),(28,39),(65,66)], fill=GOLD, outline=INK, width=4)
        pen.polygon([(17,69),(50,71),(34,60)], fill=RED)
        pen.line((40, 43, 46, 24, 62, 19), fill=BLUE, width=6)
        pen.line((57, 53, 67, 42, 81, 43), fill=RED, width=6)
        for x, y, color in ((33, 20, RED), (74, 22, GOLD), (78, 60, BLUE)):
            pen.polygon([(x,y-6),(x+6,y),(x,y+6),(x-6,y)], fill=color)
    else:
        pen.ellipse((8, 8, 88, 88), fill=INK)
        pen.ellipse((13, 13, 83, 83), fill="#9a79dd")
        pen.arc((34, 27, 64, 53), 174, 420, fill=CREAM, width=7)
        pen.line((60,45,48,54,48,60), fill=CREAM, width=7)
        pen.ellipse((44, 65, 52, 73), fill=CREAM)
    image.save(OUT / f"{name}.png", optimize=True)
