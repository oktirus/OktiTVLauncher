"""Draw the owl's head at any yaw between the two master poses (Pillow and NumPy).

The front and side paintings cannot be morphed into each other: one has two eyes
and a bill in the middle, the other one eye and a bill on the contour. Here the
plumage turns as a surface, the far eye slides behind the bridge of the face and
the bill is a separate layer with its own depth. The body never changes.
"""
import numpy as np
from PIL import Image, ImageDraw, ImageFilter

SIZE = 512
YAW = np.radians(55)
AXIS = 269.0                    # Vertical head axis in the front master cell.
LOOK_SHIFT = 20.7               # The side pose stands this far to the left in its cell.
RIG_SCALE, RIG_X, RIG_Y = 0.48009, 3.036, 5.776   # Master cell to the 256 px runtime cell.
NECK = (172, 190)               # Below this band every pose keeps the resting body.
# Front (x, y) and side (x, y) of the same feature, in front-cell coordinates.
NEAR_EYE = [(225, 104, 290, 101), (254, 104, 313, 100)]
BRIDGE = (274, 124, 356, 121)
FAR_EYE_BOX = (281, 85, 334, 123)
NEAR_EYE_BOX = (217, 85, 262, 123)
BILL = np.array([
    (273.5,121, 354,119), (268.5,134, 343,131), (267,147, 344,144), (270,155.5, 352,150.5),
    (273.5,164, 350,158), (273.5,135, 360,131), (273.5,148, 360.5,145), (273.5,156, 357,153),
    (278.5,134, 361,131), (280,147, 361.5,145), (277,155.5, 357.5,153.5),
], dtype=np.float64)
FRONT_BILL = [(273,114), (279,122), (284,140), (285,151), (279,160), (274,169), (268,160), (262,151), (263,140), (268,122)]
SIDE_BILL = [(350,115), (357,117), (366,127), (366,146), (360,155), (350,160), (348,157), (351,151), (346,145), (339,142), (333,134), (337,122)]
# The pale chest gap under the side bill must not travel with it.
SIDE_BILL_HOLE = [(350,113), (358,114), (368,126), (368,146), (360,158), (350,162), (345,154), (347,149), (338,143), (332,134), (336,121)]


def smooth(a, b, x):
    x = np.clip((x - a) / (b - a), 0, 1)
    return x * x * (3 - 2 * x)


def sample(image, x, y):
    x = np.clip(x, 0, SIZE - 1.001)
    y = np.clip(y, 0, SIZE - 1.001)
    i, j = x.astype(int), y.astype(int)
    u, v = (x - i)[..., None], (y - j)[..., None]
    if image.ndim == 2:
        image = image[..., None]
    return ((image[j, i] * (1 - u) + image[j, i + 1] * u) * (1 - v)
            + (image[j + 1, i] * (1 - u) + image[j + 1, i + 1] * u) * v)


def mask(shape, feather, box=False):
    image = Image.new("L", (SIZE, SIZE))
    draw = ImageDraw.Draw(image)
    draw.ellipse(shape, fill=255) if box else draw.polygon(shape, fill=255)
    return np.asarray(image.filter(ImageFilter.GaussianBlur(feather)), dtype=np.float64) / 255


def blur(plane, radius):
    # Pillow has no float blur. A small resize is enough for a hidden fill.
    image = Image.fromarray(plane.astype(np.float32), "F")
    small = max(2, int(SIZE / radius))
    return np.asarray(image.resize((small, small), Image.BOX).resize((SIZE, SIZE), Image.BICUBIC), dtype=np.float64)


def cover(image, hole):
    """Replace a feature with the plumage around it, from coarse to fine."""
    keep = np.clip(1 - hole * 4, 0, 1) * (image[..., 3] > 0.98)
    fill = image.copy()
    for channel in range(4):
        value = np.full((SIZE, SIZE), (image[..., channel] * keep).sum() / keep.sum())
        for radius in (48, 24, 12, 6):
            weight = blur(keep, radius)
            local = blur(image[..., channel] * keep, radius) / np.maximum(weight, 1e-6)
            strength = np.clip(weight * 6, 0, 1)
            value = value * (1 - strength) + local * strength
        fill[..., channel] = value
    amount = np.clip(hole * 2.5, 0, 1)[..., None]
    # Keep the painted outline: only the colour under the feature is invented.
    out = image * (1 - amount) + fill / np.maximum(fill[..., 3:], 1e-6) * image[..., 3:] * amount
    out[..., 3] = image[..., 3]
    return out


