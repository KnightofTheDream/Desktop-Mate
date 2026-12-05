import ctypes
import ctypes.wintypes
import os
import sys

import pygame

from mate.pet import Pet
from mate.push import PushController
from mate.world import World

KEY_COLOR = (255, 0, 255)
WINDOW_SIZE = (420, 560)
FPS = 60
FIXED_DT = 1.0 / FPS
BORDER_COLOR = (255, 255, 255)
BORDER_WIDTH = 4

HWND_TOPMOST = -1
SWP_NOSIZE = 0x0001
SWP_NOACTIVATE = 0x0010


def screen_size():
    if sys.platform == "win32":
        user32 = ctypes.windll.user32
        return user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)
    return 1920, 1080


def position_window():
    sw, sh = screen_size()
    x = max(0, sw - WINDOW_SIZE[0] - 40)
    y = max(0, sh - WINDOW_SIZE[1] - 60)
    os.environ["SDL_VIDEO_WINDOW_POS"] = f"{x},{y}"
    return x, y


def apply_window_effects():
    if sys.platform != "win32":
        return
    hwnd = pygame.display.get_wm_info()["window"]
    user32 = ctypes.windll.user32
    gwl_exstyle = -20
    ws_ex_layered = 0x00080000
    ws_ex_topmost = 0x00000008
    lwa_colorkey = 0x00000001
    style = user32.GetWindowLongW(hwnd, gwl_exstyle)
    user32.SetWindowLongW(hwnd, gwl_exstyle, style | ws_ex_layered | ws_ex_topmost)
    key = KEY_COLOR[0] | (KEY_COLOR[1] << 8) | (KEY_COLOR[2] << 16)
    user32.SetLayeredWindowAttributes(hwnd, key, 0, lwa_colorkey)


def global_cursor_pos():
    if sys.platform == "win32":
        pt = ctypes.wintypes.POINT()
        if ctypes.windll.user32.GetCursorPos(ctypes.byref(pt)):
            return float(pt.x), float(pt.y)
    return None


class WindowMover:
    def __init__(self):
        self.win32 = sys.platform == "win32"
        if self.win32:
            self.user32 = ctypes.windll.user32
            self.hwnd = pygame.display.get_wm_info()["window"]
            rect = ctypes.wintypes.RECT()
            self.user32.GetWindowRect(self.hwnd, ctypes.byref(rect))
            self.fallback_pos = (float(rect.left), float(rect.top))
        else:
            self.fallback_pos = tuple(map(float, position_window()))

    def get_pos(self):
        if self.win32:
            rect = ctypes.wintypes.RECT()
            if self.user32.GetWindowRect(self.hwnd, ctypes.byref(rect)):
                return float(rect.left), float(rect.top)
        return self.fallback_pos

    def move(self, x, y):
        sw, sh = screen_size()
        w, h = WINDOW_SIZE
        x = max(0.0, min(float(sw - w), float(x)))
        y = max(0.0, min(float(sh - h), float(y)))
        if self.win32:
            self.user32.SetWindowPos(
                self.hwnd, HWND_TOPMOST, int(x), int(y), 0, 0, SWP_NOSIZE | SWP_NOACTIVATE
            )
        self.fallback_pos = (x, y)


def cursor_screen_pos(mover):
    pos = global_cursor_pos()
    if pos is not None:
        return pos
    wx, wy = mover.get_pos()
    mx, my = pygame.mouse.get_pos()
    return wx + mx, wy + my


def main():
    position_window()
    pygame.init()
    screen = pygame.display.set_mode(WINDOW_SIZE, pygame.NOFRAME)
    pygame.display.set_caption("Desktop Mate")
    apply_window_effects()
    clock = pygame.time.Clock()

    world = World(WINDOW_SIZE)
    pet = Pet(world, (WINDOW_SIZE[0] // 2, 80), WINDOW_SIZE)
    mover = WindowMover()
    push = PushController(Pet.radius, WINDOW_SIZE)
    dragging = False

    running = True
    while running:
        dt = clock.tick(FPS) / 1000.0
        for event in pygame.event.get():
            if event.type == pygame.QUIT:
                running = False
            elif event.type == pygame.KEYDOWN and event.key == pygame.K_ESCAPE:
                running = False
            elif event.type == pygame.KEYDOWN and event.key == pygame.K_r:
                pet.body.position = (WINDOW_SIZE[0] // 2, 80)
                pet.body.velocity = (0, 0)
                pet.body.angular_velocity = 0
            elif event.type == pygame.MOUSEBUTTONDOWN and event.button == 1:
                if world.pet_at(pygame.mouse.get_pos()) is pet.shape:
                    dragging = True
                    pet.grab()
            elif event.type == pygame.MOUSEBUTTONUP and event.button == 1:
                dragging = False
                pet.release()

        wx, wy = mover.get_pos()
        cursor = cursor_screen_pos(mover)
        target = (cursor[0] - wx, cursor[1] - wy)
        result = push.update(
            dragging,
            pet.contact_edge(),
            pet.edge_being_pushed(target),
            cursor,
            (wx, wy),
        )
        pet.push_edge = result["edge"]
        if result["window_move"] is not None:
            mover.move(*result["window_move"])
        if result["drag_target"] is not None:
            pet.drag_to(result["drag_target"])
        pet.update(dt)
        world.step(min(dt, FIXED_DT * 3))

        screen.fill(KEY_COLOR)
        pet.draw(screen)
        if result["pushing"]:
            w, h = WINDOW_SIZE
            pygame.draw.rect(screen, BORDER_COLOR, pygame.Rect(0, 0, w, h), BORDER_WIDTH)
        pygame.display.flip()

    pygame.quit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
