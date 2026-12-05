import random

import pygame

FONT_SIZE = 20
TEXT_COLOR = (30, 41, 59)
FILL_COLOR = (255, 255, 255)
BORDER_COLOR = (37, 99, 235)
MAX_TEXT_WIDTH = 180
PADDING = 10
LINE_GAP = 2
TAIL_W = 16
TAIL_H = 10
SHOW_TIME = 7.0
FADE_TIME = 0.4
FIRST_DELAY_RANGE = (70.0, 120.0)
DELAY_RANGE = (420.0, 780.0)
BUSY_MIN_COOLDOWN = 20.0

REMINDERS = [
    "¿Has bebido agua?",
    "Toma un poco de agua.",
    "Levántate y estira las piernas.",
    "Descansa la vista, mira algo lejos.",
    "¿Vas bien de postura? Espalda recta.",
    "Respira hondo un momento.",
    "Un pequeño descanso no viene mal.",
    "¡Hola! ¿Cómo va todo?",
    "¡Tú puedes con todo!",
]


def wrap_text(text, font, max_width):
    words = text.split()
    lines = []
    current = ""
    for word in words:
        candidate = f"{current} {word}".strip()
        if font.size(candidate)[0] <= max_width or not current:
            current = candidate
        else:
            lines.append(current)
            current = word
    if current:
        lines.append(current)
    return lines


class Bubble:
    def __init__(self, text, font):
        self.lines = wrap_text(text, font, MAX_TEXT_WIDTH)
        self.timer = 0.0

    def update(self, dt):
        self.timer += dt
        return self.timer < SHOW_TIME + FADE_TIME

    def _alpha(self):
        if self.timer < FADE_TIME:
            return int(255 * self.timer / FADE_TIME)
        if self.timer > SHOW_TIME:
            return int(255 * max(0.0, 1.0 - (self.timer - SHOW_TIME) / FADE_TIME))
        return 255

    def draw(self, surface, font, pos, radius):
        line_surfs = [font.render(line, True, TEXT_COLOR) for line in self.lines]
        text_w = max(ls.get_width() for ls in line_surfs)
        text_h = sum(ls.get_height() for ls in line_surfs) + LINE_GAP * (len(line_surfs) - 1)
        w = text_w + PADDING * 2
        h = text_h + PADDING * 2
        win_w = surface.get_width()
        x = int(pos.x) - w // 2
        x = max(4, min(win_w - w - 4, x))
        above_y = int(pos.y - radius) - TAIL_H - h - 2
        below = above_y < 4
        if not below:
            body = pygame.Rect(0, 0, w, h)
            canvas_y = above_y
        else:
            body = pygame.Rect(0, TAIL_H, w, h)
            canvas_y = int(pos.y + radius) + 2
        tail_cx = max(TAIL_W // 2 + 2, min(w - TAIL_W // 2 - 2, int(pos.x) - x))
        bubble = pygame.Surface((w, h + TAIL_H), pygame.SRCALPHA)
        pygame.draw.rect(bubble, FILL_COLOR, body, border_radius=10)
        if below:
            base = body.top
            points = [(tail_cx - TAIL_W // 2, base), (tail_cx + TAIL_W // 2, base), (tail_cx, 0)]
        else:
            base = body.bottom
            points = [
                (tail_cx - TAIL_W // 2, base),
                (tail_cx + TAIL_W // 2, base),
                (tail_cx, base + TAIL_H),
            ]
        pygame.draw.rect(bubble, BORDER_COLOR, body, 2, border_radius=10)
        pygame.draw.polygon(bubble, FILL_COLOR, points)
        if below:
            pygame.draw.line(bubble, BORDER_COLOR, points[0], points[2], 2)
            pygame.draw.line(bubble, BORDER_COLOR, points[1], points[2], 2)
        else:
            pygame.draw.line(bubble, BORDER_COLOR, points[0], points[2], 2)
            pygame.draw.line(bubble, BORDER_COLOR, points[1], points[2], 2)
        y = body.y + PADDING
        for ls in line_surfs:
            bubble.blit(ls, (body.centerx - ls.get_width() // 2, y))
            y += ls.get_height() + LINE_GAP
        bubble.set_alpha(self._alpha())
        surface.blit(bubble, (x, canvas_y))


class ReminderScheduler:
    def __init__(self, font):
        self.font = font
        self.bubble = None
        self.last_index = -1
        self.cooldown = random.uniform(*FIRST_DELAY_RANGE)

    def _pick_index(self):
        options = [i for i in range(len(REMINDERS)) if i != self.last_index]
        return random.choice(options)

    def update(self, dt, busy):
        if self.bubble is not None:
            if not self.bubble.update(dt):
                self.bubble = None
                self.cooldown = random.uniform(*DELAY_RANGE)
            return
        if busy:
            self.cooldown = max(self.cooldown, BUSY_MIN_COOLDOWN)
            return
        self.cooldown -= dt
        if self.cooldown <= 0:
            self.last_index = self._pick_index()
            self.bubble = Bubble(REMINDERS[self.last_index], self.font)

    def draw(self, surface, pet):
        if self.bubble is not None:
            self.bubble.draw(surface, self.font, pet.body.position, pet.radius)