def outline(image):
    """Left and right contour for every row."""
    left, right = np.zeros(SIZE), np.zeros(SIZE)
    rows = []
    for y in range(SIZE):
        inside = np.flatnonzero(image[y, :, 3] > 0.5)
        if len(inside) > 6:
            left[y], right[y] = inside[0], inside[-1]
            rows.append(y)
    rows = np.array(rows)
    every = np.arange(SIZE)
    smoothing = np.ones(5) / 5
    out = []
    for edge in (left, right):
        edge = np.interp(every, rows, edge[rows])
        out.append(np.convolve(np.pad(edge, 2, mode="edge"), smoothing, "valid"))
    return out[0], out[1], rows[0]


def spline(points, targets, x, y):
    """Thin-plate map that takes points to targets, evaluated on a grid."""
    def radial(d2):
        return d2 * np.log(np.maximum(d2, 1e-12))
    p = points / 64
    d2 = ((p[:, None] - p[None]) ** 2).sum(axis=2)
    affine = np.column_stack((np.ones(len(p)), p))
    system = np.block([[radial(d2) + np.eye(len(p)) * 1e-3, affine], [affine.T, np.zeros((3, 3))]])
    weights = np.linalg.solve(system, np.vstack((targets, np.zeros((3, 2)))))
    grid = np.column_stack((x.ravel(), y.ravel())) / 64
    kernel = radial(((grid[:, None] - p[None]) ** 2).sum(axis=2))
    out = np.column_stack((kernel, np.ones(len(grid)), grid)) @ weights
    return out[:, 0].reshape(x.shape), out[:, 1].reshape(x.shape)


