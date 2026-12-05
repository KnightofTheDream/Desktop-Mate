import io
import time

import numpy as np
import pygame
from PIL import Image
from pygltflib import GLTF2

COMPONENT_DTYPES = {
    5120: np.int8,
    5121: np.uint8,
    5122: np.int16,
    5123: np.uint16,
    5125: np.uint32,
    5126: np.float32,
}
COMPONENT_ITEMSIZE = {
    5120: 1, 5121: 1, 5122: 2, 5123: 2, 5125: 4, 5126: 4,
}
COMPONENT_COUNTS = {"SCALAR": 1, "VEC2": 2, "VEC3": 3, "VEC4": 4, "MAT4": 16}


def _open_gltf(path):
    data = open(path, "rb").read()
    gltf = GLTF2.load_from_bytes(data)
    gltf._path = path
    return gltf


def _accessor_data(gltf, index):
    acc = gltf.accessors[index]
    bv = gltf.bufferViews[acc.bufferView]
    blob = gltf.binary_blob()
    ncomp = COMPONENT_COUNTS[acc.type]
    dtype = COMPONENT_DTYPES[acc.componentType]
    elem_size = ncomp * COMPONENT_ITEMSIZE[acc.componentType]
    base = bv.byteOffset + acc.byteOffset
    if not bv.byteStride or bv.byteStride == elem_size:
        arr = np.frombuffer(blob, dtype=dtype, count=acc.count * ncomp, offset=base)
        return arr.reshape(acc.count, ncomp)
    rows = np.frombuffer(
        blob, dtype=np.uint8, count=acc.count * bv.byteStride, offset=base
    ).reshape(acc.count, bv.byteStride)
    return rows[:, :elem_size].copy().view(dtype).reshape(acc.count, ncomp)


def _local_matrix(node):
    if node.matrix is not None and len(node.matrix) == 16:
        return np.array(node.matrix, dtype=np.float64).reshape(4, 4).T
    t = np.eye(4)
    if node.translation:
        t[:3, 3] = node.translation
    r = np.eye(4)
    if node.rotation:
        x, y, z, w = node.rotation
        r[:3, :3] = np.array(
            [
                [1 - 2 * (y * y + z * z), 2 * (x * y - z * w), 2 * (x * z + y * w)],
                [2 * (x * y + z * w), 1 - 2 * (x * x + z * z), 2 * (y * z - x * w)],
                [2 * (x * z - y * w), 2 * (y * z + x * w), 1 - 2 * (x * x + y * y)],
            ]
        )
    s = np.eye(4)
    if node.scale:
        s[0, 0], s[1, 1], s[2, 2] = node.scale
    return t @ r @ s


def _global_matrices(gltf, local_overrides=None):
    matrices = {}
    scene = gltf.scenes[gltf.scene] if gltf.scene is not None else gltf.scenes[0]

    def walk(node_index, parent):
        local = _local_matrix(gltf.nodes[node_index])
        if local_overrides and node_index in local_overrides:
            local = local_overrides[node_index]
        m = parent @ local
        matrices[node_index] = m
        for child in gltf.nodes[node_index].children:
            walk(child, m)

    for root in scene.nodes:
        walk(root, np.eye(4))
    return matrices


def _load_images(gltf):
    images = []
    for image in gltf.images:
        try:
            if image.bufferView is not None:
                bv = gltf.bufferViews[image.bufferView]
                blob = gltf.binary_blob()
                data = blob[bv.byteOffset : bv.byteOffset + bv.byteLength]
                images.append(np.asarray(Image.open(io.BytesIO(data)).convert("RGBA")))
            elif image.uri and not image.uri.startswith("data:"):
                images.append(np.asarray(Image.open(image.uri).convert("RGBA")))
            else:
                images.append(None)
        except Exception:
            images.append(None)
    return images


def humanoid_mapping(gltf):
    vrm_ext = (gltf.extensions or {}).get("VRM")
    mapping = {}
    if vrm_ext:
        for entry in vrm_ext.get("humanoid", {}).get("humanBones", []):
            bone = entry.get("bone")
            node = entry.get("node")
            if bone and node is not None:
                mapping[bone] = node
    return mapping or None


