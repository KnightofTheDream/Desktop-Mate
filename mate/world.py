import pymunk

WALL_THICKNESS = 80.0
CEILING_OFFSET = 140.0


class World:
    def __init__(self, size):
        self.space = pymunk.Space()
        self.space.gravity = (0.0, 1800.0)
        self.size = size
        self.walls = []
        self._build_walls()

    def _build_walls(self):
        if self.walls:
            self.space.remove(*self.walls)
        w, h = self.size
        static = self.space.static_body
        t = WALL_THICKNESS
        floor = pymunk.Segment(static, (-t, h + t), (w + t, h + t), t)
        left = pymunk.Segment(static, (-t, -CEILING_OFFSET), (-t, h + t), t)
        right = pymunk.Segment(static, (w + t, -CEILING_OFFSET), (w + t, h + t), t)
        ceiling = pymunk.Segment(static, (0, -CEILING_OFFSET - t), (w, -CEILING_OFFSET - t), t)
        for segment in (floor, left, right, ceiling):
            segment.friction = 0.9
            segment.elasticity = 0.35
        self.walls = [floor, left, right, ceiling]
        self.space.add(*self.walls)

    def resize(self, size):
        self.size = size
        self._build_walls()

    def step(self, dt):
        self.space.step(dt)

    def pet_at(self, point):
        hits = self.space.point_query(point, 4.0, pymunk.ShapeFilter())
        for hit in hits:
            if not hit.shape.sensor:
                return hit.shape
        return None
