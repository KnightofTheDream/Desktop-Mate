import ctypes
import ctypes.wintypes
import os
import sys
import warnings

import pygame

from mate import config, dbg
from mate.pet import Pet
from mate.push import PushController
from mate.world import World

warnings.filterwarnings("ignore", category=DeprecationWarning)

try:
    from pygame._sdl2.video import Window as SdlWindow
except ImportError:
    SdlWindow = None

KEY_COLOR = (255, 0, 255)
WINDOW_SIZE = (420, 560)
FPS = 60
FIXED_DT = 1.0 / FPS
BORDER_COLOR = (255, 255, 255)
BORDER_WIDTH = 4

SM_XVIRTUALSCREEN = 76
SM_YVIRTUALSCREEN = 77
SM_CXVIRTUALSCREEN = 78
SM_CYVIRTUALSCREEN = 79
HWND_TOPMOST = -1
SWP_NOSIZE = 0x0001
SWP_NOACTIVATE = 0x0010
MIN_VISIBLE = 80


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
        dbg.log("GetCursorPos fallo")
    return None


class WindowMover:
    def __init__(self):
        self.win32 = sys.platform == "win32"
        self.sdl_window = None
        if SdlWindow is not None:
            try:
                self.sdl_window = SdlWindow.from_display_module()
            except Exception as exc:
                dbg.log(f"sdl window no disponible: {exc!r}")
        self.user32 = ctypes.windll.user32 if self.win32 else None
        self.hwnd = None
        if self.win32:
            self.hwnd = pygame.display.get_wm_info()["window"]
        self.fallback_pos = tuple(map(float, position_window()))
        dbg.log(
            f"init: win32={self.win32} sdl={self.sdl_window is not None} "
            f"pos={self.get_pos()}"
        )

    def get_pos(self):
        if self.sdl_window is not None:
            try:
                x, y = self.sdl_window.position
                return float(x), float(y)
            except Exception:
                pass
        if self.win32 and self.hwnd is not None:
            rect = ctypes.wintypes.RECT()
            if self.user32.GetWindowRect(self.hwnd, ctypes.byref(rect)):
                return float(rect.left), float(rect.top)
        return self.fallback_pos

    def _win32_move(self, x, y):
        self.user32.SetWindowPos(
            self.hwnd, HWND_TOPMOST, int(x), int(y), 0, 0, SWP_NOSIZE | SWP_NOACTIVATE
        )

    def _clamp(self, x, y):
        w, h = WINDOW_SIZE
        if self.win32 and self.user32 is not None:
            vx = self.user32.GetSystemMetrics(SM_XVIRTUALSCREEN)
            vy = self.user32.GetSystemMetrics(SM_YVIRTUALSCREEN)
            vw = self.user32.GetSystemMetrics(SM_CXVIRTUALSCREEN)
            vh = self.user32.GetSystemMetrics(SM_CYVIRTUALSCREEN)
            if vw > 0 and vh > 0:
                x = max(vx - w + MIN_VISIBLE, min(vx + vw - MIN_VISIBLE, x))
                y = max(vy - h + MIN_VISIBLE, min(vy + vh - MIN_VISIBLE, y))
                return x, y
        sw, sh = screen_size()
        x = max(0.0, min(float(sw - w), float(x)))
        y = max(0.0, min(float(sh - h), float(y)))
        return x, y

    def move(self, x, y):
        x, y = self._clamp(x, y)
        if self.sdl_window is not None:
            try:
                self.sdl_window.position = (int(x), int(y))
            except Exception as exc:
                dbg.log(f"sdl move fallo: {exc!r}")
                if self.win32:
                    self._win32_move(x, y)
        elif self.win32:
            self._win32_move(x, y)
        self.fallback_pos = (x, y)
        got = self.get_pos()
        if abs(got[0] - x) > 2 or abs(got[1] - y) > 2:
            dbg.log(f"move sin efecto: queria=({x:.0f},{y:.0f}) obtuvo={got}")
            if self.win32:
                self._win32_move(x, y)
        return got


def pick_vrm_file():
    try:
        import tkinter as tk
        from tkinter import filedialog

        root = tk.Tk()
        root.withdraw()
        root.attributes("-topmost", True)
        path = filedialog.askopenfilename(
            title="Cargar modelo VRM",
            filetypes=[
                ("Modelo VRM", "*.vrm"),
                ("glTF binario", "*.glb"),
                ("Todos", "*.*"),
            ],
        )
        root.destroy()
        return path or None
    except Exception as exc:
        dbg.log(f"dialogo de archivo fallo: {exc!r}")
        return None


def load_model(pet, push, path):
    try:
        elapsed, tris = pet.load_vrm(path)
        push.radius = pet.radius
        config.save({"model": path})
        dbg.log(f"modelo cargado: {path} ({tris} tris, {elapsed:.1f}s)")
        return True
    except Exception as exc:
        dbg.log(f"error cargando modelo {path}: {exc!r}")
        return False


def cursor_screen_pos(mover):
    pos = global_cursor_pos()
    if pos is not None:
        return pos
    wx, wy = mover.get_pos()
    mx, my = pygame.mouse.get_pos()
    return wx + mx, wy + my


def main():
    dbg.start()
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

    saved_model = config.load().get("model")
    if saved_model and os.path.exists(saved_model):
        load_model(pet, push, saved_model)

    dragging = False
    pushing = False
    frame = 0

    running = True
    while running:
        dt = clock.tick(FPS) / 1000.0
        frame += 1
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
                    dbg.log(f"grab en {pygame.mouse.get_pos()}")
            elif event.type == pygame.MOUSEBUTTONDOWN and event.button == 3:
                if world.pet_at(pygame.mouse.get_pos()) is pet.shape:
                    path = pick_vrm_file()
                    if path:
                        load_model(pet, push, path)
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
        if result["pushing"] and not pushing:
            dbg.log(f"push inicio: edge={result['edge']} cursor={cursor} win=({wx:.0f},{wy:.0f})")
        if pushing and not result["pushing"]:
            dbg.log("push fin")
        pushing = result["pushing"]
        pet.push_edge = result["edge"]
        if result["window_move"] is not None:
            mover.move(*result["window_move"])
        if result["drag_target"] is not None:
            pet.drag_to(result["drag_target"])
        if pushing and frame % 45 == 0:
            dbg.log(
                f"push activo: cursor=({cursor[0]:.0f},{cursor[1]:.0f}) "
                f"win=({wx:.0f},{wy:.0f}) target=({target[0]:.0f},{target[1]:.0f})"
            )
        pet.update(dt)
        world.step(min(dt, FIXED_DT * 3))

        screen.fill(KEY_COLOR)
        pet.draw(screen)
        if pushing:
            w, h = WINDOW_SIZE
            pygame.draw.rect(screen, BORDER_COLOR, pygame.Rect(0, 0, w, h), BORDER_WIDTH)
        pygame.display.flip()

    pygame.quit()
    return 0


if __name__ == "__main__":
    sys.exit(main())
