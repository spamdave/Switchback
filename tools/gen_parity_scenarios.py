"""Generates hike scenarios for the trail-network parity test.

Hikes are in local metres (x east, y south), one fix a second at 1.2 m/s. tools/proto_net.js runs
them through the prototype to produce the expected networks.
usage: python3 tools/gen_parity_scenarios.py > engine/src/test/resources/parity/scenarios.json
"""
import json, math

DAY = 86_400_000
state = {"day": 0, "seed": 12345}

def rnd():
    # Deterministic LCG so the fixture never changes.
    state["seed"] = (state["seed"] * 1103515245 + 12345) % 2**31
    return state["seed"] / 2**31

def hike(*wps, bw=lambda d: False, elev=lambda d: 100.0, has_alt=True, marks=(), stubs=(), noise=0.0, speed=1.2):
    pts, t, walked = [], 0.0, 0.0
    for (ax, ay), (bx, by) in zip(wps, wps[1:]):
        length = math.hypot(bx - ax, by - ay)
        steps = int(length / speed)
        for s in range(steps):
            f = s / steps
            d = walked + f * length
            nx = (rnd() - .5) * 2 * noise
            ny = (rnd() - .5) * 2 * noise
            pts.append([round(ax + (bx - ax) * f + nx, 3), round(ay + (by - ay) * f + ny, 3), t, round(elev(d), 2), bool(bw(d))])
            t += 1
        walked += length
    lx, ly = wps[-1]
    pts.append([lx, ly, t, round(elev(walked), 2), bool(bw(walked))])
    state["day"] += 1
    return {"id": f"h{state['day']}", "date": state["day"] * DAY, "hasAlt": has_alt, "pts": pts,
            "marks": [list(m) for m in marks], "stubs": [list(s) for s in stubs]}

def wiggle(x0, y0, x1, y1, n=8, amp=25.0):
    """A trail-like polyline with gentle bends, deterministic per call."""
    pts = [(x0, y0)]
    for k in range(1, n):
        f = k / n
        dx, dy = x1 - x0, y1 - y0
        l = math.hypot(dx, dy)
        off = math.sin(f * math.pi * 2 + x0 * .01) * amp
        pts.append((x0 + dx * f - dy / l * off, y0 + dy * f + dx / l * off))
    pts.append((x1, y1))
    return pts

S = {}
S["line"] = [hike((0, 0), (500, 0))]
S["repeat"] = [hike((0, 0), (500, 0)), hike((0, 3), (500, 3))]
S["tee"] = [hike((0, 0), (600, 0)), hike((0, 0), (300, 0), (300, -400))]
S["crossing"] = [hike((0, 0), (600, 0)), hike((300, 300), (300, -300))]
S["outback"] = [hike((0, 0), (400, 0), (400, 2), (0, 2))]
S["loop"] = [hike((0, 0), (200, 0), (200, 200), (0, 200), (0, 5), (60, 5))]
S["bushwhack"] = [hike((0, 0), (600, 0), bw=lambda d: d > 300)]
S["mark"] = [hike((0, 0), (600, 0), marks=[(250, 1)])]
S["stubs"] = [hike((0, 0), (600, 0), stubs=[(300, 0, 0), (300, 0, 90)])]
S["climb"] = [hike((0, 0), (400, 0), elev=lambda d: 100 + d / 4)]
S["noalt"] = [hike((0, 0), (400, 0), elev=lambda d: d, has_alt=False)]
# A small real-looking area: noisy GPS, bends, repeats, a side trail, a crossing, a loop and marks.
main = wiggle(0, 0, 1500, 200)
side = wiggle(700, 60, 900, -700, amp=15)
S["area"] = [
    hike(*main, noise=4, elev=lambda d: 300 + 40 * math.sin(d / 200)),
    hike(*reversed(main), noise=4, elev=lambda d: 300 + 40 * math.sin(d / 200)),
    hike(*main[:5], *side[1:], noise=5, elev=lambda d: 300 + d / 10, marks=[(side[0][0], side[0][1])]),
    hike(*wiggle(1100, 500, 1000, -400, amp=10), noise=4, stubs=[(900, -700, 45)]),
    hike((200, 300), (500, 300), (500, 600), (200, 600), (200, 310), (260, 310), noise=3),
]

print(json.dumps({k: {"hikes": v} for k, v in S.items()}))
