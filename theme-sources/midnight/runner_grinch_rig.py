"""Repose the existing felt Grinch puppet as a layered two-dimensional rig."""

from math import atan2, cos, hypot, radians, sin, sqrt

from PIL import Image, ImageChops, ImageDraw, ImageFilter, ImageOps

# Coordinates within the Grinch cell of the original sprites.png master.
SIZE = (510, 505)
PELVIS = (174, 336)
NECK = (281, 200)
SHOULDER = (287, 240)
ELBOW = (315, 280)
NEAR_ELBOW = (184, 240)
FAR_LEG = ((135, 336), (132, 389), (85, 410))
NEAR_LEG = ((198, 350), (258, 369), (278, 419))

# Body tilt, near/far ankle offsets from hips, near forearm tilt, far shoulder/elbow tilt.
POSES = (
    (-3, (58, 60), (-66, 59), 35, -24, -14),    # Contact A
    (1, (-13, 83), (10, 56), 12, -5, 6),      # Passing A
    (-3, (-79, 58), (74, 51), -35, 21, 18),   # Contact B
    (1, (25, 57), (-10, 83), -10, 5, 10),     # Passing B
    (-14, (45, 48), (-45, 71), -28, -39, -16), # Takeoff
    (-22, (-4, 97), (25, 98), 23, 39, 24),    # Idle
    (2, (39, 30), (-3, 42), -38, -42, 7),     # Apex
    (-9, (48, 68), (24, 79), -14, 8, 11),     # Landing
    (12, (33, 52), (5, 65), 2, 7, 12),        # Begin duck
    (39, (46, 43), (17, 51), -20, -8, 17),    # Low duck
    (41, (40, 45), (15, 52), -14, -3, 11),    # Hold
    (18, (32, 45), (-4, 59), 8, 14, 20),      # Recover
)


def segment(source, outline):
    mask = Image.new("L", SIZE)
    ImageDraw.Draw(mask).polygon(outline, fill=255)
    cutout = source.copy()
    cutout.putalpha(ImageChops.multiply(source.getchannel("A"), mask.filter(ImageFilter.GaussianBlur(1.4))))
    return cutout


def rotation(angle):
    return cos(angle), sin(angle)


def rotate_point(point, pivot, anchor, angle):
    c, s = rotation(angle)
    x, y = point[0] - pivot[0], point[1] - pivot[1]
    return anchor[0] + x * c - y * s, anchor[1] + x * s + y * c


def paint_part(frame, part, pivot, anchor, angle):
    c, s = rotation(angle)
    x, y = pivot
    u, v = anchor
    frame.alpha_composite(part.transform(
        frame.size, Image.Transform.AFFINE, (c, s, x - c*u - s*v, -s, c, y + s*u - c*v),
        Image.Resampling.BICUBIC))


def angle_between(a, b):
    return atan2(b[1] - a[1], b[0] - a[0])


def leg(frame, parts, joints, hip, reach, heel):
    h, k, a = joints
    upper_len = hypot(k[0] - h[0], k[1] - h[1])
    lower_len = hypot(a[0] - k[0], a[1] - k[1])
    dx, dy = reach
    distance = hypot(dx, dy)
    ux, uy = dx / distance, dy / distance
    distance = min(distance, upper_len + lower_len - 1)
    along = (upper_len**2 - lower_len**2 + distance**2) / (2 * distance)
    bend = sqrt(max(0, upper_len**2 - along**2))
    knee = hip[0] + along*ux + bend*uy, hip[1] + along*uy - bend*ux
    ankle = hip[0] + distance*ux, hip[1] + distance*uy
    thigh, shin, foot = parts
    paint_part(frame, thigh, h, hip, angle_between(hip, knee) - angle_between(h, k))
    paint_part(frame, shin, k, knee, angle_between(knee, ankle) - angle_between(k, a))
    paint_part(frame, foot, a, ankle, radians(heel))


