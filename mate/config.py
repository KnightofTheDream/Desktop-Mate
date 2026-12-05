import json
import os
import sys


def _folder():
    if sys.platform == "win32":
        base = os.environ.get("LOCALAPPDATA") or os.path.expanduser("~")
        folder = os.path.join(base, "DesktopMate")
    else:
        folder = os.path.join(os.path.expanduser("~"), ".desktop-mate")
    os.makedirs(folder, exist_ok=True)
    return folder


def load():
    try:
        with open(os.path.join(_folder(), "config.json"), encoding="utf-8") as f:
            return json.load(f)
    except (OSError, ValueError):
        return {}


def save(data):
    try:
        with open(os.path.join(_folder(), "config.json"), "w", encoding="utf-8") as f:
            json.dump(data, f, indent=2)
    except OSError:
        pass
