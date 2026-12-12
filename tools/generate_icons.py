#!/usr/bin/env python3
"""Genera los iconos PNG de la app (desde la raíz del proyecto).

Uso:  pip install pillow && python3 tools/generate_icons.py
Los PNG resultantes quedan versionados en res/mipmap-*; la compilación
(GitHub Actions) no necesita Pillow.
"""
import os

from PIL import Image, ImageDraw

TEAL = (14, 124, 112, 255)      # #0E7C70
WHITE = (255, 255, 255, 255)
SS = 4  # supersampling

RES = os.path.join(os.path.dirname(__file__), "..", "app", "src", "main", "res")

LEGACY = {"mdpi": 48, "hdpi": 72, "xhdpi": 96, "xxhdpi": 144, "xxxhdpi": 192}
FOREGROUND = 108  # dp; el símbolo va dentro de la zona segura central (~66 dp)


def draw_symbol(draw, cx, cy, span, color):
    """Dos flechas ⇄: una a la derecha arriba y otra a la izquierda abajo."""
    t = span * 0.16            # grosor del trazo
    head = span * 0.30         # tamaño de la punta
    gap = span * 0.38          # separación vertical entre ejes
    for y, to_right in ((cy - gap / 2, True), (cy + gap / 2, False)):
        if to_right:
            x0, x1 = cx - span / 2, cx + span / 2
        else:
            x0, x1 = cx + span / 2, cx - span / 2
        draw.line([(x0, y), (x1, y)], fill=color, width=int(t))
        tip_x = x1
        base_x = x1 - head if to_right else x1 + head
        draw.polygon(
            [(tip_x, y), (base_x, y - head * 0.62), (base_x, y + head * 0.62)],
            fill=color,
        )


def make(size, shape, safe_ratio):
    s = size * SS
    img = Image.new("RGBA", (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    if shape == "round":
        d.ellipse([0, 0, s - 1, s - 1], fill=TEAL)
    elif shape == "rounded":
        r = int(s * 0.22)
        d.rounded_rectangle([0, 0, s - 1, s - 1], radius=r, fill=TEAL)
    # shape == "foreground": fondo transparente, solo el símbolo
    span = s * safe_ratio
    draw_symbol(d, s / 2, s / 2, span, WHITE)
    return img.resize((size, size), Image.LANCZOS)


def main():
    for density, size in LEGACY.items():
        out_dir = os.path.join(RES, f"mipmap-{density}")
        os.makedirs(out_dir, exist_ok=True)
        make(size, "rounded", 0.66).save(os.path.join(out_dir, "ic_launcher.png"))
        make(size, "round", 0.66).save(os.path.join(out_dir, "ic_launcher_round.png"))
        fg = FOREGROUND * {"mdpi": 1, "hdpi": 1.5, "xhdpi": 2, "xxhdpi": 3, "xxxhdpi": 4}[density]
        # Zona segura adaptativa: 66 de 108 dp ≈ 0.61
        make(int(fg), "foreground", 0.58).save(os.path.join(out_dir, "ic_launcher_foreground.png"))
        print(f"{density}: {size}px")


if __name__ == "__main__":
    main()
