from pathlib import Path

from PIL import Image, ImageDraw

ROOT = Path(__file__).resolve().parent.parent


def make_icon(size: int) -> Image.Image:
    img = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    mask = Image.new("L", (size, size), 0)
    ImageDraw.Draw(mask).rounded_rectangle(
        [0, 0, size - 1, size - 1], radius=int(size * 0.22), fill=255
    )
    gradient = Image.new("RGBA", (size, size))
    gd = ImageDraw.Draw(gradient)
    top = (47, 111, 237)
    bottom = (86, 162, 255)
    for y in range(size):
        t = y / max(1, size - 1)
        color = tuple(int(top[i] + (bottom[i] - top[i]) * t) for i in range(3)) + (255,)
        gd.line([(0, y), (size, y)], fill=color)
    base = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    base.paste(gradient, (0, 0), mask)

    layer = Image.new("RGBA", (size, size), (0, 0, 0, 0))
    d = ImageDraw.Draw(layer)
    s = size / 512.0
    white = (255, 255, 255, 255)
    w = max(2, int(38 * s))
    # 上方箭头：向右
    d.line([(142 * s, 188 * s), (370 * s, 188 * s)], fill=white, width=w)
    d.polygon(
        [(370 * s, 136 * s), (370 * s, 240 * s), (432 * s, 188 * s)],
        fill=white,
    )
    # 下方箭头：向左
    d.line([(142 * s, 324 * s), (370 * s, 324 * s)], fill=white, width=w)
    d.polygon(
        [(142 * s, 272 * s), (142 * s, 376 * s), (80 * s, 324 * s)],
        fill=white,
    )
    base = Image.alpha_composite(base, layer)
    return base


def main():
    desktop = ROOT / "desktop" / "src" / "main" / "resources"
    desktop.mkdir(parents=True, exist_ok=True)
    icon_512 = make_icon(512)
    icon_512.save(desktop / "icon.png")
    make_icon(256).save(ROOT / "tools" / "icon.ico",
                        sizes=[(256, 256), (128, 128), (64, 64), (48, 48), (32, 32), (16, 16)])
    sizes = {
        "mdpi": 48,
        "hdpi": 72,
        "xhdpi": 96,
        "xxhdpi": 144,
        "xxxhdpi": 192,
    }
    for density, size in sizes.items():
        target = ROOT / "androidApp" / "src" / "main" / "res" / f"mipmap-{density}" / "ic_launcher.png"
        target.parent.mkdir(parents=True, exist_ok=True)
        make_icon(size).save(target)
    print("icons generated")


if __name__ == "__main__":
    main()
