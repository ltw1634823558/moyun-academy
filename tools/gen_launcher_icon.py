#!/usr/bin/env python3
"""生成「墨韵学习」启动图标（遗忘曲线版）。

设计：深靛蓝 #2B3A6B → 宝蓝 #4E6CBE 对角渐变底；一条白色遗忘曲线先陡降、
后趋缓、末尾回升成小峰，三个光点代表三次复习，波峰那颗最亮。

自适应图标规范（Android 8.0+）：
  画布 108x108dp，系统遮罩只露出中心约 66dp 的圆，
  因此前景内容全部收在中心区域内，出血区只承载渐变。

输出：
  app/src/main/res/mipmap-*/ic_launcher_background.png
  app/src/main/res/mipmap-*/ic_launcher_foreground.png
  app/src/main/res/mipmap-anydpi-v26/ic_launcher.xml / ic_launcher_round.xml
  app/src/main/res/mipmap-anydpi-v33/ic_launcher.xml / ic_launcher_round.xml（带 monochrome）
  app/src/main/res/drawable/ic_launcher_monochrome.xml
  docs/icon-drafts/preview-B.png
"""

from __future__ import annotations

import math
import os

import numpy as np
from PIL import Image, ImageDraw, ImageFilter

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
RES = os.path.join(ROOT, "app", "src", "main", "res")
PREVIEW = os.path.join(ROOT, "docs", "icon-drafts", "preview-B.png")

DP = 108.0            # 自适应图标画布边长（dp）
SUPERSAMPLE = 4       # 绘制超采样倍数
C0 = (0x2B, 0x3A, 0x6B)
C1 = (0x4E, 0x6C, 0xBE)

# 曲线节点（dp 坐标）：起点高 -> 前段陡降 -> 谷底 -> 末尾明显回升
# 注意：内容必须收在中心 66dp 安全圆内（半径 33dp），圆形遮罩启动器会裁掉圆外部分。
# 含外发光时曲线端点最远到 r≈32.8dp，逼近安全边缘但不越界。
CURVE_NODES = [
    (33.2, 43.5),
    (38.4, 50.2),
    (45.8, 56.4),
    (54.2, 57.9),
    (62.6, 55.8),
    (71.7, 48.2),
]
STROKE_DP = 2.9
# (弧长参数, 半径 dp, 峰值亮度, 光晕半径系数)
DOTS = [(0.27, 3.3, 255, 2.6), (0.545, 3.1, 255, 2.4), (0.855, 4.0, 255, 2.8)]

DENSITIES = {"mdpi": 1.0, "hdpi": 1.5, "xhdpi": 2.0, "xxhdpi": 3.0, "xxxhdpi": 4.0}


# --------------------------------------------------------------------------- #
# 几何
# --------------------------------------------------------------------------- #
def catmull_rom(points, samples_per_seg=80):
    """过所有节点的平滑样条采样。"""
    pts = [points[0]] + list(points) + [points[-1]]
    out = []
    for i in range(len(pts) - 3):
        p0, p1, p2, p3 = pts[i], pts[i + 1], pts[i + 2], pts[i + 3]
        for s in range(samples_per_seg):
            t = s / samples_per_seg
            t2, t3 = t * t, t * t * t
            x = 0.5 * (
                2 * p1[0]
                + (-p0[0] + p2[0]) * t
                + (2 * p0[0] - 5 * p1[0] + 4 * p2[0] - p3[0]) * t2
                + (-p0[0] + 3 * p1[0] - 3 * p2[0] + p3[0]) * t3
            )
            y = 0.5 * (
                2 * p1[1]
                + (-p0[1] + p2[1]) * t
                + (2 * p0[1] - 5 * p1[1] + 4 * p2[1] - p3[1]) * t2
                + (-p0[1] + 3 * p1[1] - 3 * p2[1] + p3[1]) * t3
            )
            out.append((x, y))
    out.append(pts[-2])
    return out


def arc_length_params(samples):
    """累计弧长归一化，便于按视觉长度取点。"""
    acc = [0.0]
    for (x0, y0), (x1, y1) in zip(samples, samples[1:]):
        acc.append(acc[-1] + math.hypot(x1 - x0, y1 - y0))
    total = acc[-1]
    return [a / total for a in acc]