def _material_texture_index(gltf, material):
    if material is None or material.pbrMetallicRoughness is None:
        return None
    pbr = material.pbrMetallicRoughness
    if pbr.baseColorTexture is None:
        return None
    tex = gltf.textures[pbr.baseColorTexture.index]
    return tex.source if tex.source is not None else 0


def _material_base_color(gltf, material):
    alpha = 1.0
    if material is None or material.pbrMetallicRoughness is None:
        return np.array([200.0, 200.0, 200.0]), alpha
    factor = material.pbrMetallicRoughness.baseColorFactor
    if not factor:
        return np.array([200.0, 200.0, 200.0]), alpha
    if len(factor) == 4:
        alpha = float(factor[3])
    return np.array([factor[0], factor[1], factor[2]]) * 255.0, alpha


def extract_vrm_mesh(path, local_overrides=None):
    gltf = _open_gltf(path)
    global_mats = _global_matrices(gltf, local_overrides)
    images = _load_images(gltf)
    textures = []
    for tex in gltf.textures:
        src = tex.source if tex.source is not None else 0
        textures.append(images[src] if src < len(images) else None)

    skin_ibms = {}
    for si, skin in enumerate(gltf.skins):
        if skin.inverseBindMatrices is not None:
            raw = _accessor_data(gltf, skin.inverseBindMatrices)
            skin_ibms[si] = raw.reshape(-1, 4, 4).transpose(0, 2, 1).astype(np.float64)

    all_pos = []
    all_tris = []
    all_base = []
    all_decal = []
    all_mask = []
    all_tex = []
    all_uv = []
    vertex_offset = 0

    for node_index, node in enumerate(gltf.nodes):
        if node.mesh is None:
            continue
        mesh = gltf.meshes[node.mesh]
        joint_mats = None
        if node.skin is not None and node.skin in skin_ibms:
            skin = gltf.skins[node.skin]
            skin_ibm = skin_ibms[node.skin]
            if len(skin.joints) == len(skin_ibm):
                joint_mats = np.stack([global_mats[j] for j in skin.joints]) @ skin_ibm
        for prim in mesh.primitives:
            attrs = prim.attributes
            pos = _accessor_data(gltf, attrs.POSITION).astype(np.float64)
            if joint_mats is not None and attrs.JOINTS_0 is not None:
                jidx = _accessor_data(gltf, attrs.JOINTS_0).astype(np.int64)
                weights = _accessor_data(gltf, attrs.WEIGHTS_0).astype(np.float64)
                wsum = weights.sum(axis=1, keepdims=True)
                wsum[wsum == 0] = 1.0
                weights /= wsum
                pos_h = np.hstack([pos, np.ones((len(pos), 1))])
                skinned = np.zeros_like(pos)
                for j in range(4):
                    wj = weights[:, j]
                    active = wj > 0
                    if not active.any():
                        continue
                    sel = jidx[active][:, j]
                    world = np.einsum("pij,pj->pi", joint_mats[sel], pos_h[active])[:, :3]
                    skinned[active] = world * wj[active, None]
                pos = skinned
            else:
                pos = np.einsum("ij,pj->pi", global_mats[node_index], pos)

            indices = _accessor_data(gltf, prim.indices).astype(np.int64).ravel()
            tris = indices.reshape(-1, 3) + vertex_offset
            local_tris = tris - vertex_offset

            material = gltf.materials[prim.material] if prim.material is not None else None
            mode = getattr(material, "alphaMode", "OPAQUE") if material else "OPAQUE"
            base, base_a = _material_base_color(gltf, material)
            if material is not None and material.pbrMetallicRoughness is not None:
                pbr = material.pbrMetallicRoughness
                if pbr.baseColorTexture is not None:
                    tex = gltf.textures[pbr.baseColorTexture.index]
                    src = tex.source if tex.source is not None else 0
                    img = textures[src] if src < len(textures) else None
                else:
                    img = None
            else:
                img = None

            if img is not None and attrs.TEXCOORD_0 is not None:
                uvs = _accessor_data(gltf, attrs.TEXCOORD_0).astype(np.float64)
                tid = next(i for i, t in enumerate(textures) if t is img)
                all_tex.append(np.full(len(tris), tid, dtype=np.int64))
                all_uv.append(uvs[local_tris])
            else:
                all_tex.append(np.full(len(tris), -1, dtype=np.int64))
                all_uv.append(np.zeros((len(tris), 3, 2)))

            all_pos.append(pos)
            all_tris.append(tris)
            all_base.append(np.tile(base * base_a, (len(tris), 1)))
            all_decal.append(np.full(len(tris), mode == "BLEND", dtype=bool))
            all_mask.append(np.full(len(tris), mode == "MASK", dtype=bool))
            vertex_offset += len(pos)

    return (
        np.vstack(all_pos),
        np.vstack(all_tris),
        np.vstack(all_base),
        np.concatenate(all_decal),
        np.concatenate(all_mask),
        np.concatenate(all_tex),
        np.concatenate(all_uv),
        textures,
    )


