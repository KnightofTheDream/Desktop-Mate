BACK_OFF = 8.0

AXIS_AND_SIGN = {
    "left": ("x", -1),
    "right": ("x", 1),
    "top": ("y", -1),
    "bottom": ("y", 1),
}


def clamp_to_edge(target, edge, radius, size):
    w, h = size
    x = max(radius, min(w - radius, target[0]))
    y = max(radius, min(h - radius, target[1]))
    if edge == "left":
        x = radius
    elif edge == "right":
        x = w - radius
    elif edge == "top":
        y = radius
    elif edge == "bottom":
        y = h - radius
    return (x, y)


class PushController:
    def __init__(self, radius, window_size):
        self.radius = radius
        self.window_size = window_size
        self.reset()

    def reset(self):
        self.active = False
        self.armed = True
        self.edge = None
        self.start = (0.0, 0.0)
        self.win_start = (0.0, 0.0)

    def _along(self, cursor):
        axis, sign = AXIS_AND_SIGN[self.edge]
        if axis == "x":
            return sign * (cursor[0] - self.start[0])
        return sign * (cursor[1] - self.start[1])

    def update(self, dragging, contact_edge, pushed_edge, cursor, window_pos):
        if not dragging:
            self.reset()
            return {"pushing": False, "edge": None, "window_move": None, "drag_target": None}

        target = (cursor[0] - window_pos[0], cursor[1] - window_pos[1])

        if self.active:
            if self._along(cursor) < -BACK_OFF:
                self.active = False
                self.edge = contact_edge
                return {"pushing": False, "edge": self.edge, "window_move": None, "drag_target": target}
            window_move = (
                self.win_start[0] + cursor[0] - self.start[0],
                self.win_start[1] + cursor[1] - self.start[1],
            )
            clamped = clamp_to_edge(target, self.edge, self.radius, self.window_size)
            return {"pushing": True, "edge": self.edge, "window_move": window_move, "drag_target": clamped}

        if not self.armed and pushed_edge is None:
            self.armed = True
        if self.armed and pushed_edge is not None:
            self.active = True
            self.armed = False
            self.edge = pushed_edge
            self.start = cursor
            self.win_start = window_pos
            clamped = clamp_to_edge(target, self.edge, self.radius, self.window_size)
            return {"pushing": True, "edge": self.edge, "window_move": window_pos, "drag_target": clamped}

        return {"pushing": False, "edge": contact_edge, "window_move": None, "drag_target": target}
