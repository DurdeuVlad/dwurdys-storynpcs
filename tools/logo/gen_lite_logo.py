"""Draws docs/promo/lite/logo.png: the StoryNPCs logo with a small LITE plate in the corner."""
from pathlib import Path
from PIL import Image

ROOT = Path(__file__).resolve().parents[2]
SCALE = 8
LETTERS = {
    "L": ("X..", "X..", "X..", "X..", "XXX"),
    "I": ("XXX", ".X.", ".X.", ".X.", "XXX"),
    "T": ("XXX", ".X.", ".X.", ".X.", ".X."),
    "E": ("XXX", "X..", "XX.", "X..", "XXX"),
}
EDGE, FILL, LIGHT, INK = (90, 58, 8), (226, 169, 42), (255, 217, 102), (43, 26, 66)


def cell(img, x, y, color):
    img.paste(color, (x * SCALE, y * SCALE, (x + 1) * SCALE, (y + 1) * SCALE))


logo = Image.open(ROOT / "src/main/resources/storynpcs_logo.png").convert("RGB")
left, top, right, bottom = 41, 50, 61, 60
for y in range(top, bottom + 1):
    for x in range(left, right + 1):
        edge = x in (left, right) or y in (top, bottom)
        cell(logo, x, y, EDGE if edge else LIGHT if y == top + 1 else FILL)
x = left + 3
for letter in "LITE":
    for dy, row in enumerate(LETTERS[letter]):
        for dx, dot in enumerate(row):
            if dot == "X":
                cell(logo, x + dx, top + 3 + dy, INK)
    x += 4
logo.save(ROOT / "docs/promo/lite/logo.png")