def grinch_poses(master):
    with Image.open(master) as source:
        rgb = source.convert("RGB").crop((1026, 0, 1536, 505))
    source = rgb.convert("RGBA")
    keyed = []
    for red, green, blue in rgb.getdata():
        spill = blue - max(red, green)
        alpha = round(255 * max(0, min(1, (90 - spill) / 66)))
        keyed.append((red, green, min(blue, max(red, green) + 18) if spill > 22 else blue, alpha))
    source.putdata(keyed)

    head = segment(source, [(155,0),(429,0),(429,184),(333,205),(305,204),(263,207),(236,198),(150,193)])
    torso = segment(source, [(96,245),(156,240),(173,220),(236,199),(262,185),(287,195),
                            (313,224),(300,247),(272,302),(255,341),(229,358),(215,370),
                            (152,377),(95,367),(73,312)])
    # Replace the torso pixels occupied by the old hand with donor felt from the coat.
    donor = ImageOps.fit(source.crop((239, 248, 270, 274)), (61, 55), Image.Resampling.LANCZOS)
    mask = Image.new("L", donor.size)
    ImageDraw.Draw(mask).ellipse((1, 1, 59, 53), fill=255)
    backdrop_alpha = torso.getchannel("A")
    torso.paste(donor, (182, 260), mask.filter(ImageFilter.GaussianBlur(4)))
    torso.putalpha(backdrop_alpha)
    near_arm = segment(source, [(162,222),(202,222),(207,249),(211,259),(225,259),
                                (249,284),(247,306),(219,319),(191,301),(180,269),(162,248)])
    far_upper = segment(source, [(276,227),(309,230),(325,262),(339,270),(338,289),
                                 (318,303),(293,288),(279,268)])
    far_lower = segment(source, [(306,264),(333,263),(343,257),(360,251),(371,231),(391,223),
                                 (417,230),(421,262),(389,283),(366,290),(341,302),(311,299)])
    far_parts = (
        segment(source, [(110,320),(170,334),(164,369),(151,406),(123,413),(106,398),(108,361)]),
        segment(source, [(111,373),(150,376),(154,401),(134,413),(88,433),(70,421),(73,404)]),
        segment(source, [(80,394),(102,402),(96,421),(107,432),(144,449),(140,471),(40,476),(43,418)]),
    )
    near_parts = (
        segment(source, [(175,328),(237,337),(267,352),(283,376),(273,392),(246,389),(217,379),(178,379)]),
        segment(source, [(240,355),(270,357),(287,382),(285,418),(274,431),(259,426),(255,397),(248,381)]),
        segment(source, [(270,403),(291,402),(317,391),(357,387),(359,411),(339,438),(288,462),(256,453),(257,419)]),
    )

    for body, near, far, near_tilt, far_tilt, elbow_tilt in POSES:
        angle = radians(body)
        # Extra margin contains poses with a fully extended arm or pointed foot.
        frame = Image.new("RGBA", (620, 605))
        anchor = PELVIS[0] + 55, PELVIS[1] + 62

        def on_body(point):
            return rotate_point(point, PELVIS, anchor, angle)

        arm_angle = angle + radians(far_tilt)
        shoulder = on_body(SHOULDER)
        elbow = rotate_point(ELBOW, SHOULDER, shoulder, arm_angle)
        foot_tilt = (near[0] - far[0]) * 0.15
        leg(frame, far_parts, FAR_LEG, on_body(FAR_LEG[0]), far, 8 - foot_tilt)
        paint_part(frame, far_upper, SHOULDER, shoulder, arm_angle)
        paint_part(frame, far_lower, ELBOW, elbow, arm_angle + radians(elbow_tilt))
        leg(frame, near_parts, NEAR_LEG, on_body(NEAR_LEG[0]), near, foot_tilt - 8)
        paint_part(frame, torso, PELVIS, anchor, angle)
        paint_part(frame, head, NECK, on_body(NECK), angle * 0.46)
        paint_part(frame, near_arm, NEAR_ELBOW, on_body(NEAR_ELBOW), angle + radians(near_tilt))
        yield frame.crop(frame.getchannel("A").getbbox())
