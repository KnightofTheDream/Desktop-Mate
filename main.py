import ctypes
import ctypes.wintypes
import os
import sys

import pygame

from mate.pet import Pet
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


class WindowMover:
    def __init__(self):
        self.win32 = sys.platform == "win32"
        if self.win32:
            self.user32 = ctypes.windll.user32
            self.hwnd = pygame.display.get_wm_info()["window"]
            rect = ctypes.wintypes.RECT()
            self.user32.GetWindowRect(self.hwnd, ctypes.byref(rect))
            self.fallback_pos = (rect.left, rect.top)
        else:
            self.fallback_pos = position_window()

    def get_pos(self):
        if self.win32:
            rect = ctypes.wintypes.RECT()
            if self.user32.GetWindowRect(self.hwnd, ctypes.byref(rect)):
                return rect.left, rect.top
        return self.fallback_pos

    def move(self, x, y):
        sw, sh = screen_size()
        w, h = WINDOW_SIZE
        x = max(0, min(sw - w, int(x)))
        y = max(0, min(sh - h, int(y)))
        if self.win32:
            self.user32.SetWindowPos(
                self.hwnd, HWND_TOPMOST, x, y, 0, 0, SWP_NOSIZE | SWP_NOACTIVATE
            )
        self.fallback_pos = (x, y)


def clamp(value, low, high):
    return max(low, min(high, value))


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
    dragging = False
    pushing = False

    running = True
    while running:
        dt = clock.tick(FPS) / 1000.0
        rel = pygame.mouse.get_rel()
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
                    pygame.mouse.get_rel()
            elif event.type == pygame.MOUSEBUTTONUP and event.button == 1:
                dragging = False
                pushing = False
                pet.release()

        if dragging:
            target = pygame.mouse.get_pos()
            if not pushing:
                edge = pet.edge_being_pushed(target)
                if edge is not None:
                    pushing = True
                    pet.push_edge = edge
                    pygame.mouse.get_rel()
            if pushing:
                dx, dy = rel
                if dx or dy:
                    wx, wy = mover.get_pos()
                    mover.move(wx + dx, wy + dy)
                pet.push_edge = pet.edge_being_pushed(target) or pet.push_edge
                pet.drag_to(pet.clamp_drag_target(target))
            else:
                pet.drag_to(target)
        else:
            pet.push_edge = None
        pet.update(dt)
        world.step(min(dt, FIXED_DT * 3))

        screen.fill(KEY_COLOR)
        pet.draw(screen)
        if pushing:
            w, h = WINDOW_SIZE
            pygame.draw.rect(
                screen, BORDER_COLOR, pygame.Rect(0, 0, w, h), BORDER_WIDTH
            )
        pygame.display.flip()

    pygame.quit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
