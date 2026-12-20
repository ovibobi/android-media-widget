#!/usr/bin/env python3
"""
assemble.py — turns the 2x PNG frames from capture.mjs into the README showcase GIF,
poster PNG, contact sheet, optional background previews and a validation report.

This is a standalone media tool for tools/widget-showcase-gif/README.md; it is not an
app or Gradle dependency and nothing here ships in the APK.

Pipeline
  1. Read each 2x PNG frame, downscale to 1x with Lanczos (840x206 or 900x260 RGBA).
  2. Build ONE global 255-colour palette (+ index 0 reserved for transparency) with
     Pillow's median-cut quantizer over the 8 settled hold frames + 8 mid-transition
     frames, so every frame shares the same palette (smaller LZW streams, stable deltas).
  3. Exact nearest-palette quantisation with a 7-bit RGB lookup table (numpy). A
     deterministic 8x8 Bayer ordered-dither offset is applied only where the pixel is
     genuinely between palette entries (the undithered error exceeds --dither-flat),
     so flat UI colours (cards, accents, text) map to their exact palette entry and stay
     rock-stable between frames, while gradients get smooth ordered dithering.
     Because quantisation is per-pixel and deterministic, static pixels stay byte-identical
     across frames, which keeps Pillow's frame-delta optimisation effective (unlike
     Floyd-Steinberg error diffusion, which couples pixels across the whole frame).
  4. Threshold antialiased alpha at 128 for GIF's 1-bit transparency (alpha >= 128 opaque).
  5. Save with Pillow's GIF writer: global palette, optimize=True (delta bounding boxes +
     transparent unchanged pixels), disposal=1 (do not dispose), loop=0 (forever).
  6. Re-open / parse the GIF to validate frames, timing, loop, palette, file size and
     pixel-exact reconstruction against the intended quantised frames (accounting for
     identical-frame merging by the GIF encoder).

Requires Pillow and numpy (pinned in tools/widget-showcase-gif/requirements.txt). Install
them into the git-ignored scratch cache, a venv, or an external folder — never commit them:
    python -m pip install --target .cache/widget-showcase-gif/py -r tools/widget-showcase-gif/requirements.txt
    set PYTHONPATH=.cache/widget-showcase-gif/py

Outputs:
    <out>/<name>.gif                      the animated GIF
    <out>/<poster-name>                   frame 0 poster PNG (unless --no-poster)
    <out>/<preview-dir>/<prefix>-*.png    optional light/dark background previews (--previews)
    --contact-sheet <path>                optional 2x4 contact sheet PNG
    <report>                              validation report JSON (default: in the frames dir;
                                          keep frames under .cache/widget-showcase-gif/ so
                                          scratch data stays git-ignored)
"""
import argparse
import json
import os
import struct
import sys
import time
from collections import Counter

try:
    import numpy as np
except Exception as exc:  # pragma: no cover
    sys.stderr.write("numpy is required: python -m pip install --target .cache/widget-showcase-gif/py "
                     "-r tools/widget-showcase-gif/requirements.txt (or run tools/widget-showcase-gif/regenerate.ps1 "
                     "-InstallDeps). Import error: %s\n" % exc)
    sys.exit(2)
try:
    from PIL import Image, ImageChops, ImageDraw, ImageFont
except Exception as exc:  # pragma: no cover
    sys.stderr.write("Pillow is required: python -m pip install --target .cache/widget-showcase-gif/py "
                     "-r tools/widget-showcase-gif/requirements.txt (or run tools/widget-showcase-gif/regenerate.ps1 "
                     "-InstallDeps). Import error: %s\n" % exc)
    sys.exit(2)


# --------------------------------------------------------------------------- #
# Ordered dithering (8x8 Bayer)
# --------------------------------------------------------------------------- #