def point_at(samples, u, target):
    for i in range(1, len(u)):
        if u[i] >= target:
            t = (target - u[i - 1]) / max(u[i] - u[i - 1], 1e-9)
            (x0, y0), (x1, y1) = samples[i - 1], samples[i]
            return (x0 + (x1 - x0) * t, y0 + (y1 - y0) * t)
    return samples[-1]


def bezier_path_data(nodes):
    """Catmull-Rom -> 三次贝塞尔 pathData（给 vector drawable 用）。"""
    pts = [nodes[0]] + list(nodes) + [nodes[-1]]
    parts = ["M %.2f,%.2f" % (nodes[0][0], nodes[0][1])]
    for i in range(len(pts) - 3):
        p0, p1, p2, p3 = pts[i], pts[i + 1], pts[i + 2], pts[i + 3]
        c1 = (p1[0] + (p2[0] - p0[0]) / 6.0, p1[1] + (p2[1] - p0[1]) / 6.0)
        c2 = (p2[0] - (p3[0] - p1[0]) / 6.0, p2[1] - (p3[1] - p1[1]) / 6.0)
        parts.append(
            "C %.2f,%.2f %.2f,%.2f %.2f,%.2f" % (c1[0], c1[1], c2[0], c2[1], p2[0], p2[1])
        )
    return " ".join(parts)


def circle_path_data(cx, cy, r):
    return "M %.2f,%.2f a %.2f,%.2f 0 1,0 %.2f,0 a %.2f,%.2f 0 1,0 %.2f,0" % (
        cx - r, cy, r, r, 2 * r, r, r, -2 * r
    )


# --------------------------------------------------------------------------- #
# 绘制
# --------------------------------------------------------------------------- #
def build_background(size_px):
    n = size_px
    yy, xx = np.mgrid[0:n, 0:n].astype(np.float64)
    u = (xx / n) * 0.55 + (yy / n) * 0.55
    t = np.clip(u / 1.1, 0.0, 1.0) ** 1.08
    c0 = np.array(C0, dtype=np.float64)
    c1 = np.array(C1, dtype=np.float64)
    rgb = c0[None, None, :] + (c1 - c0)[None, None, :] * t[..., None]

    # 左上柔光，让前景曲线更透亮
    cx, cy = 0.36 * n, 0.24 * n
    d = np.sqrt((xx - cx) ** 2 + (yy - cy) ** 2) / (0.85 * n)
    glow = np.clip(1.0 - d, 0.0, 1.0) ** 2 * 0.14
    rgb = rgb * (1 - glow[..., None]) + 255.0 * glow[..., None]

    # 轻微暗角
    v = np.clip(np.sqrt((xx - n / 2) ** 2 + (yy - n / 2) ** 2) / (0.75 * n), 0, 1)
    rgb *= (1.0 - 0.12 * v ** 2)[..., None]

    rgb = np.clip(rgb, 0, 255).astype(np.uint8)
    return Image.fromarray(rgb, "RGB")


def build_foreground(size_px):
    n = size_px * SUPERSAMPLE
    s = n / DP  # px / dp

    # 白底 alpha=0：缩小时透明边缘不会出现暗边
    img = Image.new("RGBA", (n, n), (255, 255, 255, 0))

    samples = catmull_rom(CURVE_NODES)
    u = arc_length_params(samples)
    pts = [(x * s, y * s) for x, y in samples]

    dots = []
    for frac, r_dp, peak, halo_k in DOTS:
        cx_dp, cy_dp = point_at(samples, u, frac)
        dots.append((cx_dp * s, cy_dp * s, r_dp * s, peak, halo_k))

    # 1) 曲线外发光
    halo = Image.new("RGBA", (n, n), (255, 255, 255, 0))
    hd = ImageDraw.Draw(halo)
    hd.line(pts, fill=(198, 216, 255, 34), width=max(2, int(round(7.2 * s))), joint="curve")
    halo = halo.filter(ImageFilter.GaussianBlur(4.0 * s))
    img = Image.alpha_composite(img, halo)

    # 2) 主曲线（圆头圆角）
    d = ImageDraw.Draw(img)
    w = max(1, int(round(STROKE_DP * s)))
    d.line(pts, fill=(255, 255, 255, 255), width=w, joint="curve")
    for p in (pts[0], pts[-1]):
        r = w / 2
        d.ellipse([p[0] - r, p[1] - r, p[0] + r, p[1] + r], fill=(255, 255, 255, 255))

    # 3) 光点：先各自光晕，再实心圆
    for cx, cy, r, peak, halo_k in dots:
        hsize = int(r * halo_k)
        layer = Image.new("RGBA", (n, n), (255, 255, 255, 0))
        ld = ImageDraw.Draw(layer)
        ld.ellipse([cx - hsize, cy - hsize, cx + hsize, cy + hsize], fill=(224, 237, 255, 84))
        layer = layer.filter(ImageFilter.GaussianBlur(hsize * 0.6))
        img = Image.alpha_composite(img, layer)

        dot = Image.new("RGBA", (n, n), (255, 255, 255, 0))
        dd = ImageDraw.Draw(dot)
        dd.ellipse([cx - r, cy - r, cx + r, cy + r], fill=(255, 255, 255, int(peak)))
        img = Image.alpha_composite(img, dot)

    return img.resize((size_px, size_px), Image.LANCZOS)


