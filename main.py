import ctypes
import os
import sys

import pygame

from mate.pet import Pet
from mate.world import World

KEY_COLOR = (255, 0, 255)
WINDOW_SIZE = (420, 560)
FPS = 60
FIXED_DT = 1.0 / FPS


def screen_size():
    if sys.platform == "win32":
        user32 = ctypes.windll.user32
        return user32.GetSystemMetrics(0), user32.GetSystemMetrics(1)
    return 1920, 1080


def apply_window_effects():
    if sys.platform != "win32":
        return
    hwnd = pygame.display.get_wm_info()["window"]
    user32 = ctypes.windll.user32
    gwl_exstyle = -20
    ws_ex_layered = 0x00080000
    ws_ex_topmost = 0x00000008
    lwa_colorkey = 0x00000001
    hwnd_topmost = -1
    swp_nomove = 0x0002
    swp_nosize = 0x0001
    style = user32.GetWindowLongW(hwnd, gwl_exstyle)
    user32.SetWindowLongW(hwnd, gwl_exstyle, style | ws_ex_layered | ws_ex_topmost)
    key = KEY_COLOR[0] | (KEY_COLOR[1] << 8) | (KEY_COLOR[2] << 16)
    user32.SetLayeredWindowAttributes(hwnd, key, 0, lwa_colorkey)
    user32.SetWindowPos(hwnd, hwnd_topmost, 0, 0, 0, 0, swp_nomove | swp_nosize)


def position_window():
    sw, sh = screen_size()
    x = max(0, sw - WINDOW_SIZE[0] - 40)
    y = max(0, sh - WINDOW_SIZE[1] - 60)
    os.environ["SDL_VIDEO_WINDOW_POS"] = f"{x},{y}"


def main():
    position_window()
    pygame.init()
    screen = pygame.display.set_mode(WINDOW_SIZE, pygame.NOFRAME)
    pygame.display.set_caption("Desktop Mate")
    apply_window_effects()
    clock = pygame.time.Clock()

    world = World(WINDOW_SIZE)
    pet = Pet(world, (WINDOW_SIZE[0] // 2, 80))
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

        if dragging:
            pet.drag_to(pygame.mouse.get_pos())
        pet.update(dt)
        world.step(min(dt, FIXED_DT * 3))

        screen.fill(KEY_COLOR)
        pet.draw(screen)
        pygame.display.flip()

    pygame.quit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
