import os

import pygame
import pymunk

SPRITE_PATH = os.path.join("assets", "sprites", "idle.png")

BODY_COLOR = (96, 165, 250)
BODY_DARK = (37, 99, 235)
HIGHLIGHT = (191, 219, 254)
EYE_COLOR = (15, 23, 42)
GRAB_COLOR = (250, 204, 21)

EDGE_CONTACT_MARGIN = 4.0
RENDER_CONTACT_MARGIN = 8.0
PUSH_MARGIN = 14.0


class Pet:
    radius = 34.0
    mass = 1.2
    vrm_radius = 64.0

    def __init__(self, world, pos, window_size):
        self.body = pymunk.Body(self.mass, pymunk.moment_for_circle(self.mass, 0, self.radius))
        self.body.position = pos
        self.shape = pymunk.Circle(self.body, self.radius)
        self.shape.elasticity = 0.45
        self.shape.friction = 0.6
        world.space.add(self.body, self.shape)
        self.window_size = window_size
        self.sprite = self._load_sprite()
        self.hires_sprite = None
        self.grabbed = False
        self.blink_timer = 2.5
        self.push_edge = None

    def _load_sprite(self):
        if not os.path.exists(SPRITE_PATH):
            return None
        try:
            image = pygame.image.load(SPRITE_PATH).convert_alpha()
        except pygame.error:
            return None
        size = (int(self.radius * 2), int(self.radius * 2))
        return pygame.transform.smoothscale(image, size)

    def load_vrm(self, path):
        from mate import armature
        from mate.vrm import load_vrm_sprite

        try:
            gltf = None
            overrides = None
            try:
                gltf = armature._open_gltf(path)
                overrides = armature.arm_pose_overrides(gltf)
            except Exception:
                overrides = None
            sprite, elapsed, tris = load_vrm_sprite(
                path, size=288, local_overrides=overrides, bust=True
            )
            self.hires_sprite = sprite
            self.set_scale(self.vrm_radius)
            return elapsed, tris
        except Exception:
            result = armature.load_vrm_mannequin(path, size=288)
            if result is None:
                raise
            sprite, elapsed, count = result
            self.hires_sprite = sprite
            self.set_scale(self.vrm_radius)
            return elapsed, count

    def set_scale(self, radius):
        radius = float(max(20.0, min(90.0, radius)))
        self.radius = radius
        self.shape.unsafe_set_radius(radius)
        self.body.moment = pymunk.moment_for_circle(self.mass, 0, radius)
        if self.hires_sprite is not None:
            d = int(round(radius * 2))
            self.sprite = pygame.transform.smoothscale(self.hires_sprite, (d, d))

    def reset_to_placeholder(self):
        self.sprite = None
        self.hires_sprite = None
        self.radius = 34.0
        self.shape.unsafe_set_radius(self.radius)
        self.body.moment = pymunk.moment_for_circle(self.mass, 0, self.radius)

    def grab(self):
        self.grabbed = True
        self.body.angular_velocity = 0.0

    def release(self):
        self.grabbed = False
        self.push_edge = None

    def contact_edge(self):
        if not self.grabbed:
            return None
        pos = self.body.position
        r = self.radius
        w, h = self.window_size
        if pos.x <= r + RENDER_CONTACT_MARGIN:
            return "left"
        if pos.x >= w - r - RENDER_CONTACT_MARGIN:
            return "right"
        if pos.y >= h - r - RENDER_CONTACT_MARGIN:
            return "bottom"
        if pos.y <= r + RENDER_CONTACT_MARGIN:
            return "top"
        return None

    def edge_being_pushed(self, target):
        if not self.grabbed:
            return None
        pos = self.body.position
        r = self.radius
        w, h = self.window_size
        if pos.x <= r + EDGE_CONTACT_MARGIN and target[0] < r - PUSH_MARGIN:
            return "left"
        if pos.x >= w - r - EDGE_CONTACT_MARGIN and target[0] > w - r + PUSH_MARGIN:
            return "right"
        if pos.y >= h - r - EDGE_CONTACT_MARGIN and target[1] > h - r + PUSH_MARGIN:
            return "bottom"
        if pos.y <= r + EDGE_CONTACT_MARGIN and target[1] < r - PUSH_MARGIN:
            return "top"
        return None

    def drag_to(self, target):
        pos = self.body.position
        dx = target[0] - pos.x
        dy = target[1] - pos.y
        self.body.velocity = (dx * 12.0, dy * 12.0)
        self.body.angular_velocity = -dx * 0.06

    def update(self, dt):
        self.blink_timer -= dt
        if self.blink_timer < -0.15:
            self.blink_timer = 2.0 + (abs(self.body.position.x) % 2.0)

    def draw(self, surface):
        pos = self.body.position
        if self.sprite is not None:
            rotated = pygame.transform.rotate(self.sprite, -self.body.angle * 57.2958)
            rect = rotated.get_rect(center=(int(pos.x), int(pos.y)))
            surface.blit(rotated, rect)
            return
        self._draw_placeholder(surface, pos)

    def _press_amount(self):
        if self.push_edge is None:
            return 0.0
        pos = self.body.position
        r = self.radius
        w, h = self.window_size
        if self.push_edge == "left":
            depth = 1.0 - max(0.0, pos.x - r) / 8.0
        elif self.push_edge == "right":
            depth = 1.0 - max(0.0, w - r - pos.x) / 8.0
        elif self.push_edge == "top":
            depth = 1.0 - max(0.0, pos.y - r) / 8.0
        else:
            depth = 1.0 - max(0.0, h - r - pos.y) / 8.0
        return max(0.0, min(1.0, depth))

    def _draw_placeholder(self, surface, pos):
        cx, cy = int(pos.x), int(pos.y)
        r = int(self.radius)
        vel = self.body.velocity
        speed = min(abs(vel.length) / 900.0, 0.18)
        press = self._press_amount() * 0.45

        width = 2 * r * (1 + speed)
        height = 2 * r * (1 - speed)
        if self.push_edge in ("left", "right"):
            width *= 1 - press
            height *= 1 + press * 0.6
        elif self.push_edge in ("top", "bottom"):
            height *= 1 - press
            width *= 1 + press * 0.6

        width = max(2, int(width))
        height = max(2, int(height))
        body_rect = pygame.Rect(0, 0, width, height)
        body_rect.center = (cx, cy)
        color = GRAB_COLOR if self.grabbed else BODY_COLOR
        pygame.draw.ellipse(surface, color, body_rect)
        pygame.draw.ellipse(surface, BODY_DARK, body_rect, 3)
        highlight = pygame.Rect(0, 0, width // 3, height // 4)
        highlight.center = (cx - width // 5, cy - height // 3)
        pygame.draw.ellipse(surface, HIGHLIGHT, highlight)
        look_x = max(-1.0, min(1.0, vel.x / 400.0))
        look_y = max(-1.0, min(1.0, vel.y / 400.0))
        eye_dx = int(look_x * 4)
        eye_dy = int(look_y * 2)
        blinking = self.blink_timer < 0
        eye_h = 2 if blinking else 10
        for side in (-1, 1):
            eye = pygame.Rect(0, 0, 8, eye_h)
            eye.center = (cx + side * 11 + eye_dx, cy - 6 + eye_dy)
            pygame.draw.ellipse(surface, EYE_COLOR, eye)
        mouth = pygame.Rect(0, 0, 12, 8 if self.grabbed else 3)
        mouth.center = (cx + eye_dx, cy + 9)
        pygame.draw.ellipse(surface, EYE_COLOR, mouth)
