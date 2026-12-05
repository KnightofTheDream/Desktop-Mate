import os

import pygame
import pymunk

SPRITE_PATH = os.path.join("assets", "sprites", "idle.png")

BODY_COLOR = (96, 165, 250)
BODY_DARK = (37, 99, 235)
HIGHLIGHT = (191, 219, 254)
EYE_COLOR = (15, 23, 42)
GRAB_COLOR = (250, 204, 21)


class Pet:
    radius = 34.0
    mass = 1.2

    def __init__(self, world, pos):
        self.body = pymunk.Body(self.mass, pymunk.moment_for_circle(self.mass, 0, self.radius))
        self.body.position = pos
        self.shape = pymunk.Circle(self.body, self.radius)
        self.shape.elasticity = 0.45
        self.shape.friction = 0.6
        world.space.add(self.body, self.shape)
        self.sprite = self._load_sprite()
        self.grabbed = False
        self.blink_timer = 2.5

    def _load_sprite(self):
        if not os.path.exists(SPRITE_PATH):
            return None
        try:
            image = pygame.image.load(SPRITE_PATH).convert_alpha()
        except pygame.error:
            return None
        size = (int(self.radius * 2), int(self.radius * 2))
        return pygame.transform.smoothscale(image, size)

    def grab(self):
        self.grabbed = True
        self.body.angular_velocity = 0.0

    def release(self):
        self.grabbed = False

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

    def _draw_placeholder(self, surface, pos):
        cx, cy = int(pos.x), int(pos.y)
        r = int(self.radius)
        vel = self.body.velocity
        speed = min(abs(vel.length) / 900.0, 0.18)
        squash = 1.0 + speed
        stretch = 1.0 - speed
        width = max(2, int(r * 2 * squash))
        height = max(2, int(r * 2 * stretch))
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
