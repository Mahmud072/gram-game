#!/usr/bin/env python3
"""
Milestone 6 PBR texture & normal-map upgrade pipeline for Amar Gram (0.6.0-m6).
Processes the 5 high-resolution generated photorealistic textures (mud plaster,
woven bamboo bera, weathered rural timber, fertile plowed soil, tropical village grass)
into seamless, AgX-calibrated 512x512 albedos, derives complementary dry/wet soil and
dry-grass variants, sharpens existing brick/tin/mud/concrete/stone/sand albedos, builds
512x512 & 256x256 OpenGL tangent-space Sobel normal maps, and binds the new normal maps
into existing .glb assets that already carry NORMAL + TEXCOORD_0 attributes.
"""

import json
import math
import os
import shutil
import struct
import subprocess
import sys
import tempfile

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
TEX_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "textures")
MOD_DIR = os.path.join(ROOT, "app", "src", "main", "assets", "models")
MAT_MANIFEST = os.path.join(ROOT, "app", "src", "main", "assets", "materials", "materials_manifest.json")
DRAWABLE_DIR = os.path.join(ROOT, "app", "src", "main", "res", "drawable")

RAW_GENERATED = {
    "mud_plaster": os.path.join(DRAWABLE_DIR, "tex_mud_plaster_1797416044971.jpg"),
    "bamboo": os.path.join(DRAWABLE_DIR, "tex_bamboo_weave_1797416046350.jpg"),
    "wood": os.path.join(DRAWABLE_DIR, "tex_rural_wood_1797416046812.jpg"),
    "fertile_soil": os.path.join(DRAWABLE_DIR, "tex_fertile_soil_1797416046937.jpg"),
    "grass": os.path.join(DRAWABLE_DIR, "tex_village_grass_1797416047599.jpg"),
}

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
from generate_starter_assets import generate_sobel_normal  # noqa: E402


def run_convert(args: list[str]) -> None:
    subprocess.run(["convert", *args], check=True)


def make_seamless_organic(src: str, dst: str, size: int, tmp_dir: str, feather_px: int = 44) -> None:
    """Blends a half-rolled copy into the border so large organic surfaces tile with zero seams."""
    half = size // 2
    base = os.path.join(tmp_dir, "org_base.png")
    rolled = os.path.join(tmp_dir, "org_rolled.png")
    mask = os.path.join(tmp_dir, "org_mask.png")
    run_convert([src, "-resize", f"{size}x{size}!", "-strip", base])
    run_convert([base, "-roll", f"+{half}+{half}", rolled])
    # Write a smooth radial/border mask: white inside, black on outer feather_px band
    raw_mask = bytearray(size * size)
    inv_f = 1.0 / max(1, feather_px)
    for y in range(size):
        dy = min(y, size - 1 - y) * inv_f
        ty = 1.0 if dy >= 1.0 else dy * dy * (3.0 - 2.0 * dy)
        row = y * size
        for x in range(size):
            dx = min(x, size - 1 - x) * inv_f
            tx = 1.0 if dx >= 1.0 else dx * dx * (3.0 - 2.0 * dx)
            raw_mask[row + x] = int(tx * ty * 255.0 + 0.5)
    raw_path = os.path.join(tmp_dir, "org_mask.gray")
    with open(raw_path, "wb") as f:
        f.write(raw_mask)
    run_convert(["-size", f"{size}x{size}", "-depth", "8", f"gray:{raw_path}", mask])
    run_convert([rolled, base, mask, "-composite", dst])


def make_seamless_horiz(src: str, dst: str, size: int, tmp_dir: str, feather_px: int = 36) -> None:
    """Seamless horizontal blend (preserves horizontal planks/furrows without ghosting rows)."""
    half = size // 2
    base = os.path.join(tmp_dir, "hz_base.png")
    rolled = os.path.join(tmp_dir, "hz_rolled.png")
    mask = os.path.join(tmp_dir, "hz_mask.png")
    run_convert([src, "-resize", f"{size}x{size}!", "-strip", base])
    run_convert([base, "-roll", f"+{half}+0", rolled])
    raw_mask = bytearray(size * size)
    inv_f = 1.0 / max(1, feather_px)
    for x in range(size):
        dx = min(x, size - 1 - x) * inv_f
        v = int((1.0 if dx >= 1.0 else dx * dx * (3.0 - 2.0 * dx)) * 255.0 + 0.5)
        for y in range(size):
            raw_mask[y * size + x] = v
    raw_path = os.path.join(tmp_dir, "hz_mask.gray")
    with open(raw_path, "wb") as f:
        f.write(raw_mask)
    run_convert(["-size", f"{size}x{size}", "-depth", "8", f"gray:{raw_path}", mask])
    run_convert([rolled, base, mask, "-composite", dst])


