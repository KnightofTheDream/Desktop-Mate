import os
import sys
import time

_path = None


def _file_path():
    global _path
    if _path is None:
        if sys.platform == "win32":
            base = os.environ.get("LOCALAPPDATA") or os.path.expanduser("~")
            folder = os.path.join(base, "DesktopMate")
        else:
            folder = os.path.join(os.path.expanduser("~"), ".desktop-mate")
        os.makedirs(folder, exist_ok=True)
        _path = os.path.join(folder, "debug.log")
    return _path


def start():
    try:
        with open(_file_path(), "w", encoding="utf-8") as f:
            f.write(f"=== sesion {time.strftime('%Y-%m-%d %H:%M:%S')} ===\n")
    except OSError:
        pass


def log(msg):
    try:
        with open(_file_path(), "a", encoding="utf-8") as f:
            f.write(f"{time.strftime('%H:%M:%S')} {msg}\n")
    except OSError:
        pass