class HeadTurn:
    def __init__(self, master):
        def cell(index):
            pixels = np.asarray(master.convert("RGBA").crop((index * SIZE, 0, (index + 1) * SIZE, SIZE)),
                                dtype=np.float64) / 255
            pixels[..., :3] *= pixels[..., 3:]
            return pixels
        yy, xx = np.mgrid[0:SIZE, 0:SIZE].astype(np.float64)
        self.x, self.y = xx, yy
        self.front = cell(0)
        self.side = sample(cell(1), xx - LOOK_SHIFT, yy)
        self.far_eye = mask(FAR_EYE_BOX, 2.5, True)
        self.near_eye = mask(NEAR_EYE_BOX, 2.5, True)
        self.front_bill = mask(FRONT_BILL, 1.6)
        light = self.side[..., :3].mean(axis=2)
        self.side_bill = mask(SIDE_BILL, 1.0) * (1 - smooth(0.45, 0.7, light) * smooth(140, 146, yy))
        self.front_plain = cover(self.front, np.maximum(self.far_eye, self.front_bill))
        self.side_plain = cover(self.side, mask(SIDE_BILL_HOLE, 1.6))
        self.front_edge, self.side_edge = outline(self.front), outline(self.side)
        marks = [*NEAR_EYE, BRIDGE]
        a = [self.angle(self.front_edge, x, y) for x, y, _, _ in marks]
        b = [self.angle(self.side_edge, x, y) for _, _, x, y in marks]
        turn = [q - p for p, q in zip(a, b)]
        self.knots = np.array([-np.pi / 2, *a, np.pi / 2])
        self.turns = np.array([turn[0] - 0.08, *turn, turn[-1] - 0.42])

    @staticmethod
    def angle(edge, x, y):
        left, right = edge[0][int(y)], edge[1][int(y)]
        return np.arcsin(np.clip((2 * x - left - right) / (right - left), -1, 1))

    def pose(self, t):
        """Premultiplied master-size image with the head turned by t of the side pose."""
        x, y = self.x, self.y
        left = (1 - t) * self.front_edge[0] + t * self.side_edge[0]
        right = (1 - t) * self.front_edge[1] + t * self.side_edge[1]
        across = (2 * x - (left + right)[:, None]) / (right - left)[:, None]
        # The face of the side pose is painted slightly higher.
        rise = -4.0 * smooth(62, 98, y) * (1 - smooth(150, 178, y))
        front_y, side_y = y - t * rise, y + (1 - t) * rise

        def at(edge, s, rows):
            row = np.clip(rows, 0, SIZE - 1)
            l = np.interp(row, np.arange(SIZE), edge[0])
            r = np.interp(row, np.arange(SIZE), edge[1])
            return (l + r + s * (r - l)) / 2

        seen = np.arcsin(np.clip(across, -1, 1))
        table = np.linspace(-np.pi * 0.95, np.pi / 2, 1200)
        moved = table + t * np.interp(table, self.knots, self.turns)
        source = np.interp(seen, moved, table)            # Angle of this surface point in the front pose.
        landed = source + np.interp(source, self.knots, self.turns)
        front_x = at(self.front_edge, np.sin(np.clip(source, -np.pi / 2, np.pi / 2)), front_y)
        side_x = at(self.side_edge, np.sin(np.clip(landed, -np.pi / 2, np.pi / 2)), side_y)

        fade = smooth(0, 1, t)
        front_weight = (1 - fade) * np.maximum(np.cos(source), 0) ** 2 * (source > -np.pi / 2) + 1e-6
        side_weight = fade * np.maximum(np.cos(landed), 0) ** 2 * (landed < np.pi / 2) + 1e-6 * (t > 0)
        mix = (side_weight / (front_weight + side_weight))[..., None]
        a, b = sample(self.front_plain, front_x, front_y), sample(self.side_plain, side_x, side_y)
        plumage = a[..., :3] / np.maximum(a[..., 3:], 1e-3) * (1 - mix) + b[..., :3] / np.maximum(b[..., 3:], 1e-3) * mix

        # Fringe and rim light belong to the view, not to the turning surface.
        rim_a = sample(self.front_plain, at(self.front_edge, across, y), y)
        rim_b = sample(self.side_plain, at(self.side_edge, across, y), y)
        rim = rim_a * (1 - t) + rim_b * t
        alpha = rim[..., 3:]
        rim_colour = rim[..., :3] / np.maximum(alpha, 1e-3)
        border = smooth(0.86, 0.97, np.abs(across))[..., None]
        colour = plumage * (1 - border) + rim_colour * border

        eye = sample(self.near_eye, front_x, front_y) * (np.abs(source) < 1.4)[..., None]
        swap = smooth(0.3, 0.7, t)
        iris = sample(self.front, front_x, front_y)[..., :3] * (1 - swap) + sample(self.side, side_x, side_y)[..., :3] * swap
        colour = colour * (1 - eye) + iris * eye

        # Feathers of the bridge close over the far eye from its inner corner.
        bridge = np.radians(4 + 44 * smooth(0.36, 0.48, t))
        far = sample(self.far_eye, front_x, front_y) * (source > 0)[..., None]
        far = far * smooth(bridge - 0.10, bridge + 0.06, source)[..., None]
        colour = colour * (1 - far) + sample(self.front, front_x, front_y)[..., :3] * far
        out = np.concatenate((colour * alpha, alpha), axis=2)

        # The bill protrudes, so it turns on a longer radius than the face.
        yaw = t * YAW
        near, end = BILL[:, 0] - AXIS, BILL[:, 2] - AXIS
        depth = (end - near * np.cos(YAW)) / np.sin(YAW)
        now = np.column_stack((AXIS + near * np.cos(yaw) + depth * np.sin(yaw), (1 - t) * BILL[:, 1] + t * BILL[:, 3]))
        x0, x1 = int(now[:, 0].min()) - 24, min(SIZE, int(now[:, 0].max()) + 24)
        window = (slice(98, 180), slice(x0, x1))
        layer = 0
        for picture, matte, columns, part in ((self.front, self.front_bill, (0, 1), 1 - swap),
                                              (self.side, self.side_bill, (2, 3), swap)):
            u, v = spline(now, BILL[:, columns], x[window], y[window])
            layer = layer + sample(picture, u, v) * sample(matte, u, v) * part
            cover_here = sample(picture, u, v)[..., 3:] * sample(matte, u, v) * part
            total = cover_here if picture is self.front else total + cover_here
        out[window] = out[window] * (1 - total) + layer
        return np.clip(out, 0, 1)

    def cell(self, t, rest):
        """The pose in the 256 px runtime cell, over the untouched resting body."""
        pad = 16
        box = (pad - RIG_X / RIG_SCALE, pad - RIG_Y / RIG_SCALE)
        box = (*box, box[0] + 256 / RIG_SCALE, box[1] + 256 / RIG_SCALE)
        planes = [np.asarray(Image.fromarray(np.pad(plane, pad).astype(np.float32), "F")
                             .resize((256, 256), Image.LANCZOS, box=box))
                  for plane in np.moveaxis(self.pose(t), 2, 0)]
        head = np.clip(np.stack(planes, axis=2), 0, 1)
        rows = (np.arange(256) + 0.5 - RIG_Y) / RIG_SCALE
        body = smooth(*NECK, rows)[:, None, None]
        return head * (1 - body) + rest * body