def edge_seam_score(img_path: str, size: int = 256) -> tuple[float, float]:
    """Returns mean absolute RGB diff across left-right and top-bottom edges (0..255)."""
    raw = subprocess.check_output(
        ["convert", img_path, "-resize", f"{size}x{size}!", "-depth", "8", "rgb:-"]
    )
    lr = 0
    for y in range(size):
        i0 = (y * size) * 3
        i1 = (y * size + size - 1) * 3
        lr += abs(raw[i0] - raw[i1]) + abs(raw[i0 + 1] - raw[i1 + 1]) + abs(raw[i0 + 2] - raw[i1 + 2])
    tb = 0
    for x in range(size):
        i0 = x * 3
        i1 = ((size - 1) * size + x) * 3
        tb += abs(raw[i0] - raw[i1]) + abs(raw[i0 + 1] - raw[i1 + 1]) + abs(raw[i0 + 2] - raw[i1 + 2])
    denom = size * 3.0
    return lr / denom, tb / denom


def build_normal_from_albedo(albedo_path: str, out_png: str, size: int, strength: float, blur: float, tmp_dir: str) -> None:
    raw_h = os.path.join(tmp_dir, f"h_{os.path.basename(out_png)}.gray")
    args = [albedo_path, "-resize", f"{size}x{size}!", "-colorspace", "Gray", "-auto-level"]
    if blur > 0.0:
        args += ["-gaussian-blur", f"0x{blur:.2f}"]
    args += ["-depth", "8", f"gray:{raw_h}"]
    run_convert(args)
    generate_sobel_normal(raw_h, out_png, size=size, strength=strength)
    # Re-pack stripped RGB PNG for compact APK size while preserving exact valid PNG header
    tmp_opt = os.path.join(tmp_dir, f"opt_{os.path.basename(out_png)}")
    run_convert([out_png, "-strip", "-define", "png:color-type=2", "-define", "png:compression-level=9", tmp_opt])
    shutil.move(tmp_opt, out_png)


