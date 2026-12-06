"""Turns the SetupGuideShots PNGs into the setup guide's WebP assets (app/src/main/assets/setup_guide).

  ./gradlew :app:testDebugUnitTest --tests '*SetupGuideShots' -Pshots=/tmp/guide_shots
  python3 tools/setup_guide_assets.py /tmp/guide_shots app/src/main/assets/setup_guide
"""
import sys, os
from PIL import Image

src, dst = sys.argv[1], sys.argv[2]
os.makedirs(dst, exist_ok=True)
# name -> (source png, crop box top..bottom in pixels, or None for the whole image)
PLAN = {
    "01_welcome": ("01_welcome.png", None),
    "02_maps_make": ("02_maps_tall.png", (0, 1500)),
    "03_maps_paste": ("02_maps_tall.png", (1500, 3000)),
    "04_flight": ("04_flight.png", None),
    "05_lounges": ("05_lounges.png", None),
    "06_alerts": ("06_alerts.png", None),
    "07_sheet": ("07_sheet.png", None),
    "08_done": ("08_done.png", None),
    "09_planner": ("09_planner_tall.png", (0, 1800)),
    "10_import": ("10_import_tall.png", (0, 900)),
}
for name, (png, box) in PLAN.items():
    im = Image.open(os.path.join(src, png)).convert("RGB")
    if box:
        im = im.crop((0, box[0], im.width, min(box[1], im.height)))
    out = os.path.join(dst, name + ".webp")
    im.save(out, "WEBP", quality=80, method=6)
    print(name, im.size, os.path.getsize(out))
