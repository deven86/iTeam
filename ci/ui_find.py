#!/usr/bin/env python3
"""Finds a control on the Android screen by its words (from a `uiautomator dump`) and prints where to press: "x y".
Usage: ui_find.py ui.xml "words" [which]   — exact match first, then "contains"; which = 0 first, 1 second, -1 last."""
import sys, re, xml.etree.ElementTree as ET
path, want = sys.argv[1], sys.argv[2]
which = int(sys.argv[3]) if len(sys.argv) > 3 else 0
try:
    root = ET.parse(path).getroot()
except Exception:
    sys.exit(2)
def spot(n):
    m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
    if not m:
        return None
    x1, y1, x2, y2 = map(int, m.groups())
    return ((x1 + x2) // 2, (y1 + y2) // 2) if x2 > x1 and y2 > y1 else None
# "@edit" = the text boxes on screen, top to bottom (a box's label is not always readable from outside).
if want == "@edit":
    boxes = [s for s in (spot(n) for n in root.iter("node") if n.get("class") == "android.widget.EditText") if s]
    if not boxes:
        sys.exit(1)
    x, y = boxes[which] if -len(boxes) <= which < len(boxes) else boxes[-1]
    print(x, y)
    sys.exit(0)
exact, part = [], []
for n in root.iter("node"):
    for label in (n.get("text") or "", n.get("content-desc") or "", n.get("hint") or ""):
        if not label:
            continue
        m = re.match(r"\[(\d+),(\d+)\]\[(\d+),(\d+)\]", n.get("bounds") or "")
        if not m:
            continue
        x1, y1, x2, y2 = map(int, m.groups())
        if x2 <= x1 or y2 <= y1:
            continue
        spot = ((x1 + x2) // 2, (y1 + y2) // 2)
        if label == want:
            exact.append(spot)
        elif want in label:
            part.append(spot)
found = exact or part
if not found:
    sys.exit(1)
try:
    x, y = found[which]
except IndexError:
    x, y = found[-1]
print(x, y)
