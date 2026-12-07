#!/usr/bin/env python3
"""يبني نسخة الصفحة اللي جوّه التطبيق: كل حاجة محلية (من غير أي CDN).

بياخد web/index.html (المصدر) + web/vendor/* ويطلع
app/src/main/assets/web/index.html صفحة واحدة فيها كل حاجة inline،
عشان أول فتح ما يستناش أي حاجة من النت.
"""
import base64
import os
import re
import sys

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
SRC = os.path.join(ROOT, "web", "index.html")
VENDOR = os.path.join(ROOT, "web", "vendor")
OUT = os.path.join(ROOT, "app", "src", "main", "assets", "web", "index.html")


def read(path, mode="r"):
    with open(path, mode, **({} if "b" in mode else {"encoding": "utf-8"})) as f:
        return f.read()


def data_uri(path, mime):
    return "data:%s;base64,%s" % (mime, base64.b64encode(read(path, "rb")).decode("ascii"))


def inline_css_fonts(css, base_dir):
    """يحوّل أي url(...) لخط محلي لـ data URI، ويشيل صيغ ttf/woff القديمة."""
    css = re.sub(r',\s*url\([^)]*\.(ttf|woff)\)\s*format\("(truetype|woff)"\)', "", css)
    css = re.sub(r',\s*url\([^)]*\.(ttf|woff)\)', "", css)

    def repl(m):
        raw = m.group(1).strip().strip('"\'')
        if raw.startswith("data:"):
            return m.group(0)
        name = os.path.basename(raw)
        for cand in (os.path.join(base_dir, name),
                     os.path.join(base_dir, "fa", name),
                     os.path.join(base_dir, "cairo", name)):
            if os.path.exists(cand):
                return "url(%s)" % data_uri(cand, "font/woff2")
        raise SystemExit("خط مش موجود: " + raw)

    return re.sub(r"url\(([^)]+)\)", repl, css)


def prune_icon_fonts(css):
    """الصفحة بتستخدم fa-solid بس، فبنشيل عائلات الأيقونات اللي مش مستخدمة —
    نفس ملفات الخطوط كانت بتتحط في الصفحه ٣ و٤ مرات، وده كان بيضخّمها ~١ ميجا."""
    blocks = re.findall(r"@font-face\{[^}]*\}", css)
    if not blocks:
        return css
    keep = []
    for b in blocks:
        fam = re.search(r"font-family:\s*'?([^;']+)", b)
        wt = re.search(r"font-weight:\s*([^;]+)", b)
        name = (fam.group(1) if fam else "").strip().strip('"')
        weight = (wt.group(1) if wt else "").strip()
        if name == "Font Awesome 6 Free" and weight == "900":
            keep.append(b)
    if not keep:
        return css
    out = css
    for b in blocks:
        if b not in keep:
            out = out.replace(b, "", 1)
    return out


def main():
    html = read(SRC)

    tw = read(os.path.join(VENDOR, "tailwind.css"))
    fa = inline_css_fonts(prune_icon_fonts(read(os.path.join(VENDOR, "fa", "all.min.css"))), os.path.join(VENDOR, "fa"))
    cairo = inline_css_fonts(read(os.path.join(VENDOR, "cairo.css")), os.path.join(VENDOR, "cairo"))

    app_js = read(os.path.join(VENDOR, "firebase-app-compat.js"))
    auth_js = read(os.path.join(VENDOR, "firebase-auth-compat.js"))
    fs_js = read(os.path.join(VENDOR, "firebase-firestore-compat.js"))

    pairs = [
        ('<script src="https://cdn.jsdelivr.net/npm/@tailwindcss/browser@4"></script>',
         "<style>\n" + tw + "\n</style>"),
        ('<link rel="stylesheet" href="https://cdnjs.cloudflare.com/ajax/libs/font-awesome/6.4.0/css/all.min.css">',
         "<style>\n" + fa + "\n</style>"),
        ('<link href="https://fonts.googleapis.com/css2?family=Cairo:wght@400;600;700;800;900&display=swap" rel="stylesheet">',
         "<style>\n" + cairo + "\n</style>"),
        ('<script src="https://www.gstatic.com/firebasejs/9.23.0/firebase-app-compat.js"></script>',
         "<script>\n" + app_js + "\n</script>"),
        ('<script src="https://www.gstatic.com/firebasejs/9.23.0/firebase-auth-compat.js"></script>',
         "<script>\n" + auth_js + "\n</script>"),
        ('<script src="https://www.gstatic.com/firebasejs/9.23.0/firebase-firestore-compat.js"></script>',
         "<script>\n" + fs_js + "\n</script>"),
    ]
    for old, new in pairs:
        if old not in html:
            raise SystemExit("مش لاقي الوسم في الصفحة: " + old[:70])
        html = html.replace(old, new, 1)

    # ما يفضلش أي طلب خارجي في الصفحة (src/href/url)
    leftover = re.findall(r'(?:src|href)="(https?://[^"]+)"', html)
    leftover += re.findall(r'url\((https?://[^)]+)\)', html)
    if leftover:
        raise SystemExit("فاضل روابط خارجية: %r" % leftover[:5])

    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w", encoding="utf-8") as f:
        f.write(html)
    print("ok:", OUT, len(html.encode("utf-8")), "bytes, zero external refs")


if __name__ == "__main__":
    main()