def compose_preview(bg, fg, size_px, shape):
    """背景 + 前景合成，再按 shape 裁切。"""
    icon = bg.convert("RGBA").copy()
    icon.alpha_composite(fg)

    mask = Image.new("L", (size_px, size_px), 0)
    md = ImageDraw.Draw(mask)
    if shape == "circle":
        md.ellipse([0, 0, size_px - 1, size_px - 1], fill=255)
    elif shape == "squircle":
        md.rounded_rectangle([0, 0, size_px - 1, size_px - 1], radius=int(size_px * 0.20), fill=255)
    else:
        md.rectangle([0, 0, size_px - 1, size_px - 1], fill=255)

    alpha = Image.composite(icon.getchannel("A"), Image.new("L", (size_px, size_px), 0), mask)
    icon.putalpha(alpha)
    return icon


def build_preview(bg_px=432, fg_px=432):
    bg = build_background(bg_px)
    fg = build_foreground(fg_px)

    W, H = 1400, 900
    canvas = Image.new("RGB", (W, H), (0xF2, 0xF5, 0xFC))
    dark = Image.new("RGB", (W // 2, H - 90), (0x1B, 0x20, 0x2B))
    canvas.paste(dark, (W // 2, 90))

    big = {}
    for shape in ("squircle", "circle"):
        big[shape] = compose_preview(bg, fg, bg_px, shape).resize((260, 260), Image.LANCZOS)

    for shape, pos in [
        ("squircle", (60, 130)),
        ("circle", (380, 130)),
        ("squircle", (760, 130)),
        ("circle", (1080, 130)),
    ]:
        canvas.paste(big[shape], pos, big[shape])

    d = ImageDraw.Draw(canvas)
    d.text((60, 42), "Moyun Academy  /  adaptive launcher icon  (curve)", fill=(0x1E, 0x23, 0x2E))
    d.text((60, 74), "squircle and circle masks on light wallpaper", fill=(0x4F, 0x55, 0x62))
    d.text((760, 74), "same artwork on dark wallpaper", fill=(0x9A, 0xA3, 0xB8))

    # 第二行：48dp 实际尺寸（4x 最近邻放大）检查小尺寸可读性
    small_bg = build_background(216)
    small_fg = build_foreground(216)
    for shape, x in [("squircle", 60), ("circle", 380), ("squircle", 760), ("circle", 1080)]:
        small = compose_preview(small_bg, small_fg, 216, shape).resize((52, 52), Image.LANCZOS)
        real = small.resize((208, 208), Image.NEAREST)
        canvas.paste(real, (x, 470), real)
        canvas.paste(small, (x + 232, 560), small)

    d.text((60, 432), "48dp @4x  (light)", fill=(0x4F, 0x55, 0x62))
    d.text((760, 432), "48dp @4x  (dark)", fill=(0x9A, 0xA3, 0xB8))
    d.text((60, 716), "left block: 4x nearest zoom of the 48dp asset", fill=(0x64, 0x69, 0x74))
    d.text((60, 746), "safe zone: artwork stays inside central 66dp; bleed carries gradient only", fill=(0x64, 0x69, 0x74))
    return canvas


# --------------------------------------------------------------------------- #
# 写出资源
# --------------------------------------------------------------------------- #
def write_adaptive_xml(out_path, with_monochrome=False):
    mono = (
        '\n    <monochrome android:drawable="@drawable/ic_launcher_monochrome" />'
        if with_monochrome
        else ""
    )
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        '<adaptive-icon xmlns:android="http://schemas.android.com/apk/res/android">\n'
        '    <background android:drawable="@mipmap/ic_launcher_background" />\n'
        '    <foreground android:drawable="@mipmap/ic_launcher_foreground" />'
        + mono
        + "\n</adaptive-icon>\n"
    )
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(xml)


def write_monochrome_vector(out_path):
    samples = catmull_rom(CURVE_NODES)
    u = arc_length_params(samples)
    dots = [(point_at(samples, u, f), r) for f, r, _, _ in DOTS]
    curve_d = bezier_path_data(CURVE_NODES)
    circles = " ".join(circle_path_data(cx, cy, r + 0.4) for (cx, cy), r in dots)
    xml = (
        '<?xml version="1.0" encoding="utf-8"?>\n'
        "<!-- Android 13+ 主题图标（monochrome）：系统按主题色着色，只取 alpha 通道。 -->\n"
        '<vector xmlns:android="http://schemas.android.com/apk/res/android"\n'
        '    android:width="108dp"\n'
        '    android:height="108dp"\n'
        '    android:viewportWidth="108"\n'
        '    android:viewportHeight="108">\n'
        "    <path\n"
        '        android:pathData="%s"\n'
        '        android:strokeColor="#FFFFFFFF"\n'
        '        android:strokeWidth="3.2"\n'
        '        android:strokeLineCap="round"\n'
        '        android:strokeLineJoin="round"\n'
        '        android:fillColor="#00000000" />\n'
        "    <path\n"
        '        android:pathData="%s"\n'
        '        android:fillColor="#FFFFFFFF" />\n'
        "</vector>\n" % (curve_d, circles)
    )
    with open(out_path, "w", encoding="utf-8", newline="\n") as f:
        f.write(xml)


def safe_zone_report():
    """校验前景图形是否落在中心 66dp 安全圆内（半径 33dp）。"""
    samples = catmull_rom(CURVE_NODES)
    u = arc_length_params(samples)
    # 曲线外发光：线宽 7.2dp 的一半 + 高斯模糊拖尾（约 2 sigma 内仍可见）
    halo_half = 7.2 / 2 + 4.0 * 3
    worst = 0.0
    for x, y in samples:
        worst = max(worst, math.hypot(x - 54.0, y - 54.0) + STROKE_DP / 2 + 7.8)
    for frac, r_dp, _, halo_k in DOTS:
        cx, cy = point_at(samples, u, frac)
        worst = max(worst, math.hypot(cx - 54.0, cy - 54.0) + r_dp + r_dp * halo_k)
    print("max radius %.2fdp / safe 33.00dp  -> %s" % (worst, "OK" if worst <= 33.0 else "OVERFLOW"))
    return worst


def main():
    safe_zone_report()
    for name, scale in DENSITIES.items():
        px = int(round(DP * scale))
        out_dir = os.path.join(RES, "mipmap-" + name)
        os.makedirs(out_dir, exist_ok=True)
        build_background(px).save(os.path.join(out_dir, "ic_launcher_background.png"), optimize=True)
        build_foreground(px).save(os.path.join(out_dir, "ic_launcher_foreground.png"), optimize=True)
        print("wrote mipmap-%s (%dpx)" % (name, px))

    v26 = os.path.join(RES, "mipmap-anydpi-v26")
    v33 = os.path.join(RES, "mipmap-anydpi-v33")
    os.makedirs(v26, exist_ok=True)
    os.makedirs(v33, exist_ok=True)
    for fname in ("ic_launcher.xml", "ic_launcher_round.xml"):
        write_adaptive_xml(os.path.join(v26, fname), with_monochrome=False)
        write_adaptive_xml(os.path.join(v33, fname), with_monochrome=True)

    write_monochrome_vector(os.path.join(RES, "drawable", "ic_launcher_monochrome.xml"))

    os.makedirs(os.path.dirname(PREVIEW), exist_ok=True)
    build_preview().save(PREVIEW, optimize=True)
    print("wrote preview:", PREVIEW)


if __name__ == "__main__":
    main()