def render_sprite(
    positions, triangles, tri_base, tri_decal, tri_mask, tri_tex, tri_uv,
    textures, size=256, padding=6, frame=None,
):
    v0 = positions[triangles[:, 0]]
    v1 = positions[triangles[:, 1]]
    v2 = positions[triangles[:, 2]]
    normals = np.cross(v1 - v0, v2 - v0)
    lengths = np.linalg.norm(normals, axis=1)
    lengths[lengths == 0] = 1.0
    normals /= lengths[:, None]

    ss = 2
    canvas = size * ss
    if frame is not None:
        x0f, x1f, y0f, y1f = frame
        mn = np.array([x0f, y0f, positions[:, 2].min()])
        mx = np.array([x1f, y1f, positions[:, 2].max()])
    else:
        mn = positions.min(axis=0)
        mx = positions.max(axis=0)
    span = max(mx[0] - mn[0], mx[1] - mn[1]) or 1.0
    scale = (size - 2 * padding) / span
    cx = (mn[0] + mx[0]) / 2
    cy = (mn[1] + mx[1]) / 2

    n = len(triangles)
    pts = np.zeros((n, 3, 2))
    zs = np.zeros((n, 3))
    for k in range(3):
        p = positions[triangles[:, k]]
        pts[:, k, 0] = ((p[:, 0] - cx) * scale + size / 2) * ss
        pts[:, k, 1] = (size / 2 - (p[:, 1] - cy) * scale) * ss
        zs[:, k] = p[:, 2]

    light = np.array([0.2, 0.3, -0.9])
    light /= np.linalg.norm(light)
    facing = np.clip(normals @ light, 0.0, 1.0)
    shade = 0.65 + 0.35 * facing
    shade[tri_decal] = 1.0

    solid_ids = np.nonzero(~tri_decal)[0]
    decal_ids = np.nonzero(tri_decal)[0]
    zbuf = np.full((canvas, canvas), np.inf)
    color_buf = np.zeros((canvas, canvas, 4), dtype=np.uint8)

    xs0 = np.clip(np.floor(pts[:, :, 0].min(axis=1)).astype(np.int64), 0, canvas - 1)
    xs1 = np.clip(np.ceil(pts[:, :, 0].max(axis=1)).astype(np.int64), 0, canvas - 1)
    ys0 = np.clip(np.floor(pts[:, :, 1].min(axis=1)).astype(np.int64), 0, canvas - 1)
    ys1 = np.clip(np.ceil(pts[:, :, 1].max(axis=1)).astype(np.int64), 0, canvas - 1)

    def fill(ids, decal_pass):
        for i in ids:
            x0, y0 = pts[i, 0]
            x1, y1 = pts[i, 1]
            x2, y2 = pts[i, 2]
            area = (y1 - y2) * (x0 - x2) + (x2 - x0) * (y0 - y2)
            if abs(area) < 1e-9:
                continue
            xa, xb = xs0[i], xs1[i] + 1
            ya, yb = ys0[i], ys1[i] + 1
            if xb - xa < 1 or yb - ya < 1:
                continue
            gx, gy = np.meshgrid(
                np.arange(xa, xb, dtype=np.float64) + 0.5,
                np.arange(ya, yb, dtype=np.float64) + 0.5,
            )
            w0 = ((y1 - y2) * (gx - x2) + (x2 - x0) * (gy - y2)) / area
            w1 = ((y2 - y0) * (gx - x2) + (x0 - x2) * (gy - y2)) / area
            w2 = 1.0 - w0 - w1
            inside = (w0 >= 0) & (w1 >= 0) & (w2 >= 0)
            if not inside.any():
                continue
            z = w0 * zs[i, 0] + w1 * zs[i, 1] + w2 * zs[i, 2]
            sub_z = zbuf[ya:yb, xa:xb]
            sub_c = color_buf[ya:yb, xa:xb]
            if decal_pass:
                closer = inside
            else:
                closer = inside & (z < sub_z)
            if not closer.any():
                continue
            tid = tri_tex[i]
            if tid >= 0:
                img = textures[tid]
                ih, iw = img.shape[:2]
                uv = (
                    w0[..., None] * tri_uv[i, 0]
                    + w1[..., None] * tri_uv[i, 1]
                    + w2[..., None] * tri_uv[i, 2]
                )
                px = np.clip((uv[..., 0] * iw).astype(np.int64), 0, iw - 1)
                py = np.clip((uv[..., 1] * ih).astype(np.int64), 0, ih - 1)
                texel = img[py, px].astype(np.float64)
                rgb = texel[..., :3] * shade[i]
                a = texel[..., 3] / 255.0
                if decal_pass:
                    write = closer & (a > 0.03)
                elif tri_mask[i]:
                    write = closer & (a >= 0.5)
                else:
                    write = closer
                if not write.any():
                    continue
                if decal_pass:
                    prev = sub_c[write, :3].astype(np.float64)
                    aw = a[write][:, None]
                    blended = rgb[write] * aw + prev * (1.0 - aw)
                    sub_c[write, :3] = np.clip(blended, 0, 255).astype(np.uint8)
                    sub_c[write, 3] = 255
                else:
                    sub_c[write, 0] = np.clip(rgb[..., 0][write], 0, 255).astype(np.uint8)
                    sub_c[write, 1] = np.clip(rgb[..., 1][write], 0, 255).astype(np.uint8)
                    sub_c[write, 2] = np.clip(rgb[..., 2][write], 0, 255).astype(np.uint8)
                    sub_c[write, 3] = 255
                    sub_z[write] = z[write]
            else:
                col = np.clip(tri_base[i] * shade[i], 0, 255).astype(np.uint8)
                sub_c[closer, 0] = col[0]
                sub_c[closer, 1] = col[1]
                sub_c[closer, 2] = col[2]
                sub_c[closer, 3] = 255
                if not decal_pass:
                    sub_z[closer] = z[closer]

    fill(solid_ids, decal_pass=False)
    fill(decal_ids, decal_pass=True)

    data = color_buf.tobytes()
    surface = pygame.image.frombuffer(data, (canvas, canvas), "RGBA")
    return pygame.transform.smoothscale(surface, (size, size))


def _bust_frame(gltf, local_overrides, positions):
    mapping = humanoid_mapping(gltf)
    if not mapping or "hips" not in mapping or "head" not in mapping:
        return None
    gm = _global_matrices(gltf, local_overrides)
    hips = gm[mapping["hips"]][1, 3]
    top = float(positions[:, 1].max())
    ymin = hips - 0.25 * (top - hips)
    sel = positions[:, 1] >= ymin
    xs = positions[sel, 0]
    return (float(xs.min() - 0.02), float(xs.max() + 0.02), float(ymin), top + 0.02)


def load_vrm_sprite(path, size=184, local_overrides=None, bust=False):
    started = time.time()
    gltf = None
    if bust:
        gltf = _open_gltf(path)
    positions, triangles, tri_base, tri_decal, tri_mask, tri_tex, tri_uv, textures = (
        extract_vrm_mesh(path, local_overrides)
    )
    frame = None
    if bust:
        try:
            frame = _bust_frame(gltf, local_overrides, positions)
        except Exception:
            frame = None
    sprite = render_sprite(
        positions, triangles, tri_base, tri_decal, tri_mask, tri_tex, tri_uv,
        textures, size=size, frame=frame,
    )
    return sprite, time.time() - started, len(triangles)