def upgrade_textures() -> None:
    os.makedirs(TEX_DIR, exist_ok=True)
    with tempfile.TemporaryDirectory(prefix="ag_m6_tex_") as tmp:
        # 1. Mud plaster wall (512x512 JPG + 512x512 normal)
        if os.path.exists(RAW_GENERATED["mud_plaster"]):
            mp_s = os.path.join(tmp, "mp.png")
            make_seamless_organic(RAW_GENERATED["mud_plaster"], mp_s, 512, tmp, feather_px=48)
            mp_out = os.path.join(TEX_DIR, "tex_mud_plaster_albedo.jpg")
            run_convert([
                mp_s, "-modulate", "104,96,100", "-unsharp", "0x0.8+0.45+0.02",
                "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "86", mp_out,
            ])
            build_normal_from_albedo(mp_out, os.path.join(TEX_DIR, "tex_mud_plaster_normal.png"), 512, 1.35, 0.45, tmp)

        # 2. Woven split-bamboo wall / bera (512x512 PNG + 512x512 normal)
        if os.path.exists(RAW_GENERATED["bamboo"]):
            lr, tb = edge_seam_score(RAW_GENERATED["bamboo"])
            bm_s = os.path.join(tmp, "bm.png")
            if lr > 26.0 or tb > 26.0:
                make_seamless_organic(RAW_GENERATED["bamboo"], bm_s, 512, tmp, feather_px=18)
            else:
                run_convert([RAW_GENERATED["bamboo"], "-resize", "512x512!", "-strip", bm_s])
            bm_out = os.path.join(TEX_DIR, "tex_bamboo_albedo.png")
            run_convert([
                bm_s, "-modulate", "106,96,100", "-unsharp", "0x0.7+0.35+0.02",
                "-strip", "-define", "png:color-type=2", "-define", "png:compression-level=9", bm_out,
            ])
            build_normal_from_albedo(bm_out, os.path.join(TEX_DIR, "tex_bamboo_normal.png"), 512, 1.85, 0.35, tmp)

        # 3. Weathered tropical timber wood planks (512x512 PNG + 512x512 normal)
        if os.path.exists(RAW_GENERATED["wood"]):
            wd_s = os.path.join(tmp, "wd.png")
            make_seamless_horiz(RAW_GENERATED["wood"], wd_s, 512, tmp, feather_px=34)
            wd_out = os.path.join(TEX_DIR, "tex_wood_albedo.png")
            run_convert([
                wd_s, "-modulate", "114,98,100", "-unsharp", "0x0.8+0.45+0.02",
                "-strip", "-define", "png:color-type=2", "-define", "png:compression-level=9", wd_out,
            ])
            build_normal_from_albedo(wd_out, os.path.join(TEX_DIR, "tex_wood_normal.png"), 512, 1.65, 0.35, tmp)

        # 4. Fertile plowed farmland soil (512x512 PNG + 512x512 normal) + wet & dry soil variants
        if os.path.exists(RAW_GENERATED["fertile_soil"]):
            fs_s = os.path.join(tmp, "fs.png")
            make_seamless_horiz(RAW_GENERATED["fertile_soil"], fs_s, 512, tmp, feather_px=38)
            fs_out = os.path.join(TEX_DIR, "tex_furrow_soil_albedo.png")
            run_convert([
                fs_s, "-modulate", "126,102,100", "-gamma", "1.12", "-unsharp", "0x0.8+0.40+0.02",
                "-strip", "-define", "png:color-type=2", "-define", "png:compression-level=9", fs_out,
            ])
            build_normal_from_albedo(fs_out, os.path.join(TEX_DIR, "tex_furrow_soil_normal.png"), 512, 2.05, 0.45, tmp)

            # Derived moist soil & warm dry alluvial soil (rotated+blended so ridges soften into natural loamy earth)
            loam = os.path.join(tmp, "loam.png")
            rot = os.path.join(tmp, "loam_rot.png")
            run_convert([fs_s, "-rotate", "90", "-roll", "+137+211", rot])
            run_convert([fs_s, rot, "-compose", "blend", "-define", "compose:args=45", "-composite", loam])
            loam_s = os.path.join(tmp, "loam_s.png")
            make_seamless_organic(loam, loam_s, 512, tmp, feather_px=48)

            run_convert([
                loam_s, "-modulate", "96,108,100", "-gamma", "1.02",
                "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "86",
                os.path.join(TEX_DIR, "tex_wet_soil_albedo.jpg"),
            ])
            run_convert([
                loam_s, "-modulate", "148,88,102", "-gamma", "1.24",
                "-fill", "#8E7358", "-colorize", "16%",
                "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "86",
                os.path.join(TEX_DIR, "tex_dry_soil_albedo.jpg"),
            ])
            build_normal_from_albedo(
                os.path.join(TEX_DIR, "tex_dry_soil_albedo.jpg"),
                os.path.join(TEX_DIR, "tex_dry_soil_normal.png"),
                256, 1.45, 0.40, tmp,
            )

        # 5. Lush tropical village grass (512x512 JPG lifted for AgX + 512x512 normal) + dry grass
        if os.path.exists(RAW_GENERATED["grass"]):
            gr_s = os.path.join(tmp, "gr.png")
            make_seamless_organic(RAW_GENERATED["grass"], gr_s, 512, tmp, feather_px=52)
            gr_out = os.path.join(TEX_DIR, "tex_grass_albedo.jpg")
            run_convert([
                gr_s, "-modulate", "124,94,101", "-gamma", "1.14", "-unsharp", "0x0.7+0.35+0.02",
                "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "86", gr_out,
            ])
            build_normal_from_albedo(gr_out, os.path.join(TEX_DIR, "tex_grass_normal.png"), 512, 1.35, 0.45, tmp)
            run_convert([
                gr_s, "-modulate", "128,74,90", "-gamma", "1.18",
                "-fill", "#A89858", "-colorize", "18%",
                "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "86",
                os.path.join(TEX_DIR, "tex_grass_dry_albedo.jpg"),
            ])

        # 6. Upgrade normal maps & subtle micro-contrast on existing brick/tin/mud/concrete/stone/sand/bark
        existing_normals = [
            ("tex_brick_albedo.jpg", "tex_brick_normal.png", 512, 1.85, 0.40, True),
            ("tex_tin_albedo.jpg", "tex_tin_normal.png", 512, 1.75, 0.45, True),
            ("tex_mud_albedo.jpg", "tex_mud_normal.png", 512, 1.45, 0.45, True),
            ("tex_concrete_albedo.jpg", "tex_concrete_normal.png", 256, 1.15, 0.45, False),
            ("tex_stone_albedo.jpg", "tex_stone_normal.png", 256, 1.65, 0.40, False),
            ("tex_sand_albedo.jpg", "tex_sand_normal.png", 256, 0.85, 0.50, False),
            ("tex_bark_albedo.png", "tex_bark_normal.png", 256, 1.60, 0.40, False),
        ]
        for alb_name, nrm_name, sz, strength, blur, sharpen in existing_normals:
            alb_path = os.path.join(TEX_DIR, alb_name)
            if not os.path.exists(alb_path):
                continue
            if sharpen and alb_name.endswith(".jpg"):
                tmp_sh = os.path.join(tmp, f"sh_{alb_name}")
                run_convert([
                    alb_path, "-unsharp", "0x0.7+0.30+0.02",
                    "-strip", "-interlace", "None", "-sampling-factor", "4:2:0", "-quality", "87", tmp_sh,
                ])
                shutil.move(tmp_sh, alb_path)
            build_normal_from_albedo(alb_path, os.path.join(TEX_DIR, nrm_name), sz, strength, blur, tmp)


