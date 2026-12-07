#!/usr/bin/env python3
"""ينزّل مكتبات الصفحة (خطوط/أيقونات/Firebase) جوّه web/vendor ويبني النسخة المحلية.

كل النسخ مثبّتة (pinned) عشان البناء يطلع زي بعضه في كل مرة.
"""
import os
import re
import subprocess
import sys
import urllib.request

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
VENDOR = os.path.join(ROOT, "web", "vendor")
FA_DIR = os.path.join(VENDOR, "fa")
CAIRO_DIR = os.path.join(VENDOR, "cairo")

FA_BASE = "https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.0"
FB_BASE = "https://www.gstatic.com/firebasejs/9.23.0"
CAIRO_CSS = "https://fonts.googleapis.com/css2?family=Cairo:wght@400;600;700;800;900&display=swap"
UA = ("Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 "
      "(KHTML, like Gecko) Chrome/120.0.0.0 Safari/537.36")


def get(url, path, headers=None):
    if os.path.exists(path) and os.path.getsize(path) > 0:
        return
    req = urllib.request.Request(url, headers=headers or {})
    with urllib.request.urlopen(req, timeout=60) as r, open(path, "wb") as f:
        f.write(r.read())


def main():
    os.makedirs(FA_DIR, exist_ok=True)
    os.makedirs(CAIRO_DIR, exist_ok=True)

    get(FA_BASE + "/css/all.min.css", os.path.join(FA_DIR, "all.min.css"))
    for w in ("fa-solid-900", "fa-regular-400", "fa-brands-400", "fa-v4compatibility"):
        get(FA_BASE + "/webfonts/%s.woff2" % w, os.path.join(FA_DIR, w + ".woff2"))

    for f in ("firebase-app-compat", "firebase-auth-compat", "firebase-firestore-compat"):
        get(FB_BASE + "/%s.js" % f, os.path.join(VENDOR, f + ".js"))

    raw_css_path = os.path.join(VENDOR, "cairo_raw.css")
    get(CAIRO_CSS, raw_css_path, {"User-Agent": UA})
    css = open(raw_css_path, encoding="utf-8").read()
    urls = sorted(set(re.findall(r"url\((https://fonts\.gstatic\.com/[^)]+\.woff2)\)", css)))
    if not urls:
        raise SystemExit("مفيش خطوط كايرو في ملف جوجل")
    for i, u in enumerate(urls):
        local = "cairo/c%d.woff2" % i
        get(u, os.path.join(VENDOR, "cairo", "c%d.woff2" % i), {"User-Agent": UA})
        css = css.replace(u, local)
    with open(os.path.join(VENDOR, "cairo.css"), "w", encoding="utf-8") as f:
        f.write(css)

    subprocess.check_call([sys.executable, os.path.join(ROOT, "tools", "inline_web.py")])


if __name__ == "__main__":
    main()
