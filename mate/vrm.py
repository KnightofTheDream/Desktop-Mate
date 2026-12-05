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


def _global_matrices(gltf):
    matrices = {}
    scene = gltf.scenes[gltf.scene] if gltf.scene is not None else gltf.scenes[0]

    def walk(node_index, parent):
        m = parent @ _local_matrix(gltf.nodes[node_index])
        matrices[node_index] = m
        for child in gltf.nodes[node_index].children:
            walk(child, m)

    for root in scene.nodes:
        walk(root, np.eye(4))
    return matrices


def _load_textures(gltf):
    textures = {}
    for i, image in enumerate(gltf.images):
        try:
            if image.bufferView is not None:
                bv = gltf.bufferViews[image.bufferView]
                blob = gltf.binary_blob()
                data = blob[bv.byteOffset : bv.byteOffset + bv.byteLength]
                textures[i] = np.asarray(Image.open(io.BytesIO(data)).convert("RGBA"))
            elif image.uri and not image.uri.startswith("data:"):
                textures[i] = np.asarray(Image.open(image.uri).convert("RGBA"))
        except Exception:
            continue
    return textures


def _material_texture(gltf, textures, material):
    if material is None or material.pbrMetallicRoughness is None:
        return None
    pbr = material.pbrMetallicRoughness
    if pbr.baseColorTexture is None or not textures:
        return None
    tex = gltf.textures[pbr.baseColorTexture.index]
    source = tex.source if tex.source is not None else 0
    return textures.get(source)


def _material_base_color(gltf, material):
    if material is None or material.pbrMetallicRoughness is None:
        return np.array([200, 200, 200], dtype=np.float64)
    factor = material.pbrMetallicRoughness.baseColorFactor
    if not factor:
        return np.array([200, 200, 200], dtype=np.float64)
    return np.array([factor[0], factor[1], factor[2]]) * 255.0


def _sample_uv(image, u, v):
    h, w = image.shape[:2]
    x = int(np.clip(u * w, 0, w - 1))
    y = int(np.clip((1.0 - v) * h, 0, h - 1))
    px = image[y, x]
    return px[:3].astype(np.float64)


def extract_vrm_mesh(path):
    gltf = _open_gltf(path)
    global_mats = _global_matrices(gltf)
    textures = _load_textures(gltf)
    has_skins = bool(gltf.skins)
    ibms = None
    if has_skins and gltf.skins[0].inverseBindMatrices is not None:
        raw = _accessor_data(gltf, gltf.skins[0].inverseBindMatrices)
        ibms = raw.reshape(-1, 4, 4).transpose(0, 2, 1).astype(np.float64)

    all_pos = []
    all_tris = []
    all_colors = []
    vertex_offset = 0

    for node_index, node in enumerate(gltf.nodes):
        if node.mesh is None:
            continue
        mesh = gltf.meshes[node.mesh]
        joint_mats = None
        if has_skins and node.skin is not None:
            joints = gltf.skins[node.skin].joints
            if ibms is not None and len(joints) == len(ibms):
                joint_mats = np.stack([global_mats[j] for j in joints]) @ ibms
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
                    local = np.einsum("pij,pj->pi", ibms[sel], pos_h[active])[:, :3]
                    world = np.einsum(
                        "pij,pj->pi",
                        joint_mats[sel],
                        np.hstack([local, np.ones((len(local), 1))]),
                    )[:, :3]
                    skinned[active] = world * wj[active, None]
                pos = skinned
            else:
                pos = np.einsum("ij,pj->pi", global_mats[node_index], pos)

            indices = _accessor_data(gltf, prim.indices).astype(np.int64).ravel()
            tris = indices.reshape(-1, 3) + vertex_offset

            material = gltf.materials[prim.material] if prim.material is not None else None
            tex = _material_texture(gltf, textures, material)
            base = _material_base_color(gltf, material)
            if tex is not None and attrs.TEXCOORD_0 is not None:
                uvs = _accessor_data(gltf, attrs.TEXCOORD_0).astype(np.float64)
                centroid_uv = uvs[tris - vertex_offset].mean(axis=1)
                tri_colors = np.zeros((len(tris), 3), dtype=np.float64)
                for t in range(len(tris)):
                    tri_colors[t] = _sample_uv(tex, centroid_uv[t][0], centroid_uv[t][1])
                dark = tri_colors.sum(axis=1) < 6
                tri_colors[dark] = base
            else:
                tri_colors = np.tile(base, (len(tris), 1))

            all_pos.append(pos)
            all_tris.append(tris)
            all_colors.append(tri_colors)
            vertex_offset += len(pos)

    positions = np.vstack(all_pos)
    triangles = np.vstack(all_tris)
    tri_colors = np.vstack(all_colors)
    return positions, triangles, tri_colors


def render_sprite(positions, triangles, tri_colors, size=256, padding=6):
    v0 = positions[triangles[:, 0]]
    v1 = positions[triangles[:, 1]]
    v2 = positions[triangles[:, 2]]
    normals = np.cross(v1 - v0, v2 - v0)
    lengths = np.linalg.norm(normals, axis=1)
    lengths[lengths == 0] = 1.0
    normals /= lengths[:, None]

    mn = positions.min(axis=0)
    mx = positions.max(axis=0)
    span = max(mx[0] - mn[0], mx[1] - mn[1]) or 1.0
    scale = (size - 2 * padding) / span
    cx = (mn[0] + mx[0]) / 2
    cy = (mn[1] + mx[1]) / 2

    n = len(triangles)
    pts = np.zeros((n, 3, 2))
    for k in range(3):
        p = positions[triangles[:, k]]
        pts[:, k, 0] = (p[:, 0] - cx) * scale + size / 2
        pts[:, k, 1] = size / 2 - (p[:, 1] - cy) * scale

    depth = (v0[:, 2] + v1[:, 2] + v2[:, 2]) / 3
    order = np.argsort(depth)[::-1]

    light = np.array([0.25, 0.35, -0.9])
    light /= np.linalg.norm(light)
    facing = np.clip(normals @ light, 0.0, 1.0)
    shade = 0.55 + 0.45 * facing
    final = np.clip(tri_colors * shade[:, None], 0, 255).astype(np.uint8)

    ss = 2
    surface = pygame.Surface((size * ss, size * ss), pygame.SRCALPHA)
    for i in order:
        tri = pts[i] * ss
        width = tri[:, 0].max() - tri[:, 0].min()
        height = tri[:, 1].max() - tri[:, 1].min()
        if width < 0.4 and height < 0.4:
            continue
        color = (int(final[i][0]), int(final[i][1]), int(final[i][2]))
        pygame.draw.polygon(surface, color, [tuple(p) for p in tri])
    return pygame.transform.smoothscale(surface, (size, size))


def load_vrm_sprite(path, size=184):
    started = time.time()
    positions, triangles, tri_colors = extract_vrm_mesh(path)
    sprite = render_sprite(positions, triangles, tri_colors, size=size)
    return sprite, time.time() - started, len(triangles)