# Albedo -> (normal_filename, normal_scale) for patching existing GLB materials
NORMAL_BINDINGS = {
    "tex_mud_plaster_albedo.jpg": ("tex_mud_plaster_normal.png", 0.58),
    "tex_bamboo_albedo.png": ("tex_bamboo_normal.png", 0.65),
    "tex_wood_albedo.png": ("tex_wood_normal.png", 0.62),
    "tex_brick_albedo.jpg": ("tex_brick_normal.png", 0.72),
    "tex_tin_albedo.jpg": ("tex_tin_normal.png", 0.68),
    "tex_mud_albedo.jpg": ("tex_mud_normal.png", 0.55),
    "tex_furrow_soil_albedo.png": ("tex_furrow_soil_normal.png", 0.78),
    "tex_dry_soil_albedo.jpg": ("tex_dry_soil_normal.png", 0.50),
    "tex_grass_albedo.jpg": ("tex_grass_normal.png", 0.48),
    "tex_concrete_albedo.jpg": ("tex_concrete_normal.png", 0.40),
    "tex_stone_albedo.jpg": ("tex_stone_normal.png", 0.62),
    "tex_sand_albedo.jpg": ("tex_sand_normal.png", 0.35),
    "tex_bark_albedo.png": ("tex_bark_normal.png", 0.65),
}