def _bayer(n):
    if n == 1:
        return [[0]]
    half = _bayer(n // 2)
    out = [[0] * n for _ in range(n)]
    for y in range(n // 2):
        for x in range(n // 2):
            v = 4 * half[y][x]
            out[y][x] = v
            out[y][x + n // 2] = v + 2
            out[y + n // 2][x] = v + 3
            out[y + n // 2][x + n // 2] = v + 1
    return out


def make_bayer_offset(width, height, strength):
    """int32 (H, W, 1) per-pixel offset in [-strength/2, +strength/2]."""
    b8 = _bayer(8)
    tile = np.zeros((8, 8), dtype=np.float64)
    for y in range(8):
        for x in range(8):
            tile[y, x] = (b8[y][x] + 0.5) / 64.0 - 0.5
    tiled = np.tile(tile, (height // 8 + 1, width // 8 + 1))[:height, :width]
    return np.round(tiled * strength).astype(np.int32)[:, :, None]


# --------------------------------------------------------------------------- #
# Frame loading
# --------------------------------------------------------------------------- #

def load_frame_png(path, width, height):
    im = Image.open(path)
    if im.mode != "RGBA":
        im = im.convert("RGBA")
    if im.size != (width, height):
        im = im.resize((width, height), Image.Resampling.LANCZOS)
    return im


def composite_on(rgba, bg):
    base = Image.new("RGBA", rgba.size, (bg[0], bg[1], bg[2], 255))
    return Image.alpha_composite(base, rgba).convert("RGB")


def rounded_rect_coverage(width, height, radius, ss=4):
    """Analytic anti-aliased coverage (0..1) of a rounded rectangle, supersampled ss x ss.
    Used as ONE constant alpha mask for every frame (GIF gets coverage >= 0.5), so corner
    pixels never flip between opaque and transparent between delta-encoded frames."""
    xs = (np.arange(width * ss, dtype=np.float64) + 0.5) / ss
    ys = (np.arange(height * ss, dtype=np.float64) + 0.5) / ss
    dx = np.maximum(np.maximum(radius - xs, xs - (width - radius)), 0.0)
    dy = np.maximum(np.maximum(radius - ys, ys - (height - radius)), 0.0)
    inside = (dx[None, :] ** 2 + dy[:, None] ** 2) <= float(radius * radius)
    cov = inside.reshape(height, ss, width, ss).mean(axis=(1, 3))
    return cov.astype(np.float32)


# --------------------------------------------------------------------------- #
# Global palette + exact nearest-palette lookup table
# --------------------------------------------------------------------------- #

def build_global_palette(frames, meta, colors):
    """Median-cut palette from settled hold frames + mid-transition blends."""
    hold = meta["holdMs"]
    trans = meta["transMs"]
    slot = meta["slotMs"]
    fm = meta["frameMs"]
    n = len(meta["styles"])
    picks = []
    for k in range(n):
        picks.append(int(round((k * slot + hold * 0.55) / fm)) % len(frames))
        picks.append(int(round((k * slot + hold + trans * 0.5) / fm)) % len(frames))
    seen = set()
    picks = [p for p in picks if not (p in seen or seen.add(p))]
    w, h = frames[0].size
    sheet = Image.new("RGB", (w, h * len(picks)))
    for j, idx in enumerate(picks):
        sheet.paste(composite_on(frames[idx], (0, 0, 0)), (0, j * h))
    q = sheet.quantize(colors=colors, method=Image.Quantize.MEDIANCUT, dither=Image.Dither.NONE)
    pal = list(q.getpalette()[: colors * 3])
    if len(pal) < colors * 3:
        pal += [0] * (colors * 3 - len(pal))
    # de-duplicate (median cut can occasionally repeat a cluster mean) and pad
    uniq = []
    for i in range(colors):
        c = (pal[i * 3], pal[i * 3 + 1], pal[i * 3 + 2])
        if c not in uniq:
            uniq.append(c)
    while len(uniq) < colors:
        uniq.append((0, 0, 0))
    pal = [v for c in uniq for v in c]
    return pal, picks


def build_lookup_table(pal, colors):
    """7-bit RGB (128^3) -> nearest opaque palette index (0..colors-1).

    Bin centre for 7-bit value c is 8-bit value 2c+1. Exact squared Euclidean distance
    against all palette colours; vectorised with numpy in 128 r-slices.
    """
    pal_arr = np.asarray(pal, dtype=np.int32).reshape(colors, 3)
    g, b = np.meshgrid(np.arange(128, dtype=np.int32), np.arange(128, dtype=np.int32), indexing="ij")
    cg = (g * 2 + 1)[:, :, None]   # (128,128,1)
    cb = (b * 2 + 1)[:, :, None]
    dg = (cg - pal_arr[None, None, :, 1]) ** 2   # (128,128,colors)
    db = (cb - pal_arr[None, None, :, 2]) ** 2
    lut = np.empty((128, 128, 128), dtype=np.uint8)
    for r in range(128):
        dr = ((2 * r + 1) - pal_arr[:, 0]) ** 2
        dist = dg + db + dr[None, None, :]
        lut[r] = np.argmin(dist, axis=2).astype(np.uint8)
    return lut


def quantize_frames(frames, pal, lut, colors, width, height, dither_strength, dither_flat, opaque_mask):
    """Quantise frames to P frames using one shared palette; index 0 = transparent.
    `opaque_mask` is the constant (H, W) boolean coverage mask shared by every frame."""
    full_pal = bytes([255, 0, 255] + pal)
    pal_arr = np.asarray(pal, dtype=np.int32).reshape(colors, 3)
    offset = make_bayer_offset(width, height, dither_strength) if dither_strength > 0 else None

    out = []
    idx_list = []
    dither_pixels = 0
    total_opaque = 0
    for rgba in frames:
        arr = np.asarray(rgba, dtype=np.uint8)
        rgb = arr[:, :, :3].astype(np.int32)
        # exact-ish nearest palette entry (7-bit LUT)
        idx0 = lut[rgb[:, :, 0] >> 1, rgb[:, :, 1] >> 1, rgb[:, :, 2] >> 1]
        if offset is not None:
            diff = rgb - pal_arr[idx0]
            err0 = (diff * diff).sum(axis=2)
            use_dither = err0 > dither_flat
            if use_dither.any():
                drgb = np.clip(rgb + offset, 0, 255)
                idxd = lut[drgb[:, :, 0] >> 1, drgb[:, :, 1] >> 1, drgb[:, :, 2] >> 1]
                idx = np.where(use_dither, idxd, idx0)
                dither_pixels += int(use_dither.sum())
            else:
                idx = idx0
        else:
            idx = idx0
        opaque = opaque_mask
        total_opaque += int(opaque.sum())
        pidx = np.where(opaque, idx.astype(np.uint8) + 1, np.uint8(0))
        pimg = Image.frombytes("P", (width, height), pidx.tobytes())
        pimg.putpalette(list(full_pal))
        pimg.info["transparency"] = 0
        out.append(pimg)
        idx_list.append(pidx.tobytes())
    stats = {
        "dither_pixels": dither_pixels,
        "dither_pixel_pct": round(100.0 * dither_pixels / max(1, total_opaque), 2),
    }
    return out, idx_list, stats


# --------------------------------------------------------------------------- #
# GIF inspection (independent parser for ground-truth validation)
# --------------------------------------------------------------------------- #

def parse_gif(data):
    """Minimal GIF89a parser: canvas, global palette, frames (offset/size/delay/disposal/
    transparency/local palette/compressed bytes), loop count, app extensions and comment."""
    assert data[:6] in (b"GIF87a", b"GIF89a"), "not a GIF"
    canvas_w, canvas_h, packed, bg_index, aspect = struct.unpack_from("<HHBBB", data, 6)
    pos = 13
    gct = None
    if packed & 0x80:
        n = 3 * (2 ** ((packed & 7) + 1))
        gct = data[pos:pos + n]
        pos += n
    frames = []
    gce = None
    loop = None
    comment = b""
    app_exts = []
    while pos < len(data):
        b = data[pos]
        if b == 0x3B:  # trailer
            pos += 1
            break
        if b == 0x21:  # extension
            label = data[pos + 1]
            pos += 2
            chunks = []
            while True:
                ln = data[pos]
                pos += 1
                if ln == 0:
                    break
                chunks.append(data[pos:pos + ln])
                pos += ln
            block = b"".join(chunks)
            if label == 0xF9:
                packed_gce, delay_cs, trans_idx = struct.unpack_from("<BHB", block, 0)
                gce = {
                    "disposal": (packed_gce >> 2) & 7,
                    "transparency_flag": bool(packed_gce & 1),
                    "transparency_index": trans_idx if (packed_gce & 1) else None,
                    "delay_cs": delay_cs,
                    "delay_ms": delay_cs * 10,
                    "user_input": bool(packed_gce & 2),
                }
            elif label == 0xFE:
                comment += block
            elif label == 0xFF:
                app_exts.append(block[:11].decode("latin1", "replace"))
                if block[:11] == b"NETSCAPE2.0" and len(block) >= 14 and block[11] == 1:
                    loop = struct.unpack_from("<H", block, 12)[0]
            continue
        if b == 0x2C:  # image descriptor
            left, top, w, h, ipacked = struct.unpack_from("<HHHHB", data, pos + 1)
            pos += 10
            lct = None
            if ipacked & 0x80:
                n = 3 * (2 ** ((ipacked & 7) + 1))
                lct = data[pos:pos + n]
                pos += n
            lzw_min = data[pos]
            pos += 1
            start = pos
            while True:
                ln = data[pos]
                pos += 1
                if ln == 0:
                    break
                pos += ln
            comp_bytes = pos - start
            frames.append({
                "left": left, "top": top, "width": w, "height": h,
                "interlaced": bool(ipacked & 0x40),
                "local_color_table": lct is not None,
                "lzw_min_code_size": lzw_min,
                "compressed_bytes": comp_bytes,
                "delay_ms": gce["delay_ms"] if gce else 0,
                "disposal": gce["disposal"] if gce else 0,
                "transparency_index": gce["transparency_index"] if gce else None,
                "bbox_area": w * h,
            })
            gce = None
            continue
        raise ValueError("Unexpected GIF block 0x%02X at %d" % (b, pos))
    return {
        "version": data[:6].decode("ascii"),
        "canvas": [canvas_w, canvas_h],
        "global_color_table_entries": (len(gct) // 3) if gct else 0,
        "global_color_table": gct,
        "background_index": bg_index,
        "aspect": aspect,
        "loop": loop,
        "app_extensions": app_exts,
        "comment": comment.decode("utf-8", "replace"),
        "frames": frames,
        "trailing_bytes": len(data) - pos,
    }


def decode_gif_frames(path):
    """Decode every composited frame to RGBA using Pillow's GIF reader."""
    im = Image.open(path)
    frames = []
    durations = []
    for i in range(im.n_frames):
        im.seek(i)
        durations.append(im.info.get("duration", 0))
        frames.append(im.convert("RGBA"))
    return frames, durations


def expected_groups(idx_list, frame_ms):
    """Merge consecutive identical quantised frames the way Pillow's GIF writer does."""
    groups = []
    for b in idx_list:
        if groups and groups[-1]["bytes"] == b:
            groups[-1]["duration"] += frame_ms
            groups[-1]["count"] += 1
        else:
            groups.append({"bytes": b, "duration": frame_ms, "count": 1, "firstIndex": len(groups)})
    return groups


# --------------------------------------------------------------------------- #
# Drawing helpers for review assets
# --------------------------------------------------------------------------- #

def load_font(name, size):
    for folder in (r"C:\Windows\Fonts", "/usr/share/fonts/truetype/dejavu", "/Library/Fonts"):
        p = os.path.join(folder, name)
        if os.path.exists(p):
            try:
                return ImageFont.truetype(p, size)
            except Exception:
                pass
    return ImageFont.load_default()


def make_contact_sheet(frames, meta, out_path, cell_w=600):
    """2 x 4 contact sheet of the 8 settled styles from the raw 1x frames."""
    fm = meta["frameMs"]
    slot = meta["slotMs"]
    n = len(meta["styles"])
    w, h = frames[0].size
    cell_h = int(round(h * cell_w / w))

    bg = (14, 17, 27)
    ink = (238, 242, 250)
    sub = (150, 162, 184)
    margin = 36
    gap_x = 28
    row_gap = 26
    header_h = 82
    cap_h = 56
    row_h = cell_h + 12 + cap_h
    W = margin * 2 + cell_w * 2 + gap_x
    H = margin + header_h + row_h * 4 + row_gap * 3
    sheet = Image.new("RGB", (W, H), bg)
    d = ImageDraw.Draw(sheet)
    f_title = load_font("seguisb.ttf", 24)
    f_sub = load_font("segoeui.ttf", 13)
    f_cap = load_font("seguisb.ttf", 16)
    f_meta = load_font("segoeui.ttf", 12)

    d.text((margin, margin - 6), "Media Widget — animated styles showcase: sequence contact sheet", font=f_title, fill=ink)
    d.text((margin, margin + 30),
           "%d styles · %d frames at %d fps · %.1f s seamless loop · %dx%d strip (same footprint as the README hero captures)"
           % (n, meta["frameCount"], meta["fps"], meta["totalMs"] / 1000.0, w, h), font=f_sub, fill=sub)

    for k, st in enumerate(meta["styles"]):
        col = k % 2
        row = k // 2
        x = margin + col * (cell_w + gap_x)
        y = margin + header_h + row * (row_h + row_gap)
        # settled frame just before the transition begins (hold end state)
        idx = int(round((k * slot + meta["holdMs"] - fm) / fm)) % len(frames)
        fr = frames[idx]
        cell = fr.resize((cell_w, cell_h), Image.Resampling.LANCZOS)
        comp = composite_on(cell, bg)
        sheet.paste(comp, (x, y))
        pal = st["palette"]
        cy = y + cell_h + 12
        d.text((x + 2, cy), "%d · %s  —  %s" % (k + 1, st["label"], "playing" if st["playing"] else "paused"),
               font=f_cap, fill=ink)
        detail = "bg %s%s · text %s · accent %s %s (%s glyph) · contrast %.1f:1 · \"%s\" — %s" % (
            pal["rawBg"], (" @ %d%%" % pal["bgOpacityPct"]) if pal["bgOpacityPct"] < 100 else "",
            pal["text"], pal["accentName"], pal["accent"], pal["glyphMode"],
            pal["textContrast"], st["track"]["title"], st["track"]["artist"])
        d.text((x + 2, cy + 24), detail, font=f_meta, fill=sub)

    sheet.save(out_path, optimize=True)
    return {"path": out_path, "size": list(sheet.size)}


def make_background_preview(gif_frames, meta, out_path, bg, caption_color, picks):
    """Stack a few GIF-decoded frames on a README-like page colour to check edges."""
    w, h = gif_frames[0].size
    margin = 40
    gap = 34
    cap_h = 26
    W = w + margin * 2
    H = margin * 2 + len(picks) * (h + cap_h) + (len(picks) - 1) * gap
    page = Image.new("RGB", (W, H), bg)
    d = ImageDraw.Draw(page)
    f_cap = load_font("segoeui.ttf", 13)
    y = margin
    for idx, label in picks:
        d.text((margin, y), label, font=f_cap, fill=caption_color)
        y += cap_h
        fr = gif_frames[idx]
        if fr.mode != "RGBA":
            fr = fr.convert("RGBA")
        comp = Image.alpha_composite(Image.new("RGBA", (w, h), (bg[0], bg[1], bg[2], 255)), fr).convert("RGB")
        page.paste(comp, (margin, y))
        y += h + gap
    page.save(out_path, optimize=True)
    return {"path": out_path, "size": list(page.size)}


# --------------------------------------------------------------------------- #
# Main
# --------------------------------------------------------------------------- #

def main():
    ap = argparse.ArgumentParser(description="Assemble the Media Widget showcase GIF")
    ap.add_argument("--frames", required=True, help="directory with manifest.json and frame_XXXX.png")
    ap.add_argument("--out", required=True, help="output directory for the GIF/poster (e.g. docs/screenshots)")
    ap.add_argument("--name", required=True, help="output basename, e.g. widget-styles-showcase")
    ap.add_argument("--poster-name", default=None, help="poster PNG basename (default: widget-styles-poster[-stage].png)")
    ap.add_argument("--no-poster", action="store_true", help="do not write a poster PNG")
    ap.add_argument("--palette-colors", type=int, default=255, help="opaque palette size (default 255 + transparent slot)")
    ap.add_argument("--dither", type=float, default=10.0, help="ordered-dither strength in 0..255 levels (0 disables)")
    ap.add_argument("--dither-flat", type=float, default=16.0, help="skip dithering when squared error to nearest palette entry is <= this")
    ap.add_argument("--duration", type=int, default=0, help="force per-frame duration ms (default: manifest frameMs)")
    ap.add_argument("--contact-sheet", default=None, help="also write a 2x4 contact sheet PNG at this path")
    ap.add_argument("--previews", action="store_true", help="write previews on white / GitHub-dark backgrounds")
    ap.add_argument("--preview-prefix", default="widget-styles-preview", help="prefix for preview PNGs")
    ap.add_argument("--preview-dir", default=None, help="directory for --previews images (default: --out)")
    ap.add_argument("--report", default=None, help="validation report JSON path (default: <frames>/validation-report-<name>.json)")
    args = ap.parse_args()

    t0 = time.time()
    frames_dir = args.frames
    meta = json.load(open(os.path.join(frames_dir, "manifest.json"), encoding="utf-8"))
    variant = meta["variant"]
    width, height = meta["width"], meta["height"]
    scale = meta["renderScale"]
    frame_ms = args.duration or int(round(meta["frameMs"]))
    n_frames = meta["frameCount"]
    colors = args.palette_colors
    assert 1 <= colors <= 255

    # 1. load + downscale
    raw_frames = []
    for i in range(n_frames):
        p = os.path.join(frames_dir, "frame_%04d.png" % i)
        raw_frames.append(load_frame_png(p, width, height))
    print("[assemble] loaded %d frames -> %dx%d RGBA (source %dx%d @%dx) in %.1fs" % (
        n_frames, width, height, width * scale, height * scale, scale, time.time() - t0))

    # 2. global palette
    t1 = time.time()
    pal, palette_picks = build_global_palette(raw_frames, meta, colors)
    print("[assemble] palette: median-cut %d colours from %d sample frames (%.1fs)" % (
        colors, len(palette_picks), time.time() - t1))

    # 2b. exact nearest-palette LUT
    t1b = time.time()
    lut = build_lookup_table(pal, colors)
    print("[assemble] built 7-bit nearest-palette LUT in %.1fs" % (time.time() - t1b))

    # 2c. constant rounded-corner mask (same for every frame)
    outer_radius = meta.get("outerRadius", 44 if variant == "stage" else 48)
    coverage = rounded_rect_coverage(width, height, outer_radius, ss=4)
    opaque_mask = coverage >= 0.5
    print("[assemble] corner mask: rounded rect r=%dpx at %dx supersample, opaque pixels=%d/%d (%.2f%%)" % (
        outer_radius, 4, int(opaque_mask.sum()), width * height, 100.0 * opaque_mask.sum() / (width * height)))

    # 3. ordered-dither + quantise
    t2 = time.time()
    p_frames, idx_list, qstats = quantize_frames(raw_frames, pal, lut, colors, width, height, args.dither, args.dither_flat, opaque_mask)
    print("[assemble] quantised %d frames (bayer 8x8 strength %.1f, flat threshold %.0f, dither applied to %.1f%% of opaque pixels) in %.1fs" % (
        len(p_frames), args.dither, args.dither_flat, qstats["dither_pixel_pct"], time.time() - t2))
    c = Counter()
    for idxb in idx_list:
        c.update(idxb)
    used_colors = sorted(k for k in c if k != 0)
    print("[assemble] palette entries used (opaque): %d of %d" % (len(used_colors), colors))

    # 4. save GIF (global palette + Pillow delta optimization)
    os.makedirs(args.out, exist_ok=True)
    gif_path = os.path.join(args.out, args.name + ".gif")
    t3 = time.time()
    pal_bytes = bytes([255, 0, 255] + pal)
    p_frames[0].save(
        gif_path,
        format="GIF",
        save_all=True,
        append_images=p_frames[1:],
        duration=frame_ms,
        loop=0,
        optimize=True,
        disposal=1,
        transparency=0,
        palette=pal_bytes,
        comment=("Media Widget styles showcase (%s): %d styles, %.2fs loop; generated from HTML frames by frame-generator.html + capture.mjs + assemble.py"
                 % (variant, len(meta["styles"]), meta["totalMs"] / 1000.0)).encode("utf-8"),
    )
    save_s = time.time() - t3
    file_size = os.path.getsize(gif_path)
    print("[assemble] wrote %s (%.2f MB, %.1fs)" % (gif_path, file_size / (1024 * 1024), save_s))

    # 5. validate: raw GIF structure + Pillow decode pixel-exact comparison
    t4 = time.time()
    data = open(gif_path, "rb").read()
    parsed = parse_gif(data)
    dec_frames, dec_durations = decode_gif_frames(gif_path)
    gif_spec = parsed["frames"]
    groups = expected_groups(idx_list, frame_ms)
    total_duration = sum(f["delay_ms"] for f in gif_spec)
    expected_total = frame_ms * n_frames

    full_pal = np.asarray([255, 0, 255] + pal, dtype=np.uint8).reshape(colors + 1, 3)
    exact_mismatch_px = 0
    max_channel_diff = 0
    duration_mismatch = 0
    frame_mismatch = 0
    exp_alpha_mismatch = 0
    if len(dec_frames) != len(groups):
        frame_mismatch = abs(len(dec_frames) - len(groups))
    for i in range(min(len(dec_frames), len(groups))):
        grp = groups[i]
        if gif_spec[i]["delay_ms"] != grp["duration"]:
            duration_mismatch += 1
        got = np.asarray(dec_frames[i].convert("RGBA"), dtype=np.uint8)
        pidx = np.frombuffer(grp["bytes"], dtype=np.uint8).reshape(height, width)
        exp_opaque = opaque_mask
        got_opaque = got[:, :, 3] >= 128
        alpha_bad = int(np.count_nonzero(exp_opaque != got_opaque))
        exp_rgb = full_pal[pidx]
        rgb_bad = np.any(got[:, :, :3] != exp_rgb, axis=2) & exp_opaque
        nbad = int(np.count_nonzero(rgb_bad)) + alpha_bad
        if nbad:
            exact_mismatch_px += nbad
            exp_alpha_mismatch += alpha_bad
            if np.any(rgb_bad):
                max_channel_diff = max(max_channel_diff, int(np.abs(got[:, :, :3].astype(np.int16) - exp_rgb.astype(np.int16))[rgb_bad].max()))
    dec_colors = set()
    for i in range(0, len(dec_frames), max(1, len(dec_frames) // 32)):
        got = np.asarray(dec_frames[i].convert("RGBA"), dtype=np.uint8)
        opaque_px = got[got[:, :, 3] >= 128][:, :3]
        if len(opaque_px):
            u = np.unique(opaque_px, axis=0)
            dec_colors.update(map(tuple, u.tolist()))

    deltas = gif_spec[1:]
    delta_areas = [f["bbox_area"] for f in deltas]
    loop_ok = parsed["loop"] == 0
    decode_ok = (exact_mismatch_px == 0 and len(dec_frames) == len(groups) and len(gif_spec) == len(groups)
                 and duration_mismatch == 0 and sum(f["delay_ms"] for f in gif_spec) == expected_total)

    report = {
        "generatedAt": time.strftime("%Y-%m-%dT%H:%M:%S%z"),
        "asset": args.name + ".gif",
        "variant": variant,
        "dimensions": {"width": width, "height": height, "sourceCapture": [width * scale, height * scale], "renderScale": scale},
        "timing": {
            "durationMs": total_duration, "expectedDurationMs": expected_total,
            "frameCount": len(gif_spec), "sourceFrameCount": n_frames,
            "identicalSourceFramesMerged": n_frames - len(groups),
            "delayMs": frame_ms, "effectiveFps": round(len(gif_spec) / (total_duration / 1000.0), 3) if total_duration else None,
            "loop": parsed["loop"], "loopForever": loop_ok, "gifVersion": parsed["version"],
        },
        "timeline": {
            "styles": len(meta["styles"]), "holdMs": meta["holdMs"], "transitionMs": meta["transMs"],
            "slotMs": meta["slotMs"], "transition": "horizontal slide (new style enters from the right), easeInOutCubic",
            "progressBar": "advances during hold for playing styles; clock ticks with elapsed seconds",
            "artMotion": "subtle alternating Ken Burns zoom (1.025x <-> 1.085x, cosine-eased) during each hold",
            "pausedStyles": "play glyph + gentle two-beat breathing pulse on the solid accent circle",
        },
        "palette": {
            "opaqueColors": colors, "transparentIndex": 0, "globalColorTableEntries": parsed["global_color_table_entries"],
            "localColorTables": sum(1 for f in gif_spec if f["local_color_table"]),
            "entriesUsedOpaque": len(used_colors), "decodedUniqueOpaqueColorsSampled": len(dec_colors),
            "quantizer": "Pillow median-cut over 8 settled + 8 mid-transition frames, shared global palette; exact 7-bit RGB lookup nearest-colour",
            "dithering": ({"type": "ordered 8x8 Bayer", "strength": args.dither, "flatSkipSquaredError": args.dither_flat,
                           "pixelsDitheredPct": qstats["dither_pixel_pct"]} if args.dither else {"type": "none"}),
        },
        "optimization": {
            "encoder": "Pillow %s GifImagePlugin" % getattr(__import__("PIL"), "__version__", "?"),
            "settings": "optimize=True (delta bounding boxes + transparent unchanged pixels), disposal=1, loop=0, global palette",
            "gifFramesWritten": len(gif_spec), "deltaFrames": len(deltas),
            "avgDeltaBboxAreaPct": round(100.0 * sum(delta_areas) / len(delta_areas) / (width * height), 2) if delta_areas else 0,
            "maxDeltaBboxAreaPct": round(100.0 * max(delta_areas) / (width * height), 2) if delta_areas else 0,
            "compressedImageBytesTotal": sum(f["compressed_bytes"] for f in gif_spec),
            "largestFrameCompressedBytes": max(f["compressed_bytes"] for f in gif_spec),
        },
        "file": {"path": gif_path, "bytes": file_size, "megabytes": round(file_size / (1024 * 1024), 3)},
        "validation": {
            "gifParser": "assemble.py parse_gif (independent GIF89a block parser)",
            "decoder": "Pillow GIF reader, every frame composited to RGBA",
            "framesDecoded": len(dec_frames), "expectedUniqueFrames": len(groups),
            "pixelExactVsQuantizedSource": decode_ok,
            "mismatchedPixels": exact_mismatch_px, "alphaMismatchedPixels": exp_alpha_mismatch,
            "frameCountMismatches": frame_mismatch, "durationMismatches": duration_mismatch,
            "maxChannelDiff": max_channel_diff,
            "sumFrameDurationsMs": total_duration, "expectedDurationMs": expected_total,
            "allFramesDisposal1": all(f["disposal"] == 1 for f in gif_spec),
            "firstFrameFullCanvas": (gif_spec[0]["width"], gif_spec[0]["height"], gif_spec[0]["left"], gif_spec[0]["top"]) == (width, height, 0, 0),
            "transparencyIndex": gif_spec[0]["transparency_index"],
            "loopExtension": parsed["app_extensions"],
            "passed": bool(decode_ok and total_duration == expected_total and loop_ok),
        },
        "styleSequence": meta["styles"],
        "artwork": "Original inline-SVG abstract covers generated in frame-generator.html; no copyrighted album art or network assets.",
    }

    # 6. poster PNG (pristine RGBA frame 0 with the analytic anti-aliased corner mask,
    #    not GIF-quantised)
    if not args.no_poster:
        poster_name = args.poster_name or ("widget-styles-poster-stage.png" if variant == "stage" else "widget-styles-poster.png")
        poster_path = os.path.join(args.out, poster_name)
        f0 = np.asarray(raw_frames[0], dtype=np.uint8)
        poster_rgba = np.dstack([
            f0[:, :, 0], f0[:, :, 1], f0[:, :, 2],
            np.round(coverage * 255.0).astype(np.uint8),
        ])
        Image.fromarray(poster_rgba, mode="RGBA").save(poster_path, optimize=True)
        report["poster"] = {"path": poster_path, "size": [width, height], "bytes": os.path.getsize(poster_path),
                            "note": "frame 0 (Dark · Violet, full RGBA with anti-aliased analytic corner mask, not GIF-quantised)"}

    # 7. optional contact sheet (raw frames, not GIF quantised)
    if args.contact_sheet:
        cs_dir = os.path.dirname(os.path.abspath(args.contact_sheet))
        os.makedirs(cs_dir, exist_ok=True)
        cs = make_contact_sheet(raw_frames, meta, args.contact_sheet)
        report["contactSheet"] = cs

    # 8. optional previews on white / GitHub-dark from GIF-decoded frames
    if args.previews:
        preview_dir = args.preview_dir or args.out
        os.makedirs(preview_dir, exist_ok=True)
        picks = [(0, "Frame 0 — Dark · Violet (default dark)"),
                 (45, "Frame 45 — Light · Coral (light card)"),
                 (225, "Frame 225 — Dark · Velvet Static 58% opacity (custom bg)")]
        picks = [(i, lbl) for i, lbl in picks if i < len(dec_frames)]
        light = make_background_preview(dec_frames, meta, os.path.join(preview_dir, args.preview_prefix + "-light.png"),
                                        (255, 255, 255), (90, 100, 115), picks)
        dark = make_background_preview(dec_frames, meta, os.path.join(preview_dir, args.preview_prefix + "-dark.png"),
                                       (13, 17, 23), (139, 148, 158), picks)
        report["previews"] = {"light": light, "dark": dark}

    report_path = args.report or os.path.join(frames_dir, "validation-report-%s.json" % args.name)
    os.makedirs(os.path.dirname(os.path.abspath(report_path)), exist_ok=True)
    with open(report_path, "w", encoding="utf-8") as fh:
        json.dump(report, fh, indent=2)
    print("[assemble] validated in %.1fs: gifFrames=%d uniqueGroups=%d duration=%dms loop=%s pixelExact=%s mismatchedPx=%d" % (
        time.time() - t4, len(dec_frames), len(groups), total_duration, parsed["loop"], decode_ok, exact_mismatch_px))
    print("[assemble] report -> %s (total %.1fs)" % (report_path, time.time() - t0))
    if not report["validation"]["passed"]:
        sys.exit(1)


if __name__ == "__main__":
    main()
