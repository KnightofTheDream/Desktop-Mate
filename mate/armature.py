import time

import numpy as np
import pygame

from mate.vrm import _global_matrices, _local_matrix, _open_gltf

TORSO_COLOR = (59, 130, 246)
ARM_COLOR = (96, 165, 250)
LEG_COLOR = (37, 99, 235)
HEAD_COLOR = (147, 197, 253)
PIECE_OUTLINE = (30, 58, 138)

CHAIN_TORSO = ["hips", "spine", "chest", "neck"]
ARM_CHAINS = [
    ["leftShoulder", "leftUpperArm", "leftLowerArm", "leftHand"],
    ["rightShoulder", "rightUpperArm", "rightLowerArm", "rightHand"],
]
LEG_CHAINS = [
    ["hips", "leftUpperLeg", "leftLowerLeg", "leftFoot", "leftToes"],
    ["hips", "rightUpperLeg", "rightLowerLeg", "rightFoot", "rightToes"],
]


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


def arm_pose_overrides(gltf, angle_deg=55.0):
    mapping = humanoid_mapping(gltf)
    if not mapping or "hips" not in mapping:
        return None
    parents = {}
    scene = gltf.scenes[gltf.scene] if gltf.scene is not None else gltf.scenes[0]

    def walk(node_index, parent):
        parents[node_index] = parent
        for child in gltf.nodes[node_index].children:
            walk(child, node_index)

    for root in scene.nodes:
        walk(root, None)
    gm = _global_matrices(gltf)
    overrides = {}
    for side in ("left", "right"):
        upper = mapping.get(f"{side}UpperArm")
        lower = mapping.get(f"{side}LowerArm")
        if upper is None or lower is None or upper not in gm or lower not in gm:
            continue
        if parents.get(upper) is None:
            continue
        s = gm[upper][:3, 3]
        e = gm[lower][:3, 3]
        d = e - s
        if abs(d[0]) < 1e-6 and abs(d[1]) < 1e-6:
            continue
        delta = -np.sign(d[0]) * np.radians(angle_deg)
        c, sn = np.cos(delta), np.sin(delta)
        rz = np.array(
            [[c, -sn, 0.0, 0.0], [sn, c, 0.0, 0.0], [0.0, 0.0, 1.0, 0.0], [0.0, 0.0, 0.0, 1.0]]
        )
        t = np.eye(4)
        t[:3, 3] = s
        ti = np.eye(4)
        ti[:3, 3] = -s
        g_new = t @ rz @ ti @ gm[upper]
        overrides[upper] = np.linalg.inv(gm[parents[upper]]) @ g_new
    return overrides or None


def extract_humanoid_bones(path):
    gltf = _open_gltf(path)
    vrm_ext = (gltf.extensions or {}).get("VRM")
    mapping = {}
    if vrm_ext:
        for entry in vrm_ext.get("humanoid", {}).get("humanBones", []):
            bone = entry.get("bone")
            node = entry.get("node")
            if bone and node is not None:
                mapping[bone] = node
    if not mapping:
        return None
    matrices = _global_matrices(gltf)
    bones = {}
    for bone, node in mapping.items():
        if node in matrices:
            m = matrices[node]
            bones[bone] = (m[0, 3], m[1, 3], m[2, 3])
    return bones if "hips" in bones else None


def _to_screen(bones, size, padding):
    pts = {k: np.array(v[:2], dtype=np.float64) for k, v in bones.items()}
    all_pts = np.array(list(pts.values()))
    mn = all_pts.min(axis=0)
    mx = all_pts.max(axis=0)
    span = max(mx[0] - mn[0], mx[1] - mn[1]) or 1.0
    scale = (size - 2 * padding) / span
    cx = (mn[0] + mx[0]) / 2
    cy = (mn[1] + mx[1]) / 2

    def proj(name):
        if name not in pts:
            return None
        p = pts[name]
        return (
            (p[0] - cx) * scale + size / 2,
            size / 2 - (p[1] - cy) * scale,
        )

    return proj


def _segment(surface, a, b, width, color):
    pygame.draw.line(surface, color, a, b, max(2, int(width)))
    r = max(1, int(width / 2))
    pygame.draw.circle(surface, color, (int(a[0]), int(a[1])), r)
    pygame.draw.circle(surface, color, (int(b[0]), int(b[1])), r)


def render_mannequin(bones, size=184, padding=6):
    ss = 2
    canvas = size * ss
    proj = _to_screen(bones, size, padding)
    all_pts = np.array(
        [p for p in (proj(n) for n in bones) if p is not None], dtype=np.float64
    )
    height = max((all_pts[:, 1].max() - all_pts[:, 1].min()), 1.0)
    unit = height / 100.0
    scale_up = float(ss)

    surface = pygame.Surface((canvas, canvas), pygame.SRCALPHA)

    def s(name):
        p = proj(name)
        if p is None:
            return None
        return (p[0] * scale_up, p[1] * scale_up)

    def chain(names, width, color):
        prev = None
        for name in names:
            p = s(name)
            if p is None:
                prev = None
                continue
            if prev is not None:
                _segment(surface, prev, p, width * scale_up, color)
            prev = p

    neck = s("neck")
    head = s("head")
    head_r = 0.0
    if neck is not None and head is not None:
        head_r = float(np.hypot(head[0] - neck[0], head[1] - neck[1])) * 1.15

    chain(ARM_CHAINS[0], 5.0 * unit, ARM_COLOR)
    chain(ARM_CHAINS[1], 5.0 * unit, ARM_COLOR)
    chain(LEG_CHAINS[0], 6.5 * unit, LEG_COLOR)
    chain(LEG_CHAINS[1], 6.5 * unit, LEG_COLOR)
    chain(CHAIN_TORSO, 9.5 * unit, TORSO_COLOR)

    for side in ("left", "right"):
        hand = s(f"{side}Hand")
        if hand is not None:
            pygame.draw.circle(
                surface,
                ARM_COLOR,
                (int(hand[0]), int(hand[1])),
                max(2, int(2.6 * unit * scale_up)),
            )
        foot = s(f"{side}Foot")
        toes = s(f"{side}Toes")
        if foot is not None and toes is not None:
            _segment(surface, foot, toes, 4.0 * unit * scale_up, LEG_COLOR)

    if neck is not None and head is not None:
        center = (
            neck[0] + (head[0] - neck[0]) * 0.45,
            neck[1] + (head[1] - neck[1]) * 0.45,
        )
        radius = max(3, int(head_r * scale_up))
        pygame.draw.circle(surface, HEAD_COLOR, (int(center[0]), int(center[1])), radius)
        pygame.draw.circle(
            surface, PIECE_OUTLINE, (int(center[0]), int(center[1])), radius, max(1, ss)
        )

    return pygame.transform.smoothscale(surface, (size, size))


def load_vrm_mannequin(path, size=184):
    started = time.time()
    bones = extract_humanoid_bones(path)
    if bones is None:
        return None
    sprite = render_mannequin(bones, size=size)
    return sprite, time.time() - started, len(bones)
