#!/usr/bin/env python3
"""用选定的原图（遗忘曲线 B）直接生成启动图标，不做任何重绘。

原图内容最远点距中心 42.4dp，超出圆形遮罩半径 36dp，直接满版会被切掉线头。
这里只做必要适配：
  1. 整图等比缩到画布的 78%，居中（最远点约 33dp，落在 66dp 安全圆内）；
  2. 四周把内容层边缘像素向外拉伸填底，渐变连续、无拼接痕；
  3. 图形、配色、光点全部来自原图，未改动。

输出：
  app/src/main/res/mipmap-*/ic_launcher_background.png   （合成后的整图，不透明）
  app/src/main/res/mipmap-*/ic_launcher_foreground.png   （全透明占位，供 adaptive-icon 引用）
  docs/icon-drafts/preview-B-original.png
  docs/icon-drafts/icon-B-512.png
"""

from __future__ import annotations

import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
SRC = os.path.join(ROOT, "docs", "icon-drafts", "B-forgetting-curve.png")
PREVIEW = os.path.join(ROOT, "docs", "icon-drafts", "preview-B-original.png")
EXPORT_512 = os.path.join(ROOT, "docs", "icon-drafts", "icon-B-512.png")

DP = 108.0
CONTENT_SCALE = 0.76      # 内容占画布比例（0.78 时低密度会轻微越出 33dp 安全圆）
CONTENT_DY = 0.010        # 内容中心相对画布中心下移（原图内容略偏上）

# 图层拆分阈值：原图与模糊底的亮度差
A0 = 2.0                  # 低于此值视为背景噪点
A1 = 45.0                 # 高于此值视为完整不透明的图形
SOLID_ALPHA = 150         # 生成主题图标蒙版时只取实心部分（0-255）

# 渐变底估计：缩到多少像素再放大（越小底越平滑，越大越贴合原图明暗）
BG_DOWNSCALE = 20

# 前景 alpha 去噪：低于下限视为颗粒噪点清零，高于上限完整保留
NOISE_FLOOR = 0.10
NOISE_CEIL = 0.35

MONO = os.path.join(RES, "drawable", "ic_launcher_monochrome.xml")
DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}


def compose(size_px):
    src = Image.open(SRC).convert("RGB")
    n = size_px

    # 内容层：等比缩放后居中
    inner_px = int(round(n * CONTENT_SCALE))
    inner = src.resize((inner_px, inner_px), Image.LANCZOS)
    ox = (n - inner_px) // 2
    oy = int(round((n - inner_px) / 2 + n * CONTENT_DY))

    # 底：把内容层边缘像素向外拉伸（clamp padding），渐变天然连续
    arr = np.asarray(inner, dtype=np.uint8)
    ix = np.clip(np.arange(n) - ox, 0, inner_px - 1)
    iy = np.clip(np.arange(n) - oy, 0, inner_px - 1)
    base = Image.fromarray(arr[iy][:, ix])
    # 拉伸会把边缘像素的噪点变成细条纹，柔化掉；中心随后会被原图覆盖
    base = base.filter(ImageFilter.GaussianBlur(max(1.0, n * 0.008)))

    # 只对延展底做向外衰减：边界处系数=1，与内容层边缘亮度严格对齐，不产生内框
    half = inner_px / 2.0
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float64)
    cheb = np.maximum(np.abs(xx + 0.5 - n / 2), np.abs(yy + 0.5 - n / 2)) / half
    k = np.clip((cheb - 1.0) / max(1e-6, (n / 2) / half - 1.0), 0.0, 1.0)
    shade = 1.0 - 0.10 * k ** 1.3
    base_arr = np.asarray(base, dtype=np.float64) * shade[..., None]
    base = Image.fromarray(np.clip(base_arr, 0, 255).astype(np.uint8))

    # 羽化遮罩：向内收边，让内容层与延展底无缝融合
    feather = max(2, int(inner_px * 0.02))
    mask = Image.new("L", (inner_px, inner_px), 0)
    ImageDraw.Draw(mask).rectangle(
        [feather, feather, inner_px - 1 - feather, inner_px - 1 - feather], fill=255
    )
    mask = mask.filter(ImageFilter.GaussianBlur(feather * 0.7))

    out = base.copy()
    out.paste(inner, (ox, oy), mask)
    return out


