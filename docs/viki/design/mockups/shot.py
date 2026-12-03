import sys
from playwright.sync_api import sync_playwright
src, out = sys.argv[1], sys.argv[2]
w = int(sys.argv[3]) if len(sys.argv)>3 else 1080
h = int(sys.argv[4]) if len(sys.argv)>4 else 2400
with sync_playwright() as p:
    b = p.chromium.launch(executable_path="/usr/local/bin/chromium", args=["--no-sandbox"])
    pg = b.new_page(viewport={"width":w,"height":h}, device_scale_factor=1)
    pg.goto("file://"+src)
    pg.wait_for_timeout(400)
    print("scrollHeight", pg.evaluate("document.documentElement.scrollHeight"),
          "screen", pg.evaluate("document.querySelector('.screen').getBoundingClientRect().height"))
    pg.screenshot(path=out)
    b.close()