def patch_glb_normal_maps() -> int:
    """Binds newly generated normal maps into existing GLBs whenever meshes carry NORMAL + TEXCOORD_0."""
    patched_files = 0
    for root_dir, _, files in os.walk(MOD_DIR):
        for fname in sorted(files):
            if not fname.endswith(".glb"):
                continue
            path = os.path.join(root_dir, fname)
            if "/characters/" in path:
                continue  # Characters are fully rebuilt by generate_milestone6_characters.py
            with open(path, "rb") as f:
                data = f.read()
            if len(data) < 20:
                continue
            magic, ver, total_len, json_len, json_type = struct.unpack_from("<IIIII", data, 0)
            if magic != 0x46546C67 or ver != 2 or json_type != 0x4E4F534A:
                continue
            json_bytes = data[20 : 20 + json_len]
            rest = data[20 + json_len :]
            gltf = json.loads(json_bytes.decode("utf-8"))
            images = gltf.get("images") or []
            textures = gltf.get("textures") or []
            materials = gltf.get("materials") or []
            meshes = gltf.get("meshes") or []
            if not materials or not textures or not images:
                continue

            # Determine which materials are safe for normal mapping (all referencing primitives have NORMAL & TEXCOORD_0)
            mat_safe: dict[int, bool] = {}
            for mesh in meshes:
                for prim in mesh.get("primitives", []):
                    mi = prim.get("material")
                    if mi is None:
                        continue
                    attrs = prim.get("attributes", {})
                    ok = ("NORMAL" in attrs) and ("TEXCOORD_0" in attrs)
                    mat_safe[mi] = mat_safe.get(mi, True) and ok

            uri_to_tex_idx: dict[str, int] = {}
            for ti, tex in enumerate(textures):
                src_i = tex.get("source")
                if src_i is not None and 0 <= src_i < len(images):
                    u = images[src_i].get("uri")
                    if u:
                        uri_to_tex_idx[u] = ti

            changed = False
            for mi, mat in enumerate(materials):
                if not mat_safe.get(mi, False):
                    continue
                if "normalTexture" in mat:
                    continue
                pbr = mat.get("pbrMetallicRoughness") or {}
                bct = pbr.get("baseColorTexture")
                if not bct:
                    continue
                ti = bct.get("index")
                if ti is None or not (0 <= ti < len(textures)):
                    continue
                src_i = textures[ti].get("source")
                if src_i is None or not (0 <= src_i < len(images)):
                    continue
                uri = images[src_i].get("uri", "")
                binding = NORMAL_BINDINGS.get(uri)
                if not binding:
                    continue
                nrm_uri, scale = binding
                if not os.path.exists(os.path.join(TEX_DIR, nrm_uri)):
                    continue
                nrm_ti = uri_to_tex_idx.get(nrm_uri)
                if nrm_ti is None:
                    new_img_i = len(images)
                    images.append({"uri": nrm_uri, "mimeType": "image/png"})
                    nrm_ti = len(textures)
                    sampler = textures[ti].get("sampler", 0)
                    textures.append({"sampler": sampler, "source": new_img_i})
                    uri_to_tex_idx[nrm_uri] = nrm_ti
                mat["normalTexture"] = {"index": nrm_ti, "scale": scale}
                changed = True

            if changed:
                gltf["images"] = images
                gltf["textures"] = textures
                new_json = json.dumps(gltf, separators=(",", ":")).encode("utf-8")
                while len(new_json) % 4 != 0:
                    new_json += b" "
                new_total = 20 + len(new_json) + len(rest)
                out = struct.pack("<IIIII", 0x46546C67, 2, new_total, len(new_json), 0x4E4F534A) + new_json + rest
                with open(path, "wb") as f:
                    f.write(out)
                patched_files += 1
    return patched_files


def update_manifest() -> None:
    if not os.path.exists(MAT_MANIFEST):
        return
    with open(MAT_MANIFEST, "r", encoding="utf-8") as f:
        data = json.load(f)
    data["schemaVersion"] = 2
    data["note"] = (
        "Milestone 6 PBR material calibration for Amar Gram. Combines seamless photo-realistic "
        "generated albedos (mud plaster, woven bamboo bera, weathered wood, fertile soil, tropical grass) "
        "with 512x512/256x256 OpenGL tangent-space Sobel normal maps and AgX + sky-IBL roughness calibration."
    )
    upgraded_sources = {
        "mud_plaster": "generated_photo_pbr_m6",
        "bamboo": "generated_photo_pbr_m6",
        "wood": "generated_photo_pbr_m6",
        "furrow_soil": "generated_photo_pbr_m6",
        "grass_ground": "generated_photo_pbr_m6",
        "grass_dry": "derived_photo_pbr_m6",
        "wet_soil": "derived_photo_pbr_m6",
        "dry_soil": "derived_photo_pbr_m6",
    }
    for m in data.get("materials", []):
        mid = m.get("id")
        if mid in upgraded_sources:
            m["source"] = upgraded_sources[mid]
        alb = m.get("albedo")
        if alb:
            fname = os.path.basename(alb)
            if fname in NORMAL_BINDINGS:
                m["normal"] = f"textures/{NORMAL_BINDINGS[fname][0]}"
    with open(MAT_MANIFEST, "w", encoding="utf-8") as f:
        json.dump(data, f, indent=2)
        f.write("\n")


def main() -> None:
    upgrade_textures()
    patched = patch_glb_normal_maps()
    update_manifest()
    total_bytes = sum(
        os.path.getsize(os.path.join(TEX_DIR, f))
        for f in os.listdir(TEX_DIR)
        if os.path.isfile(os.path.join(TEX_DIR, f))
    )
    count = len([f for f in os.listdir(TEX_DIR) if os.path.isfile(os.path.join(TEX_DIR, f))])
    print(f"M6_TEXTURES_OK files={count} total_kb={total_bytes // 1024} patched_glbs={patched}")


if __name__ == "__main__":
    main()