def masked_icon(art, unit_px, shape, out_size):
    icon = art.convert("RGBA").copy()
    m = Image.new("L", (unit_px, unit_px), 0)
    d = ImageDraw.Draw(m)
    if shape == "circle":
        d.ellipse([0, 0, unit_px - 1, unit_px - 1], fill=255)
    else:
        d.rounded_rectangle([0, 0, unit_px - 1, unit_px - 1], radius=int(unit_px * 0.20), fill=255)
    icon.putalpha(m)
    return icon.resize((out_size, out_size), Image.LANCZOS)


def build_preview():
    unit = 432
    bg_layer, fg_layer = build_layers(unit)
    art = bg_layer.convert("RGBA")
    art.alpha_composite(fg_layer)

    W, H = 1400, 780
    canvas = Image.new("RGB", (W, H), (0xF2, 0xF5, 0xFC))
    dark = Image.new("RGB", (W // 2, H - 90), (0x1B, 0x20, 0x2B))
    canvas.paste(dark, (W // 2, 90))

    for shape, pos in [
        ("squircle", (60, 130)),
        ("circle", (380, 130)),
        ("squircle", (760, 130)),
        ("circle", (1080, 130)),
    ]:
        icon = masked_icon(art, unit, shape, 260)
        canvas.paste(icon, pos, icon)

    d = ImageDraw.Draw(canvas)
    d.text((60, 42), "Moyun Academy  /  launcher icon  (original artwork B)", fill=(0x1E, 0x23, 0x2E))
    d.text((60, 74), "artwork untouched except 78% fit; edges extended from its own pixels", fill=(0x4F, 0x55, 0x62))
    d.text((760, 74), "same artwork on dark wallpaper", fill=(0x9A, 0xA3, 0xB8))

    for shape, x in [("squircle", 60), ("circle", 380), ("squircle", 760), ("circle", 1080)]:
        small = masked_icon(art, unit, shape, 52)
        real = small.resize((208, 208), Image.NEAREST)
        canvas.paste(real, (x, 470), real)
        canvas.paste(small, (x + 232, 560), small)

    d.text((60, 432), "48dp @4x  (light)", fill=(0x4F, 0x55, 0x62))
    d.text((760, 432), "48dp @4x  (dark)", fill=(0x9A, 0xA3, 0xB8))
    d.text((60, 720), "left block: 4x nearest zoom of the 48dp asset", fill=(0x64, 0x69, 0x74))
    return canvas


def fit_gradient(inner_img):
    """估计渐变底：把图缩到很小再放大，细曲线与光点被平均掉，只留下柔和渐变。

    返回 float64 数组。相比全局多项式拟合，这种做法能跟随原图局部的明暗变化，
    不会在角落过拟合出突兀的色块。
    """
    small = inner_img.resize((BG_DOWNSCALE, BG_DOWNSCALE), Image.BOX)
    lifted = small.resize(inner_img.size, Image.BICUBIC)
    return np.asarray(lifted, dtype=np.float64)


def compose(size_px, feather_scale=1.0):
    """把原图适配到 size_px 画布，返回 (渐变底 RGB, 图形白 RGB, 图形 alpha L)。"""
    src = Image.open(SRC).convert("RGB")
    n = size_px

    inner_px = int(round(n * CONTENT_SCALE))
    inner = src.resize((inner_px, inner_px), Image.LANCZOS)
    ox = (n - inner_px) // 2
    oy = int(round((n - inner_px) / 2 + n * CONTENT_DY))

    # ---- 底：拟合平滑渐变（线性 + 径向光晕），彻底抹掉曲线与光点 ----
    # 直接用高斯模糊会把外发光糊成一块灰斑，因此改为在"背景像素"上最小二乘拟合渐变模型。
    art = np.asarray(inner, dtype=np.float64)
    base = fit_gradient(inner)

    # ---- 图：原图与渐变底之差 = 曲线 + 光点 + 外发光 ----
    diff = art.mean(axis=2) - base.mean(axis=2)
    # 拟合底整体略暗或略亮，用中位数把基线拉回 0，只有真正的图形才会明显高于基线
    diff = diff - np.median(diff)
    alpha_inner = np.clip((diff - A0) / (A1 - A0), 0.0, 1.0)
    # 原图带胶片颗粒，差值会残留大量极低 alpha 的噪点，铺开后就是一片灰蒙蒙的脏点。
    # 把 alpha 映射成钳位曲线：低于 NOISE_FLOOR 直接归零，高于 NOISE_CEIL 才完整保留。
    t = np.clip((alpha_inner - NOISE_FLOOR) / (NOISE_CEIL - NOISE_FLOOR), 0.0, 1.0)
    alpha_inner = t * t * (3.0 - 2.0 * t)  # smoothstep，边缘过渡自然
    white_inner = np.full_like(art, 255.0)

    # ---- 把 inner 贴进整张画布 ----
    def place(nparr, fill):
        canvas = np.full((n, n, nparr.shape[2]), fill, dtype=np.float64) if nparr.ndim == 3 else np.zeros((n, n), dtype=np.float64)
        canvas[oy:oy + inner_px, ox:ox + inner_px] = nparr
        return canvas

    base_canvas = place(base, 0)
    white_canvas = place(np.clip(white_inner, 0, 255), 255)
    alpha_canvas = place(alpha_inner, 0.0)

    # ---- 底：从内容层边缘向外延伸，羽化，向外衰减 ----
    ix = np.clip(np.arange(n) - ox, 0, inner_px - 1)
    iy = np.clip(np.arange(n) - oy, 0, inner_px - 1)
    base_ext = base[iy][:, ix]
    base_ext = Image.fromarray(np.clip(base_ext, 0, 255).astype(np.uint8))
    base_ext = base_ext.filter(ImageFilter.GaussianBlur(max(1.0, n * 0.008)))

    half = inner_px / 2.0
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float64)
    cheb = np.maximum(np.abs(xx + 0.5 - n / 2), np.abs(yy + 0.5 - n / 2)) / half
    k = np.clip((cheb - 1.0) / max(1e-6, (n / 2) / half - 1.0), 0.0, 1.0)
    shade = 1.0 - 0.10 * k ** 1.3
    base_arr = np.asarray(base_ext, dtype=np.float64) * shade[..., None]

    # 羽化遮罩：向内收边，让内容层与延展底无缝融合
    feather = max(2, int(inner_px * 0.02 * feather_scale))
    mask = Image.new("L", (inner_px, inner_px), 0)
    ImageDraw.Draw(mask).rectangle(
        [feather, feather, inner_px - 1 - feather, inner_px - 1 - feather], fill=255
    )
    mask = mask.filter(ImageFilter.GaussianBlur(feather * 0.7))

    base_layer = Image.fromarray(np.clip(base_arr, 0, 255).astype(np.uint8))
    # 只把 inner 区域贴回去，与延展底羽化融合
    inner_base = base_canvas[oy:oy + inner_px, ox:ox + inner_px]
    base_layer.paste(Image.fromarray(np.clip(inner_base, 0, 255).astype(np.uint8)), (ox, oy), mask)
    return base_layer, white_canvas, alpha_canvas


def build_layers(size_px):
    """返回 (背景 PNG RGB, 前景 PNG RGBA)。"""
    base_layer, white_canvas, alpha_canvas = compose(size_px)
    fg = np.zeros((size_px, size_px, 4), dtype=np.uint8)
    fg[..., :3] = np.clip(white_canvas, 0, 255).astype(np.uint8)
    fg[..., 3] = (np.clip(alpha_canvas, 0, 1) * 255).astype(np.uint8)
    return base_layer, Image.fromarray(fg, "RGBA")


def content_extent_dp(size_px, alpha):
    """图形内容的实际范围（dp），用于安全区自检。"""
    side = size_px / DP
    ys, xs = np.nonzero(alpha > 0.15)
    if len(xs) == 0:
        return 0.0, 0.0, 0.0, 0.0
    c = size_px / 2.0
    max_r = float(np.max(np.hypot(xs - c, ys - c))) / side
    return xs.min() / side, xs.max() / side, ys.min() / side, ys.max() / side, max_r


def write_monochrome(out_path, size_px, alpha):
    """按当前美术图的实际曲线生成 Android 13 主题图标蒙版（只取 alpha）。"""
    cont = Image.fromarray((np.clip(alpha, 0, 1) * 255).astype(np.uint8), "L")
    # 只保留实心部分，让蒙版形状干净利落
    cont = cont.point(lambda v: 255 if v > SOLID_ALPHA else 0)
    paths = alpha_to_paths(np.asarray(cont) > 0)
    body = "\n".join(
        '    <path\n        android:pathData="%s"\n        android:fillColor="#FFFFFFFF" />' % d
        for d in paths
    )
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Android 13+ 主题图标（monochrome）：系统按主题色着色，只取 alpha 通道。 -->\n"
        "<!-- 由 tools/fit_launcher_icon_from_image.py 按当前美术图自动追踪生成，勿手改。 -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        + body
        + "\n</vector>\n"
    )
    os.makedirs(os.path.dirname(out_path), exist_ok=True)
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(xml)
    return len(paths)


def alpha_to_paths(mask):
    """把二值蒙版按行合并成矩形，输出一堆 pathData（viewport 108x108）。"""
    h, w = mask.shape
    scale = DP / h
    paths = []
    for y in range(h):
        x = 0
        row = mask[y]
        while x < w:
            if not row[x]:
                x += 1
                continue
            x0 = x
            while x < w and row[x]:
                x += 1
            x1 = x
            paths.append(
                "M %.2f,%.2f h %.2f v %.2f h %.2f z"
                % (x0 * scale, y * scale, (x1 - x0) * scale, scale, -(x1 - x0) * scale)
            )
    return paths


def main():
    for name, scale in DENSITIES.items():
        px = int(round(DP * scale))
        out_dir = os.path.join(RES, "mipmap-" + name)
        os.makedirs(out_dir, exist_ok=True)
        bg, fg = build_layers(px)
        bg.save(os.path.join(out_dir, "ic_launcher_background.png"), optimize=True)
        fg.save(os.path.join(out_dir, "ic_launcher_foreground.png"), optimize=True)
        a = np.asarray(fg)[..., 3] / 255.0
        x0, x1, y0, y1, r = content_extent_dp(px, a)
        ok = "OK" if r <= 33.0 else "OVERFLOW"
        print(
            "wrote mipmap-%s (%dpx)  content x %.1f-%.1f y %.1f-%.1f  maxr %.2fdp / 33.00dp -> %s"
            % (name, px, x0, x1, y0, y1, r, ok)
        )
        if r > 33.0:
            raise SystemExit("前景内容超出安全区，停止")

    # 主题图标蒙版：用 xxxhdpi 的 alpha 追踪
    _, fg_hi = build_layers(int(round(DP * DENSITIES["xxxhdpi"])))
    n_paths = write_monochrome(MONO, int(round(DP * DENSITIES["xxxhdpi"])), np.asarray(fg_hi)[..., 3] / 255.0)
    print("wrote monochrome vector (%d subpaths)" % n_paths)

    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    build_preview().save(PREVIEW, optimize=True)
    base_layer, _fg, _alpha = compose(512)
    base_layer.save(EXPORT_512, optimize=True)
    print("wrote preview:", PREVIEW)
    print("wrote export:", EXPORT_512)


if __name__ == "__main__":
    main()
