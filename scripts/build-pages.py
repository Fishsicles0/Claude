#!/usr/bin/env python3
"""Builds the multi-page site.

Each file in site-src/pages/*.html starts with a small header block:

    title: Features
    description: Every mod in Evade Client...
    nav: features
    ---
    <page body html>

and is wrapped in the shared layout below (head, nav, footer, toast, scripts), then written to
site/<name>.html. Cloudflare serves /features from features.html, so links use clean URLs.
"""
import functools
import hashlib
import html
import json
import urllib.parse
import random
import pathlib
import re
import shutil
import sys

ROOT = pathlib.Path(__file__).resolve().parent.parent
SRC = ROOT / "site-src" / "pages"
OUT = ROOT / "site"
SITE = "https://evadeclient.com"

NAV = [("home", "/", "Home"), ("features", "/features", "Features"), ("clips", "/clips", "Clips"), ("download", "/download", "Download"),
       ("docs", "/docs", "Docs"), ("changelog", "/changelog", "Changelog"), ("showcase", "/showcase", "Showcase"),
       ("guides", "/guides", "Guides"), ("faq", "/faq", "FAQ"), ("shop", "/shop", "Cosmetics")]
# The desktop nav bar, in order (see page()).
NAV_BAR = ["features", "shop", "clips", "docs", "changelog"]
# The shop isn't open yet: its nav link carries a "Soon" pill. Set to False when the shop opens.
SHOP_SOON = False   # every cosmetic is free (3.2): no shop to open
if SHOP_SOON:
    NAV[-1] = ("shop", "/shop", 'Shop <span class="nav-soon">Soon</span>')

LOGO = ('<img src="/assets/logo-mark.svg" alt="" width="32" height="32">'
        '<span><span class="wordmark">EVADE</span> <span class="logo-tag">CLIENT</span></span>')

LAYOUT = """<!doctype html>
<html lang="en">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>{title}</title>
<meta name="description" content="{description}">
{robots}<meta name="theme-color" content="#0b0708">
<meta name="color-scheme" content="dark">
{index_meta}
<meta property="og:type" content="website">
<meta property="og:site_name" content="Evade Client">
<meta property="og:title" content="{title}">
<meta property="og:description" content="{description}">
<meta property="og:url" content="{url}">
<meta property="og:image" content="{site}{og_img}?v={og_key}">
<meta property="og:image:type" content="{og_type}">
<meta property="og:image:width" content="1200">
<meta property="og:image:height" content="630">
<meta property="og:image:alt" content="{og_alt}">
<meta name="twitter:card" content="summary_large_image">
<meta name="twitter:image" content="{site}{og_img}?v={og_key}">
<meta name="twitter:image:alt" content="{og_alt}">
<link rel="icon" href="/favicon.svg" type="image/svg+xml">
<link rel="icon" href="/favicon-32.png" sizes="32x32" type="image/png">
<link rel="apple-touch-icon" href="/apple-touch-icon.png">
<link rel="alternate" type="application/rss+xml" title="Evade Client changelog" href="/changelog.xml">
<link rel="manifest" href="/site.webmanifest">
<link rel="preload" href="/assets/font-montserrat-italic.woff2" as="font" type="font/woff2" crossorigin>
<link rel="preload" href="/assets/font-montserrat.woff2" as="font" type="font/woff2" crossorigin>
<link rel="stylesheet" href="/assets/site.css?v={css_key}">{page_css}
<script>(function(d,n){{d.classList.add("js");var u=n.userAgent,p=(n.userAgentData&&n.userAgentData.platform)||n.platform||"",m=/Mac/i.test(p)||/Macintosh/.test(u);d.dataset.os=/iPhone|iPad|iPod|Android/i.test(u)||(m&&n.maxTouchPoints>1)?"phone":m?"mac":/Linux|X11/i.test(p+u)?"linux":"windows"}})(document.documentElement,navigator)</script>
</head>
<body data-page="{nav}">
<a class="sr-only skip" href="#main">Skip to content</a>

<nav class="top" id="top">
  <div class="wrap nav-in">
    <a href="/" class="logo" aria-label="Evade Client home">{logo}</a>
    <div class="nav-links">
{links}
    </div>
    <div class="nav-right">
      <a href="/changelog" class="nav-ver" title="What's new in v{version}">v{version}</a>
      <button class="nav-search" type="button" id="searchBtn" aria-label="Search the site, Ctrl K" aria-keyshortcuts="Control+K Meta+K" aria-haspopup="dialog"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" aria-hidden="true"><circle cx="11" cy="11" r="7"/><path d="m20 20-3.5-3.5"/></svg><span class="nav-search-k" aria-hidden="true">Ctrl K</span></button>
      <a href="/download" class="btn btn-red btn-sm"{dl_current}>Download</a>
      <button class="burger" id="burger" aria-label="Open menu" aria-expanded="false" aria-controls="mobileMenu"><span></span></button>
    </div>
  </div>
  <div class="mobile-menu" id="mobileMenu">
{mobile_links}
    <div class="mm-more">
      <button type="button" class="mm-search" data-open-search>Search the site</button>
      <a href="/discord">Discord</a>
    </div>
    <a href="/download" class="btn btn-red btn-lg mm-dl">Download Evade</a>
  </div>
</nav>

<main id="main">
{body}
</main>

<footer>
  <div class="wrap foot">
    <div>
      <a href="/" class="logo" aria-label="Evade Client home">{logo}</a>
      <p class="foot-say">Every mod, every cosmetic, every FPS setting. Free now, free later.</p>
      <p class="foot-legal">NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT. Minecraft is a trademark of Mojang Studios. Always follow the rules of the servers you play on.</p>
    </div>
    <div class="foot-cols">
      <div><h2 class="foot-h">Client</h2><a href="/features">Features</a><a href="/showcase">Showcase</a><a href="/docs">Docs</a><a href="/changelog">Changelog</a></div>
      <div><h2 class="foot-h">Get Evade</h2><a href="/download">Download</a><a href="/guides/install-help">Install help</a><a href="/download#verify">Check a download</a><a href="/clips">Evade Clips</a></div>
      <div><h2 class="foot-h">Cosmetics</h2><a href="/#wardrobe">Try them on in 3D</a><a href="/shop">All cosmetics</a><a href="/press">Press kit</a></div>
      <div><h2 class="foot-h">Help</h2><a href="/guides">Guides</a><a href="/faq">FAQ</a><a href="/faq#update">Updating</a><a href="/servers">Servers</a><a href="/discord">Discord</a><a href="mailto:privacy@evadeclient.com">Contact</a></div>
    </div>
  </div>
  <div class="wrap foot-bottom"><span>&copy; 2026 Evade Client &middot; Made by the Evade Team &middot; <a href="mailto:privacy@evadeclient.com">privacy@evadeclient.com</a> &middot; <a href="/privacy">Privacy</a></span><span>v{version} &middot; Minecraft {mc} &middot; Fabric</span></div>
</footer>

<div class="toast" id="toast" role="status" aria-live="polite"><span id="toastText">Download started. Open it and click <b>Install</b>.</span></div>
<script src="/assets/site.js?v={js_key}" defer onerror="document.documentElement.classList.remove('js')"></script>
</body>
</html>
"""


ACTIVE = ' class="on" aria-current="page"'



def mc_list(ver):
    """The Minecraft versions the full client is built for, newest first: "26.3 and 1.21.11". The smaller 1.8.9 client
    ("lite") is left out: the pages say what it has where they name it."""
    others = sorted((v for v, b in (ver.get("versions") or {}).items() if not b.get("lite")), key=lambda v: [int(x) for x in v.split(".")], reverse=True)
    allv = sorted(set(others + [ver["minecraft"]]), key=lambda v: [int(x) for x in v.split(".")], reverse=True)
    return " and ".join([", ".join(allv[:-1]), allv[-1]]) if len(allv) > 1 else allv[0]


def mc_range(ver):
    """The same versions in a few words, for lines where the whole list is too long to read: "1.20.1 to 26.4.1"."""
    v = re.split(r", | and ", mc_list(ver))
    return f"{v[-1]} to {v[0]}" if len(v) > 2 else mc_list(ver)


def mod_jars(ver):
    """The download page's "Just the mod" links: one small button per Minecraft version, newest first, the smaller 1.8.9 last."""
    jars = [(mc, b["file"], b.get("size", ""), bool(b.get("lite"))) for mc, b in (ver.get("versions") or {}).items()]
    jars.append((ver["minecraft"], "downloads/evade-client-latest.jar", ver["size"], False))
    jars.sort(key=lambda j: [int(x) for x in j[0].split(".")], reverse=True)
    return "".join(f'<li><a href="/{f}" download><b><span class="sr-only">Evade for Minecraft </span>{mc}</b><span>{mb(size)}</span></a></li>'
                   for mc, f, size, lite in jars)


def mod_rows(ver, lite=False):
    """Checksum lines for the builds of Evade for other Minecraft versions ("versions")."""
    sums = []
    for mc, b in sorted((ver.get("versions") or {}).items(), key=lambda kv: [int(x) for x in kv[0].split(".")], reverse=True):
        if bool(b.get("lite")) != lite:
            continue  # the smaller builds stand below the full ones
        f = b["file"]; name = f.rsplit("/", 1)[-1]; sid = "sha-mod-" + mc.replace(".", "-")
        sums.append(f'    <div class="sum"><b>{name}<small>Evade Client v{b["version"]} for Minecraft {mc}</small></b><code id="{sid}">{b["sha256"]}</code><button class="copy" data-copy="#{sid}">Copy</button></div>')
    return "".join(r + "\n" for r in sums)



def page(name: str, meta: dict, body: str, ver: dict, keys: dict) -> str:
    nav = meta.get("nav", "home")
    # Download is the red button beside the links (and at the foot of the phone menu), so it isn't listed twice.
    # The desktop bar keeps five links (the logo is Home; Showcase and FAQ are in the footer and the phone menu),
    # so it reads at a glance. The phone menu lists every page.
    links = "\n".join(
        f'      <a href="{href}"{ACTIVE if key == nav else ""}>{label}</a>'
        for key, href, label in sorted((n for n in NAV if n[0] in NAV_BAR), key=lambda n: NAV_BAR.index(n[0])))
    mobile = "\n".join(
        f'    <a href="{href}"{ACTIVE if key == nav else ""}>{label}</a>'
        for key, href, label in NAV if key != "download")
    path = "/" if name == "index" else f"/{name}"
    title = meta["title"] if name == "index" else f'{meta["title"]} · Evade Client'
    og_alt = f'Evade Client: free, server-safe quality of life for Minecraft {mc_range(ver)}'
    # The error page must not be indexed or claim a canonical URL of its own; every other page names its address.
    index_meta = ('<meta name="robots" content="noindex">' if name == "404"
                  else f'<link rel="canonical" href="{SITE + path}">')
    if name == "index":
        index_meta += "\n" + software_ld(ver) + "\n" + site_ld()
    elif name == "faq":
        index_meta += "\n" + faq_ld(body)
    elif name == "download":
        index_meta += "\n" + software_ld(ver, SITE + "/download")
    # A page can pick its own share picture (1200x630 PNG or JPEG under site/assets) with an "image:" header line;
    # mod pages use their card from scripts/build-og-image.py when it exists.
    og_img = meta.get("image", "/assets/og.png")
    if not (OUT / og_img.lstrip("/")).is_file():
        og_img = "/assets/og.png"
    og_alt = meta.get("image_alt", og_alt)
    og_type = "image/jpeg" if og_img.endswith(".jpg") else "image/png"
    keys = dict(keys, og_key=file_key(OUT / og_img.lstrip("/")))
    # A page's own stylesheets ("css: home.css sim.css" in its header), linked in the head so nothing jumps when they arrive.
    page_css = "".join(f'\n<link rel="stylesheet" href="/assets/{f}?v={file_key(OUT / "assets" / f)}">' for f in meta.get("css", "").split())
    return LAYOUT.format(index_meta=index_meta, page_css=page_css, og_img=og_img, og_type=og_type,
        title=html.escape(title), description=html.escape(meta["description"]), url=SITE + path, site=SITE,
        nav=nav, logo=LOGO, links=links, mobile_links=mobile, dl_current=' aria-current="page"' if nav == "download" else "", version=ver["version"], mc=mc_range(ver),
        og_alt=html.escape(og_alt), body=body.strip(),
        robots=f'<meta name="robots" content="{html.escape(meta["robots"])}">\n' if meta.get("robots") else "", **keys)


# ---------- the mod catalogue, read straight from the client source ----------

JAVA = ROOT / "src" / "main" / "java" / "net" / "evadeclient"
MODULES = JAVA / "module"

# Category enum key -> label on the site. Sorting follows this order; CLIENT (the Settings page) is left out.
# The features page's "All" list follows the filter chips (HUD, Visuals, Controls, Server-facing, Misc), with the
# headline mods first so the first cards a visitor sees are the ones most people install Evade for.
CATEGORY_ORDER = ["HUD", "VISUALS", "MODS", "SERVER", "MISC"]
FEATURED = ["Zoom", "Freelook", "World Map", "Replay", "Clips", "Keystrokes", "Cooldowns", "Crosshair", "Waypoints",
            "Performance"]
CATEGORY_LABEL = {"SERVER": "Server-facing", "VISUALS": "Visuals", "HUD": "HUD", "MODS": "Controls", "MISC": "Misc"}

SETTING_TYPES = ("NumberSetting", "BooleanSetting", "ModeSetting", "ColorSetting", "KeySetting", "StringSetting", "ItemListSetting")
# `new ModeSetting(` and fully qualified `new net.evadeclient.setting.ModeSetting(` alike.
SETTING_START = re.compile(r"\bnew\s+(?:[\w.]+\.)?(" + "|".join(SETTING_TYPES) + r")\s*\(")
STRING_LIT = re.compile(r'"((?:[^"\\\n]|\\.)*)"')


def warn(msg: str) -> None:
    print(f"warning: {msg}", file=sys.stderr)


def strip_comments(src: str) -> str:
    """Java source without // and /* */ comments (string and char literals are left alone)."""
    out, i, n = [], 0, len(src)
    while i < n:
        c = src[i]
        if c in "\"'":
            j = i + 1
            while j < n and src[j] != c and src[j] != "\n":
                j += 2 if src[j] == "\\" else 1
            out.append(src[i:j + 1]); i = j + 1
        elif src.startswith("//", i):
            j = src.find("\n", i)
            i = n if j < 0 else j
        elif src.startswith("/*", i):
            j = src.find("*/", i + 2)
            out.append(" "); i = n if j < 0 else j + 2
        else:
            out.append(c); i += 1
    return "".join(out)


def balanced(src: str, i: int):
    """For src[i] == '(', the text between it and its matching ')' and the index just past that ')'."""
    depth, j, n = 0, i, len(src)
    while j < n:
        c = src[j]
        if c in "\"'":
            k = j + 1
            while k < n and src[k] != c:
                k += 2 if src[k] == "\\" else 1
            j = k
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth == 0:
                return src[i + 1:j], j + 1
        j += 1
    return src[i + 1:], n


def split_top(inner: str) -> list:
    """Arguments of a call, split on the commas that aren't inside quotes or brackets."""
    out, cur, depth, i, n = [], [], 0, 0, len(inner)
    while i < n:
        c = inner[i]
        if c in "\"'":
            k = i + 1
            while k < n and inner[k] != c:
                k += 2 if inner[k] == "\\" else 1
            cur.append(inner[i:k + 1]); i = k + 1
            continue
        if c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
        if c == "," and depth == 0:
            out.append("".join(cur).strip()); cur = []
        else:
            cur.append(c)
        i += 1
    if "".join(cur).strip():
        out.append("".join(cur).strip())
    return out


def unescape(s: str) -> str:
    return re.sub(r"\\(u[0-9a-fA-F]{4}|.)",
                  lambda m: chr(int(m.group(1)[1:], 16)) if m.group(1)[0] == "u" and len(m.group(1)) == 5
                  else {"n": "\n", "t": "\t"}.get(m.group(1), m.group(1)), s)


def java_string(expr: str):
    """The value of a string literal, or of literals joined with +; None for anything else."""
    expr = expr.strip()
    parts = [p.strip() for p in split_plus(expr)]
    if not parts or not all(STRING_LIT.fullmatch(p) for p in parts):
        return None
    return "".join(unescape(STRING_LIT.fullmatch(p).group(1)) for p in parts)


def split_plus(expr: str) -> list:
    out, cur, q, i = [], "", False, 0
    while i < len(expr):
        c = expr[i]
        if c == "\\" and q:
            cur += expr[i:i + 2]; i += 2
            continue
        if c == '"':
            q = not q
        if c == "+" and not q:
            out.append(cur); cur = ""
        else:
            cur += c
        i += 1
    out.append(cur)
    return out


def statement_end(src: str, i: int) -> int:
    """Index of the `;` that ends the statement running from src[i], skipping quotes and brackets; or of the bracket
    that closes the one it sits in (a `final` parameter), or len(src)."""
    depth, n = 0, len(src)
    while i < n:
        c = src[i]
        if c in "\"'":
            k = i + 1
            while k < n and src[k] != c:
                k += 2 if src[k] == "\\" else 1
            i = k
        elif c in "([{":
            depth += 1
        elif c in ")]}":
            depth -= 1
            if depth < 0:
                return i
        elif c == ";" and depth == 0:
            return i
        i += 1
    return n


FINAL_DECL = re.compile(r"\bfinal\s+(?:(?:static|transient|volatile)\s+)*")
TYPE_HEAD = re.compile(r"[\w.]+")


def mask_literals(src: str) -> str:
    """src with the inside of every string and char literal blanked out (same length), so a search for Java
    keywords doesn't land in a description."""
    out, i, n = list(src), 0, len(src)
    while i < n:
        c = src[i]
        if c in "\"'":
            k = i + 1
            while k < n and src[k] != c and src[k] != "\n":
                k += 2 if src[k] == "\\" else 1
            for p in range(i + 1, min(k, n)):
                out[p] = " "
            i = k + 1
        else:
            i += 1
    return "".join(out)


@functools.lru_cache(maxsize=None)
def constants(src: str) -> dict:
    """Every `final` variable in one source with its value: `static final String OFF = "Off", ON = "On";` gives both,
    `final String[] KINDS = {"A", "B"};` gives the array literal, `Map<String, X> M = ...` skips the type's comma.
    The first declaration of a name wins."""
    out = {}
    for m in FINAL_DECL.finditer(mask_literals(src)):
        t = TYPE_HEAD.match(src, m.end())
        if not t:
            continue
        i = t.end()
        while i < len(src) and src[i].isspace():
            i += 1
        if i < len(src) and src[i] == "<":  # generic type arguments, which can hold commas
            depth = 0
            while i < len(src):
                depth += {"<": 1, ">": -1}.get(src[i], 0)
                i += 1
                if depth == 0:
                    break
        while True:  # array brackets after the type
            k = i
            while k < len(src) and src[k].isspace():
                k += 1
            if not src.startswith("[", k):
                break
            close = src.find("]", k)
            if close < 0:
                break
            i = close + 1
        for decl in split_top(src[i:statement_end(src, i)]):
            d = re.fullmatch(r"([A-Za-z_]\w*)\s*=\s*(.+)", decl, re.S)
            if d and d.group(1) not in out:
                out[d.group(1)] = d.group(2).strip()
    return out


def resolve(expr: str, srcs: list, depth: int = 0) -> str:
    """Follows a constant (`static final ... NAME = ...`) or a no-argument method (`boolean x() { return ...; }`)
    to the literal it stands for, looking in the module's own source first, then in its base classes."""
    expr = expr.strip()
    if depth > 4:
        return expr
    m = re.fullmatch(r"(?:[\w.]+\.)?(\w+)\(\s*\)", expr)
    if m:
        pat = re.compile(r"\b[\w<>\[\]]+\s+" + m.group(1) + r"\s*\(\s*\)\s*\{\s*return\s+([^;]+);\s*\}")
        for s in srcs:
            hit = pat.search(s)
            if hit:
                return resolve(hit.group(1), srcs, depth + 1)
        return expr
    # An enum constant's label, such as Upscaler.Mode.EVADE.label: the first string the constant is built with.
    m = re.fullmatch(r"((?:\w+\.)*)([A-Z][A-Z0-9_]*)\.label", expr)
    if m:
        names = m.group(1).strip(".").split(".")
        owners = [CLASS_FILES[o] for o in names if o in CLASS_FILES]
        if not owners and names[-1]:  # Mode.EVADE.label inside Upscaler: the file that declares `enum Mode`
            owners = [f for f in CLASS_FILES.values() if re.search(r"\benum\s+" + names[-1] + r"\b", f.read_text())][:3]
        pat = re.compile(r"\b" + m.group(2) + r'\s*\(\s*("(?:[^"\\]|\\.)*")')
        for s in [strip_comments(f.read_text()) for f in owners] + srcs:
            hit = pat.search(s)
            if hit:
                return hit.group(1)
    m = re.fullmatch(r"(?:([\w.]+)\.)?([A-Za-z_]\w*)", expr)
    if m and expr not in ("true", "false", "null"):
        owner = (m.group(1) or "").split(".")[-1]  # Theme.PRESETS: also look in util/Theme.java
        more = [strip_comments(CLASS_FILES[owner].read_text())] if owner in CLASS_FILES else []
        for s in more + srcs:
            value = constants(s).get(m.group(2))
            if value is not None:
                return resolve(value, more + srcs if more else srcs, depth + 1)
    return expr


def array_items(expr: str, srcs: list, depth: int = 0):
    """The items of a String[] argument: an array literal, a constant holding one, or a small helper that puts one
    item in front of another array, such as `prepend("Local", ZONES)` or `withOff(KINDS)` (its body sets `out[0]`
    and copies the rest in with System.arraycopy). None for anything else."""
    expr = resolve(expr, srcs)
    arr = re.fullmatch(r"(?:new\s+String\s*\[\s*\]\s*)?\{(.*)\}", expr, re.S)
    if arr:
        return [resolve(x, srcs) for x in split_top(arr.group(1))]
    call = re.fullmatch(r"(?:[\w.]+\.)?(\w+)\s*\((.*)\)", expr, re.S)
    if not call or depth > 4:
        return None
    head = re.compile(r"\bstatic\s+String\s*\[\s*\]\s+" + call.group(1) + r"\s*\(([^)]*)\)\s*\{")
    for s in srcs:
        h = head.search(s)
        if not h:
            continue
        body = balanced(s, h.end() - 1)[0]
        params = [p.split()[-1] for p in split_top(h.group(1)) if p.split()]
        args = split_top(call.group(2))
        if len(params) != len(args):
            return None
        bind = dict(zip(params, args))
        sub = lambda e: bind.get(e.strip(), e.strip())
        first = re.search(r"\b(\w+)\s*\[\s*0\s*\]\s*=\s*([^;]+);", body)
        copy = first and re.search(r"System\.arraycopy\(\s*(\w+)\s*,\s*0\s*,\s*" + first.group(1) + r"\s*,\s*1\s*,", body)
        if not copy:
            return None
        rest = array_items(sub(copy.group(1)), srcs, depth + 1)
        return None if rest is None else [resolve(sub(first.group(2)), srcs)] + rest
    return None


def num(expr: str):
    try:
        v = float(re.sub(r"[fFdDlL]$", "", expr.replace("_", "")))
    except ValueError:
        return None
    return str(int(v)) if v == int(v) else f"{v:g}"


def color(expr: str):
    e = expr.replace("_", "").rstrip("lL")
    try:
        v = int(e, 16) if e.lower().startswith("0x") else int(e)
    except ValueError:
        return None
    return f"#{v & 0xFFFFFF:06X}"


def key_name(k: str) -> str:
    k = re.sub(r"^(?:[\w.]*\.)?mouseCode\((.*)\)$", r"\1", k.strip())  # KeySetting.mouseCode(GLFW_MOUSE_BUTTON_X)
    k = k.split(".")[-1]
    # GLFW names (GLFW_KEY_RIGHT_SHIFT) and Minecraft's InputConstants names (KEY_RSHIFT) read the same.
    k = re.sub(r"^(?:GLFW_)?KEY_", "", k)
    k = {"RSHIFT": "RIGHT_SHIFT", "LSHIFT": "LEFT_SHIFT", "RCONTROL": "RIGHT_CONTROL", "LCONTROL": "LEFT_CONTROL",
         "RALT": "RIGHT_ALT", "LALT": "LEFT_ALT", "RWIN": "RIGHT_SUPER", "LWIN": "LEFT_SUPER", "RETURN": "ENTER",
         "NUMPADENTER": "KP_ENTER", "PAGEUP": "PAGE_UP", "PAGEDOWN": "PAGE_DOWN", "CAPSLOCK": "CAPS_LOCK"}.get(k, k)
    if k in ("UNKNOWN", "-1"):
        return "None"
    k = re.sub(r"^(?:GLFW_)?MOUSE_BUTTON_", "GLFW_MOUSE_BUTTON_", k)
    if k.startswith("GLFW_MOUSE_BUTTON_"):
        button = k.replace("GLFW_MOUSE_BUTTON_", "").title()
        return {"Left": "Left Mouse Button", "Right": "Right Mouse Button", "Middle": "Middle Mouse Button"}.get(button, "Mouse " + button)
    return k.replace("_", " ").title()


def chained_calls(src: str, i: int):
    """The calls chained onto a setting, `new X(...).describe("...").hidden()` or `add(new X(...)).describe("...")`,
    as a {method: arguments} dict."""
    calls, n = {}, len(src)
    closed_add = False
    while True:
        j = i
        while j < n and src[j].isspace():
            j += 1
        if j < n and src[j] == ")" and not closed_add:  # the end of add(...): calls after it still apply
            k = j + 1
            while k < n and src[k].isspace():
                k += 1
            if k < n and src[k] == ".":
                closed_add, j = True, k
        if j >= n or src[j] != ".":
            return calls
        m = re.match(r"\.\s*(\w+)\s*\(", src[j:])
        if not m:
            return calls
        inner, i = balanced(src, j + m.end() - 1)
        calls[m.group(1)] = inner


HELPER_DEF = re.compile(r"\b(?:(?:private|protected|public|static|final)\s+)*(?:[\w.]+\.)?(" + "|".join(SETTING_TYPES)
                        + r")\s+(\w+)\s*\(([^()]*)\)\s*\{")


def substitute(expr: str, values: dict) -> str:
    """expr with each identifier in values replaced by its argument text (never inside string literals)."""
    out, i, n = [], 0, len(expr)
    while i < n:
        c = expr[i]
        if c in "\"'":
            k = i + 1
            while k < n and expr[k] != c:
                k += 2 if expr[k] == "\\" else 1
            out.append(expr[i:k + 1]); i = k + 1
        elif c.isalpha() or c == "_":
            k = i
            while k < n and (expr[k].isalnum() or expr[k] == "_"):
                k += 1
            word = expr[i:k]
            prev = expr[:i].rstrip()[-1:] if expr[:i].strip() else ""
            out.append(values[word] if word in values and prev != "." else word); i = k
        else:
            out.append(c); i += 1
    return "".join(out)


def setting_helpers(srcs: list) -> dict:
    """Methods that build a setting, `static NumberSetting percent(String name, String what) { return new
    NumberSetting(name, ...).describe(... + what); }`, as {method: (parameter names, setting expression)}. The
    expression is the `new XSetting(...)` with its chained calls, plus a `.describe(...)` made on it later."""
    helpers = {}
    for src in srcs:
        for m in HELPER_DEF.finditer(src):
            _, close = balanced(src.replace("{", "(").replace("}", ")"), m.end() - 1)
            body = src[m.end():close - 1]
            sm = SETTING_START.search(body)
            if not sm:
                continue
            inner, end = balanced(body, sm.end() - 1)
            calls = chained_calls(body, end)
            expr = f"new {sm.group(1)}({inner})"
            for name, args in calls.items():
                expr += f".{name}({args})"
            if "describe" not in calls:
                dm = re.search(r"\.\s*describe\s*\(", body[end:])
                if dm:
                    expr += f".describe({balanced(body, end + dm.end() - 1)[0]})"
            params = [p.split()[-1] for p in split_top(m.group(3)) if p.strip()]
            helpers.setdefault(m.group(2), (params, expr))
    return helpers


def expand_helpers(src: str, srcs: list) -> str:
    """src with each `add(helper(args))` written out as the `new XSetting(...)` the helper builds, so settings made
    through helpers (Sound Tweaks' volume sliders, Keystrokes' colours) are read like any other."""
    helpers = setting_helpers(srcs)
    if not helpers:
        return src
    pat = re.compile(r"\badd\s*\(\s*(" + "|".join(map(re.escape, helpers)) + r")\s*\(")
    out, pos = [], 0
    for m in pat.finditer(src):
        if m.start() < pos:
            continue
        params, expr = helpers[m.group(1)]
        inner, end = balanced(src, m.end() - 1)
        args = split_top(inner)
        if len(args) != len(params):
            continue
        out.append(src[pos:m.start()] + "add(" + substitute(expr, dict(zip(params, args))))
        pos = end
    return "".join(out) + src[pos:]


def scan_settings(src: str, srcs: list, where: str) -> list:
    """Every setting declared in one class: name, type, default and range or options, plus its description."""
    out = []
    src = expand_helpers(src, srcs)
    for m in SETTING_START.finditer(src):
        kind = m.group(1)
        inner, end = balanced(src, m.end() - 1)
        args = split_top(inner)
        name = java_string(args[0]) if args else None
        if name is None:
            continue
        calls = chained_calls(src, end)
        if "hidden" in calls:
            continue
        vals = [resolve(a, srcs) for a in args[1:]]
        st = {"name": name}
        try:
            if kind == "BooleanSetting":
                st |= {"type": "toggle", "default": {"true": "On", "false": "Off"}[vals[0]]}
            elif kind == "NumberSetting":
                d, lo, hi = (num(v) for v in vals[:3])
                if None in (d, lo, hi):
                    raise ValueError
                st |= {"type": "slider", "default": d, "min": lo, "max": hi}
            elif kind == "ModeSetting":
                opts = []
                for v in vals[1:]:
                    items = array_items(v, srcs)
                    opts += [java_string(x) for x in (items if items is not None else [v])]
                if java_string(vals[0]) is None or None in opts:
                    raise ValueError
                st |= {"type": "mode", "default": java_string(vals[0]), "options": opts}
            elif kind == "ColorSetting":
                c = color(vals[0])
                if c is None:
                    raise ValueError
                if c == "#000000" and num(vals[0]) == "0":  # 0 (no alpha) is "follow the theme", e.g. Keystrokes' colours
                    c = "Theme"
                st |= {"type": "color", "default": c}
            elif kind == "KeySetting":
                st |= {"type": "key", "default": key_name(vals[0])}
            elif kind in ("StringSetting", "ItemListSetting"):
                text = java_string(vals[0])
                pick = re.fullmatch(r"(\w+)\s*\[.*\]", vals[0].strip(), re.S)
                if text is None and pick:  # DEFAULTS[i] (Custom Text: one default per copy): the first copy's
                    items = array_items(pick.group(1), srcs)
                    text = java_string(items[0]) if items else None
                if text is None:
                    raise ValueError
                st |= {"type": "text", "default": text or "Empty"}
                hint = java_string(vals[1]) if len(vals) > 1 else None
                if hint:
                    st["hint"] = hint
        except (IndexError, KeyError, ValueError):
            warn(f"{where}: can't read the default of setting '{name}' ({kind}: {inner.strip()}); it is left off the site")
            continue
        desc = java_string(resolve(calls["describe"], srcs)) if "describe" in calls else None
        if desc:
            st["desc"] = desc
        out.append(st)
    return out


CLASS_FILES = {f.stem: f for f in JAVA.rglob("*.java")}


def class_chain(src: str) -> list:
    """The module's source followed by each base class's source, up to (not including) Module."""
    out, seen = [src], set()
    while True:
        m = re.search(r"\bclass\s+\w+(?:\s*<[^{]*?>)?\s+extends\s+([\w.]+)", src)
        parent = m.group(1).split(".")[-1] if m else None
        if not parent or parent == "Module" or parent in seen or parent not in CLASS_FILES:
            return out
        seen.add(parent)
        src = strip_comments(CLASS_FILES[parent].read_text())
        out.append(src)


def module_header(src: str):
    """(name, description, category key or None) from the module's super(...) call."""
    for m in re.finditer(r"\bsuper\s*\(", src):
        args = split_top(balanced(src, m.end() - 1)[0])
        if len(args) < 2:
            continue
        name, desc = java_string(resolve(args[0], [src])), java_string(resolve(args[1], [src]))
        if name is None or desc is None:
            continue
        cat = next((c.group(1) for a in args[2:] for c in [re.fullmatch(r"(?:[\w.]+\.)?Category\.([A-Z_]+)", a)] if c), None)
        return name, desc, cat
    return None


def load_new(ver: dict) -> set:
    """Classes the features page marks as New: site-src/new.json, which belongs to one x.y release."""
    path = ROOT / "site-src" / "new.json"
    if not path.exists():
        return set()
    data = json.loads(path.read_text())
    if series(data.get("version", "")) != series(ver["version"]):
        raise SystemExit(f"site-src/new.json lists what was new in v{data.get('version', '?')}, but the site is "
                         f"v{ver['version']}. Set its version to {ver['version']} and list the module classes added "
                         f"in this release (an empty list is fine).")
    return set(data["classes"])


def series(v: str) -> str:
    return ".".join(v.split(".")[:2])


# Modules that really have no settings to list (only buttons or status rows). Any other module that ends up with
# none is warned about: its settings are built in a way the extractor doesn't follow yet.
NO_SETTINGS = {"VoiceChat"}


def scan_mods(new: set) -> list:
    """Every registered module's name, description, category and settings."""
    registered = (MODULES / "ModuleManager.java").read_text()
    # A module registered only under a condition (`if (...) register(new X());`, e.g. the owner-only Auto Clicker)
    # isn't one every player gets, so the website never lists it.
    registered = re.sub(r"(?m)^\s*if\s*\(.*\bregister\(.*$", "", registered)
    mods = []
    for f in sorted(MODULES.rglob("*.java")):
        src = strip_comments(f.read_text())
        if re.search(r"\babstract\s+class\b", src):
            continue
        cls = f.stem
        numbered = re.search(r"register\(\s*new\s+(?:[\w.]+\.)?" + cls + r"\s*\(\s*\w+\s*\)\s*\)", registered)
        if not numbered and not re.search(r"register\(\s*new\s+(?:[\w.]+\.)?" + cls + r"\s*\(\s*\)\s*\)", registered):
            continue
        head = module_header(src)
        if numbered and not head:
            # several numbered copies (e.g. Custom Text 1-3): one entry, named without the number
            sm = re.search(r'\bsuper\s*\(\s*"([^"]+?)\s*"\s*\+\s*\w+\s*,', src)
            if sm:
                rest = split_top(balanced(src, src.index("(", sm.start()))[0])
                desc = java_string(resolve(rest[1], [src])) if len(rest) > 1 else None
                cat = next((c.group(1) for a in rest[2:] for c in [re.fullmatch(r"(?:[\w.]+\.)?Category\.([A-Z_]+)", a)] if c), None)
                if desc is not None:
                    head = (sm.group(1).strip(), desc, cat)
        if not head:
            continue
        name, desc, cat = head
        cat = cat or "HUD"  # HUD elements default to the HUD category
        if cat == "CLIENT":
            continue
        if cat not in CATEGORY_LABEL:
            raise SystemExit(f"{f.relative_to(ROOT)}: category {cat} has no label in build-pages.py CATEGORY_LABEL")
        srcs = class_chain(src)
        settings, seen = [], set()
        for s in srcs:  # own settings first, then the ones every HUD element inherits
            for st in scan_settings(s, srcs, cls):
                if st["name"] not in seen:
                    seen.add(st["name"]); settings.append(st)
        if not settings and cls not in NO_SETTINGS:
            warn(f"{cls}: no settings found for the site. If it really has none, add it to NO_SETTINGS in "
                 f"scripts/build-pages.py; otherwise teach the extractor how its settings are built")
        mods.append({"name": name, "desc": desc, "cat": CATEGORY_LABEL[cat], "slug": cat.lower(),
                     "settings": settings, "new": cls in new, "on": bool(re.search(r"(?m)^ {8}setEnabled\(true\);", src))})
    unknown = new - {f.stem for f in MODULES.rglob("*.java")}
    if unknown:
        warn(f"site-src/new.json names classes that don't exist: {', '.join(sorted(unknown))}")
    mods.sort(key=lambda x: (FEATURED.index(x["name"]) if x["name"] in FEATURED else len(FEATURED),
                             CATEGORY_ORDER.index(x["slug"].upper()), x["name"].lower()))
    return mods


# ---------- the changelog's newest feature release, for the home page's "New in" pill ----------

def news(ver: dict) -> dict:
    """The x.y.0 release of the current series, read from the changelog: its anchor and one line about it.
    The line is the entry's data-pill attribute if it has one (short enough for the pill), else its summary."""
    text = (SRC / "changelog.html").read_text()
    entries = []
    for m in re.finditer(r'<article\b([^>]*)>(.*?)</article>', text, re.S):
        attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
        vid = attrs.get("id", "")
        if not re.fullmatch(r"v\d+\.\d+\.\d+", vid):
            continue
        summary = re.search(r'<p class="rel-sum">(.*?)</p>', m.group(2), re.S)
        entries.append((vid, attrs.get("data-pill") or (summary.group(1).strip() if summary else "")))
    current = [e for e in entries if series(e[0][1:]) == series(ver["version"])]
    if not current:
        raise SystemExit(f"changelog.html has no entry for v{series(ver['version'])}.x yet (looking for "
                         f'<article ... id="v{ver["version"]}">). Add one before building the site.')
    vid, line = current[-1]  # the oldest entry of the series: its x.y.0 release
    if not line:
        raise SystemExit(f"changelog.html: the {vid} entry needs a <p class=\"rel-sum\"> summary or a data-pill")
    return {"{{NEWS_ID}}": vid, "{{NEWS_SERIES}}": "v" + series(vid[1:]), "{{NEWS}}": line}


def plain(fragment: str) -> str:
    """HTML fragment -> plain text: tags dropped, entities decoded, {{MC}} filled in, whitespace collapsed."""
    text = html.unescape(re.sub(r"<[^>]+>", "", fragment))
    return re.sub(r"\s+", " ", text).strip()


def news_json(ver: dict, limit: int = 6) -> dict:
    """site/news.json for the Evade Launcher's Home page: the newest changelog entries with their title, date,
    summary and bullet points (plain text), newest first."""
    text = (SRC / "changelog.html").read_text().replace("{{MC}}", ver["minecraft"])
    entries = []
    for m in re.finditer(r'<article\b([^>]*)>(.*?)</article>', text, re.S):
        attrs = dict(re.findall(r'([\w-]+)="([^"]*)"', m.group(1)))
        body = m.group(2)
        vid = attrs.get("id", "")
        title = re.search(r"<h2>(.*?)</h2>", body, re.S)
        when = re.search(r'<time datetime="([^"]*)">(.*?)</time>', body, re.S)
        summary = re.search(r'<p class="rel-sum">(.*?)</p>', body, re.S)
        items = [plain(li) for li in re.findall(r"<li\b[^>]*>(.*?)</li>", body, re.S)]
        entries.append({
            "id": vid,
            "title": plain(title.group(1)) if title else vid,
            "date": when.group(1) if when else "",
            "dateText": plain(when.group(2)) if when else "",
            "summary": plain(summary.group(1)) if summary else "",
            "items": [i for i in items if i],
            "url": f"{SITE}/changelog" + (f"#{vid}" if vid else ""),
        })
        if len(entries) >= limit:
            break
    return {"version": ver["version"], "entries": entries}


def software_ld(ver: dict, url: str = SITE + "/") -> str:
    """schema.org SoftwareApplication for the home and download pages: name, version, systems and the price (free). No
    ratings or download counts: Evade doesn't publish numbers it hasn't measured."""
    data = {
        "@context": "https://schema.org", "@type": "SoftwareApplication", "name": "Evade Client",
        "applicationCategory": "GameApplication", "applicationSubCategory": "Minecraft client",
        "operatingSystem": "Windows, macOS, Linux", "softwareRequirements": "Minecraft: Java Edition, Java 21",
        "softwareVersion": ver["version"], "datePublished": ver["date"], "url": url,
        "downloadUrl": SITE + "/download", "image": SITE + "/assets/og.png",
        "description": f"A free, server-safe Fabric client for Minecraft: Java Edition {mc_range(ver)}.",
        "isAccessibleForFree": True,
    }
    return '<script type="application/ld+json">' + json.dumps(data, separators=(",", ":")) + "</script>"


def site_ld() -> str:
    """schema.org WebSite + Organization for the home page, so search engines show the site name "Evade Client" and
    the logo (and don't confuse it with the Roblox game Evade)."""
    data = {"@context": "https://schema.org", "@graph": [
        {"@type": "WebSite", "@id": SITE + "/#website", "name": "Evade Client", "alternateName": ["Evade", "evadeclient.com"],
         "url": SITE + "/", "publisher": {"@id": SITE + "/#org"}},
        {"@type": "Organization", "@id": SITE + "/#org", "name": "Evade Client", "url": SITE + "/",
         "logo": SITE + "/icon-512.png", "email": "privacy@evadeclient.com",
         "sameAs": ["https://clips.evadeclient.com/"]}]}
    return '<script type="application/ld+json">' + json.dumps(data, separators=(",", ":")) + "</script>"


def faq_ld(body: str) -> str:
    """schema.org FAQPage from the FAQ's own <details> questions, so the answers can show in search results. Built from
    the page itself, so it can never say something the page doesn't."""
    def text(h):
        h = re.sub(r"<li[^>]*>", " • ", h)
        return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", h))).replace(" .", ".").replace(" ,", ",").strip()
    qa = [{"@type": "Question", "name": text(q), "acceptedAnswer": {"@type": "Answer", "text": text(a)}}
          for q, a in re.findall(r"<details[^>]*><summary>(.*?)</summary>(.*?)</details>", body, re.S)]
    data = {"@context": "https://schema.org", "@type": "FAQPage", "mainEntity": qa}
    return '<script type="application/ld+json">' + json.dumps(data, separators=(",", ":"), ensure_ascii=False) + "</script>"


def changelog_rss(feed: dict) -> str:
    """site/changelog.xml: an RSS 2.0 feed of the changelog, so people can follow releases in a feed reader."""
    import email.utils, datetime
    def when(d):
        try:
            return email.utils.format_datetime(datetime.datetime.strptime(d, "%Y-%m-%d").replace(tzinfo=datetime.timezone.utc))
        except ValueError:
            return ""
    items = []
    for e in feed["entries"]:
        body = "".join(f"<li>{html.escape(i)}</li>" for i in e["items"])
        desc = f"<p>{html.escape(e['summary'])}</p>" + (f"<ul>{body}</ul>" if body else "")
        items.append(
            f"<item><title>{html.escape(e['title'])}</title><link>{html.escape(e['url'])}</link>"
            f"<guid isPermaLink=\"true\">{html.escape(e['url'])}</guid>"
            + (f"<pubDate>{when(e['date'])}</pubDate>" if when(e['date']) else "")
            + f"<description>{html.escape(desc)}</description></item>")
    newest = next((when(e["date"]) for e in feed["entries"] if when(e["date"])), "")
    return ('<?xml version="1.0" encoding="UTF-8"?>\n<rss version="2.0" xmlns:atom="http://www.w3.org/2005/Atom"><channel>'
            f"<title>Evade Client changelog</title><link>{SITE}/changelog</link>"
            f'<atom:link href="{SITE}/changelog.xml" rel="self" type="application/rss+xml"/>'
            "<description>New versions of Evade Client, the free server-safe Minecraft client.</description>"
            "<language>en</language>" + (f"<lastBuildDate>{newest}</lastBuildDate>" if newest else "")
            + "".join(items) + "</channel></rss>\n")


SHOP_CATS = {"CAPE": "Capes", "WINGS": "Wings", "HAT": "Hats", "MASK": "Masks", "BACK": "Back", "AURA": "Auras",
             "TRAIL": "Trails", "PET": "Pets", "EMOTE": "Emotes", "KILL_EFFECT": "Kill effects", "WIN_EFFECT": "Win effects",
             "ITEM_SKIN": "Item skins"}


def public_items(catalog: pathlib.Path) -> list:
    """The catalogue's items the website shows: everything but exclusive ones (granted by hand, never listed)
    and partner servers' ones (off the site since Dec 30 2026, see site-src/parked; the game still has them)."""
    return [i for i in json.loads(catalog.read_text())["items"] if not i.get("exclusive") and not i.get("partner")]


def cosmetic_thumb(it: dict, root: pathlib.Path) -> tuple[str, int] | None:
    """An item's card picture and its size: the 512 px retina thumbnail (thumbHd) where there is one, else thumb.png
    (animated items: their frame strip), cache-busted by the file's hash from the catalogue."""
    base = f"/cosmetics/{html.escape(it['id'])}/"
    hd = it.get("thumbHd")
    if isinstance(hd, dict) and re.fullmatch(r"[\w.-]+\.png", str(hd.get("file", ""))) and (root / it["id"] / hd["file"]).is_file():
        sha = str(hd.get("sha256") or "")[:12]
        return base + hd["file"] + (f"?v={sha}" if sha else ""), int(hd.get("size") or 512)
    files = (it.get("assets") or {}).get("files", {})
    if "thumb.png" in files:
        sha = str(files["thumb.png"] or "")[:12]
        return base + "thumb.png" + (f"?v={sha}" if sha else ""), 256
    return None


def cosmetic_tiles(text: str, catalog: pathlib.Path) -> str:
    """Pages that show cosmetics (the home page's strip) name /cosmetics/<id>/thumb.png: point them at the retina
    thumbnail where the catalogue has one, with its width and height."""
    try:
        items = {i["id"]: i for i in public_items(catalog)}
    except (OSError, ValueError, KeyError):
        return text

    def swap(m):
        it = items.get(m.group(1))
        t = cosmetic_thumb(it, catalog.parent) if it else None
        if not t:
            return m.group(0)
        rest = re.sub(r'width="\d+" height="\d+"', f'width="{t[1]}" height="{t[1]}"', m.group(2))
        return f'<img src="{t[0]}"{rest}'
    return re.sub(r'<img src="/cosmetics/([\w-]+)/thumb\.png"([^>]*)', swap, text)


def store_first(store_json: pathlib.Path) -> str:
    """The shop's first featured banner slide, written into the page so it paints with the HTML. store.js builds the
    whole store front (all slides, categories, bundles) once store.json and the catalogue arrive and replaces this; the
    markup and picture URLs match its render() and keyArt(), so the swap shows no change and fetches nothing again.
    Before, the banner (the page's largest paint) waited for both downloads and the script."""
    try:
        store = json.loads(store_json.read_text())
        cols = {c["id"]: c for c in store["collections"]}
        c = cols[store["featured"][0]]
        b = next((x for x in store["bundles"] if x["collection"] == c["id"]), None)
    except (OSError, ValueError, KeyError, IndexError):
        return ""
    e = lambda x: html.escape(str(x), quote=True)
    art = (b or {}).get("art") or {}
    if not (art.get("hero.jpg") and art.get("hero.webp") and art.get("hero-800.webp")):
        return ""  # store.js draws item pictures instead; those need the catalogue
    url = lambda f: f"/cosmetics/_store/{urllib.parse.quote(b['id'], safe='')}/{f}?v={e(art[f])}"
    img = (f'<img class="sf-key sf-key-banner eager" alt="" decoding="async" fetchpriority="high" src="{url("hero.jpg")}" '
           f'srcset="{url("hero-800.webp")} 800w, {url("hero.webp")} 1600w" sizes="(max-width: 640px) 100vw, 1200px">')
    stage = (f'<div class="sf-stage sf-banner-stage" style="--acc:{e(c["accent"])};--top:{e(c["backdrop"][0])};'
             f'--bot:{e(c["backdrop"][1])}">{img}</div>')
    bundle = f'<button class="btn btn-ghost" type="button" data-bundle="{e(b["id"])}">See the bundle</button>'
    return (f'<div class="sf-banner" role="region" aria-roledescription="carousel" aria-label="Featured collections">'
            f'<article class="sf-slide on" data-i="0" aria-hidden="false">{stage}<div class="sf-copy">'
            f'<div class="sf-eyebrow" style="color:{e(c["accent"])}">Collection · {len(c["items"])} items</div>'
            f'<h2>{e(c["name"])}</h2><p>{e(c["tagline"])} All free.</p><div class="sf-cta">'
            f'<button class="btn btn-red" type="button" data-col="{e(c["id"])}">View collection</button>{bundle}'
            f'</div></div></article></div>')


def shop_grid(catalog: pathlib.Path) -> str:
    """The shop's item cards rendered into the page (names, prices and still pictures), so the catalogue works without
    JavaScript and for search engines. shop.js replaces them with the interactive grid."""
    try:
        items = public_items(catalog)
    except (OSError, ValueError, KeyError):
        return '<p class="shop-empty">The shop needs JavaScript to show its items.</p>'
    out = []
    for it in items:
        name = html.escape(it.get("name") or it["id"])
        cat = SHOP_CATS.get(str(it.get("slot", "")).upper(), "Cosmetics")
        rarity = str(it.get("rarity") or "regular").lower()
        cents = it.get("priceCents")
        price = "Free" if cents == 0 else f"${cents / 100:.2f}" if isinstance(cents, int) and cents > 0 else "Price coming soon"
        cls = " gift" if cents == 0 else "" if isinstance(cents, int) and cents > 0 else " soon"
        thumb = cosmetic_thumb(it, catalog.parent)
        img = (f'<img src="{thumb[0]}" alt="{name} {html.escape(cat.rstrip("s").lower())} preview" '
               f'loading="lazy" decoding="async" width="{thumb[1]}" height="{thumb[1]}">' if thumb else "")
        out.append(f'<a class="card item-card static" href="/shop#item={html.escape(it["id"])}" data-r="{html.escape(rarity)}">'
                   f'<span class="item-thumb">{img}</span><span class="item-body"><span class="rarity" data-r="{html.escape(rarity)}">'
                   f'{html.escape(rarity.title())}</span><h3>{name}</h3><span class="item-row"><span class="item-cat">{html.escape(cat)}</span>'
                   f'<span class="item-price-sm{cls}">{price}</span></span></span></a>')
    return "".join(out)


# The home page's cosmetics row: one lit render per category, with the live count and starting price.
# (slot, shop #cat key, label, hero item id, glow colour)
COS_ROW = [
    ("CAPE", "capes", "Capes", "starlit_veil", "#e11d2e"),
    ("WINGS", "wings", "Wings", "aurora_wings", "#e11d2e"),
    ("PET", "pets", "Pets", "ember_fox", "#e11d2e"),
    ("EMOTE", "emotes", "Emotes", "disco", "#e11d2e"),
    ("HAT", "hats", "Hats", "regal_crown", "#e11d2e"),
    ("BACK", "back", "Back items", "rocket_jetpack", "#ff3b4c"),
]


def cos_count(catalog: pathlib.Path, slot: str) -> int:
    try:
        return sum(1 for i in public_items(catalog) if str(i.get("slot", "")).upper() == slot)
    except (OSError, ValueError, KeyError):
        return 0


def cos_strip(catalog: pathlib.Path, per_row: int = 16) -> str:
    """Two endless rows of lit cosmetic renders for the home page (each row twice, so the scroll loops seamlessly)."""
    try:
        items = public_items(catalog)
    except (OSError, ValueError, KeyError):
        return ""
    hd = [i for i in items if i.get("thumbHd") and (catalog.parent / i["id"] / "thumb-hd.png").exists()
          and str(i.get("slot", "")).upper() in ("WINGS", "HAT", "AURA", "PET", "CAPE", "MASK", "BACK", "KILL_EFFECT", "WIN_EFFECT")]
    rnd = random.Random(7)  # same picks every build, so the page only changes when the catalogue does
    rnd.shuffle(hd)
    rows = []
    for k in range(2):
        pick = hd[k * per_row:(k + 1) * per_row]
        imgs = "".join(f'<img src="/cosmetics/{html.escape(i["id"])}/thumb-hd.png?v={html.escape(i["thumbHd"]["sha256"][:12])}" '
                       f'alt="" width="512" height="512" loading="lazy" decoding="async">' for i in pick)
        rows.append(f'<div class="mq-row{" r2" if k else ""}">{imgs}{imgs}</div>')
    return "".join(rows)


def cos_row(catalog: pathlib.Path) -> str:
    try:
        items = public_items(catalog)
    except (OSError, ValueError, KeyError):
        return ""
    out = []
    for slot, key, label, hero, glow in COS_ROW:
        mine = [i for i in items if str(i.get("slot", "")).upper() == slot]
        if not mine:
            continue
        prices = [i["priceCents"] for i in mine if isinstance(i.get("priceCents"), int)]
        if prices and max(prices) == 0:
            price = "All free"
        elif prices:
            lo = min(p for p in prices if p > 0)
            price = f"From ${lo / 100:.2f}".replace(".00", "")
        else:
            price = "Coming soon"
        it = next((i for i in mine if i["id"] == hero), mine[0])
        thumb = cosmetic_thumb(it, catalog.parent)
        img = (f'<img src="{thumb[0]}" alt="{html.escape(it.get("name") or it["id"])}" width="{thumb[1]}" '
               f'height="{thumb[1]}" loading="lazy" decoding="async">' if thumb else "")
        out.append(f'<a class="card cos-cat rv" href="/shop#cat={key}" style="--glow:{glow}">'
                   f'<span class="cos-cat-img">{img}</span><span class="cos-cat-txt"><b>{label}</b>'
                   f'<small>{len(mine)} items &middot; <em{" class=\"free\"" if price == "All free" else ""}>{price}</em></small></span></a>')
    return "".join(out)


PVP_SETUP = ["Toggle Sprint", "Keystrokes", "CPS", "FPS", "Ping", "Cooldowns", "Armor HUD", "Totem Counter", "Combo Counter",
             "Reach Display", "Crosshair", "No Hurt Cam", "Potion Effects"]


def sim_card(m: dict) -> str:
    """A mod's card in the home page's menu, as site/assets/sim.js draws it (kept the same, so nothing moves when it starts)."""
    e = lambda x: html.escape(str(x), quote=True)
    on = "true" if m["on"] else "false"
    return (f'<div class="mc" data-m="{e(m["name"])}"><button class="mc-t" type="button" role="switch" aria-checked="{on}">'
            f'<i class="si si-{m["slug"]}"></i><span><b>{e(m["name"])}</b><small>{e(m["desc"])}</small></span><i class="sw"></i></button>'
            f'<button class="mc-g" type="button" aria-label="{e(m["name"])} settings"><i class="si si-settings"></i></button></div>')


def home_tokens(mods: list) -> dict:
    """The home page's menu (first cards ready in the page), its wall of mod names and the measured FPS numbers."""
    bench = json.loads((ROOT / "site-src" / "bench.json").read_text())
    sim = (ROOT / "site-src" / "sim.html").read_text().strip().replace("{{SIM_CARDS}}", "".join(sim_card(m) for m in mods[:12]))
    wall = " ".join(f'<a href="/mods/{mod_slug(m["name"])}">{html.escape(m["name"])}</a>' for m in sorted(mods, key=lambda m: m["name"].lower()))
    widget = (ROOT / "site-src" / "bench.html").read_text().strip().replace(
        "{{BENCH_DATA}}", json.dumps(bench, ensure_ascii=False, separators=(",", ":")).replace("<", "\\u003c"))
    # A real share code for the client's own Import (config/ProfileManager.java reads it): what differs from a fresh install.
    setup = {"v": 2, "name": "Website PvP", "config": {"_format": 3, **{n: {"enabled": True} for n in PVP_SETUP}}}
    missing = [n for n in PVP_SETUP if n not in {m["name"] for m in mods}]
    if missing:
        raise SystemExit(f"build-pages.py PVP_SETUP names mods that don't exist: {missing}")
    import base64, gzip
    code = "EVADE1:" + base64.urlsafe_b64encode(gzip.compress(json.dumps(setup, separators=(",", ":")).encode(), 9, mtime=0)).decode().rstrip("=")
    return {"{{PVP_CODE}}": code, "{{SIM}}": sim, "{{MOD_WALL}}": wall, "{{BENCH}}": widget}


def file_key(path: pathlib.Path) -> str:
    return hashlib.sha256(path.read_bytes()).hexdigest()[:10]


def mb(size: str) -> str:
    """"8251 KB" (version.json) as "8.1 MB"; small files stay in KB."""
    m = re.fullmatch(r"(\d+) KB", size or "")
    return f"{int(m[1]) / 1024:.1f} MB" if m and int(m[1]) >= 1024 else size


def main() -> None:
    ver = json.loads((OUT / "version.json").read_text())
    mods = scan_mods(load_new(ver))
    (OUT / "assets" / "mods.json").write_text(json.dumps(mods, separators=(",", ":")))
    # The menu on the home page: names, groups and setting names (what its search looks through). A mod's full settings
    # come from mods.json when its gear is opened.
    (OUT / "assets" / "sim-mods.json").write_text(json.dumps(
        [[m["name"], m["slug"], m["desc"], int(m["on"]), [x["name"] for x in m["settings"]]] for m in mods],
        separators=(",", ":"), ensure_ascii=False))
    # Cache keys: each asset's URL changes whenever its content does, so browsers, Discord and X fetch the new one.
    keys = {k: file_key(OUT / "assets" / f) for k, f in
            (("css_key", "site.css"), ("js_key", "site.js"), ("og_key", "og.png"), ("mods_key", "mods.json"))}
    # count by enum key (HUD, MODS, SERVER...) so site tokens are {{HUD}} etc., not label text
    counts = {key: sum(1 for m in mods if m["cat"] == label) for key, label in CATEGORY_LABEL.items()}
    n_settings = sum(len(m["settings"]) for m in mods)
    n_new = sum(1 for m in mods if m["new"])
    tokens = {"{{TOTAL}}": str(len(mods))} | {"{{" + k + "}}": str(v) for k, v in counts.items()}
    tokens |= {"{{SETTINGS}}": f"{n_settings:,}", "{{NEW}}": str(n_new), "{{CATS}}": str(len([c for c in counts.values() if c]))}
    clips = ver.get("clips") or {}
    tokens |= {
        "{{VERSION}}": ver["version"], "{{MC}}": ver["minecraft"], "{{MCS}}": mc_list(ver), "{{DATE}}": ver["date"],
        "{{DATE_LONG}}": f'{int(ver["date"][8:])} {__import__("calendar").month_name[int(ver["date"][5:7])]} {ver["date"][:4]}',
        "{{MC_PILLS}}": "".join(f'<li class="mono">{html.escape(v)}</li>' for v in re.split(r", | and ", mc_list(ver))),
        "{{LATEST}}": latest_releases(),
        "{{MCS_SHORT}}": mc_list(ver).replace(" and ", " + "),
        "{{MCR}}": mc_range(ver), "{{MC_COUNT}}": str(len(re.split(r", | and ", mc_list(ver)))),
        "{{MOD_JARS}}": mod_jars(ver), "{{MOD_SUMS}}": mod_rows(ver) + mod_rows(ver, True),
        "{{SIZE_MOD}}": mb(ver["size"]), "{{SHA_MOD}}": ver["sha256"],
        "{{SIZE_EXE}}": mb(ver["installer"]["windows"]["size"]), "{{SHA_EXE}}": ver["installer"]["windows"]["sha256"],
        "{{SIZE_IJAR}}": mb(ver["installer"]["jar"]["size"]), "{{SHA_IJAR}}": ver["installer"]["jar"]["sha256"],
        "{{CLIPS_VERSION}}": clips.get("version", ""),
        "{{SIZE_SHADERS}}": mb(((ver.get("shaders") or {}).get("evade") or {}).get("size", "")),
        "{{SHA_SHADERS}}": ((ver.get("shaders") or {}).get("evade") or {}).get("sha256", ""),
        "{{SHADERS_VERSION}}": ((ver.get("shaders") or {}).get("evade") or {}).get("version", ""),
        # The launcher has its own version (installer/build.gradle), shown apart from the client's.
        "{{LAUNCHER_VERSION}}": ver["installer"].get("version", ""),
        "{{SHA_SERVER_API}}": (ver.get("serverApi") or {}).get("sha256", "not published yet"),
        "{{SIZE_CLIPS_EXE}}": mb((clips.get("windows") or {}).get("size", "")),
        "{{SHA_CLIPS_EXE}}": (clips.get("windows") or {}).get("sha256", ""),
        "{{SIZE_CLIPS_JAR}}": mb((clips.get("jar") or {}).get("size", "")),
        "{{SHA_CLIPS_JAR}}": (clips.get("jar") or {}).get("sha256", ""),
    }
    tokens |= news(ver)
    news_out = news_json(ver)
    (OUT / "news.json").write_text(json.dumps(news_out, ensure_ascii=False, indent=1) + "\n")
    print(f"news.json: {len(news_out['entries'])} changelog entries")
    (OUT / "changelog.xml").write_text(changelog_rss(news_json(ver, limit=20)))
    tokens |= {"{{MODS_KEY}}": keys["mods_key"]}
    tokens |= home_tokens(mods)
    # The shop pages load their own stylesheet and script; cosmetics from site-src/cosmetics are served at /cosmetics/.
    tokens |= {"{{SHOP_KEY}}": hashlib.sha256(b"".join(
        (OUT / "assets" / f).read_bytes() for f in ("shop.css", "player3d.js", "shop.js", "store.js") if (OUT / "assets" / f).exists())).hexdigest()[:10]}
    cosmetics = ROOT / "site-src" / "cosmetics"
    if cosmetics.is_dir():
        shutil.copytree(cosmetics, OUT / "cosmetics", dirs_exist_ok=True,
                        ignore=shutil.ignore_patterns("README*", "*.md", ".*"))
    tokens |= {"{{SHOP_GRID}}": shop_grid(cosmetics / "catalog.json"), "{{COS_ROW}}": cos_row(cosmetics / "catalog.json"),
               "{{COS_STRIP}}": cos_strip(cosmetics / "catalog.json"), "{{STORE_FIRST}}": store_first(cosmetics / "store.json"),
               "{{COS_TOTAL}}": str(len(public_items(cosmetics / "catalog.json"))),
               "{{EMOTES}}": str(cos_count(cosmetics / "catalog.json", "EMOTE"))}
    guides = load_guides()
    tokens |= {"{{FPS_TABLE}}": fps_table(), "{{CAPES}}": cape_row(cosmetics / "catalog.json"), "{{GUIDE_LIST}}": guide_cards(guides)}
    # One card per HUD element, for the Showcase page's HUD gallery (links to each element's own page under /mods).
    hud_cards = "".join(
        f'<a class="card hud-card" href="/mods/{mod_slug(m["name"])}">'
        f'<h3>{html.escape(m["name"])}</h3><p>{html.escape(m["desc"])}</p>'
        f'<span class="hud-foot">{len(m["settings"])} setting{"s" if len(m["settings"]) != 1 else ""}</span></a>'
        for m in [m for m in mods if m["slug"] == "hud"][:12])  # the rest are one tap away on /features#hud
    # The full mod list, rendered into the page so it works without JavaScript (and for search engines).
    # site.js keeps these cards and adds search, filters and the detail view on top.
    def esc(x):
        return html.escape(str(x), quote=True)

    def card(m):
        n = len(m["settings"])
        search = (m["name"] + " " + m["desc"] + " " + m["cat"] + " " + " ".join(x["name"] for x in m["settings"])).lower()
        sets = "".join(f'<li><b>{esc(x["name"])}</b> &middot; {esc(x["default"])}</li>' for x in m["settings"])
        more = f'<details class="mod-sets"><summary>{n} setting{"s" if n != 1 else ""}</summary><ul>{sets}</ul></details>' if n else ""
        return (f'<div class="card mod" data-m="{esc(m["name"])}" data-c="{m["slug"]}" data-new="{1 if m["new"] else 0}" data-s="{esc(search)}">'
                f'<h3>{esc(m["name"])}{" <em class=\"new\">New</em>" if m["new"] else ""}</h3><p>{esc(m["desc"])}</p>'
                f'<span class="mod-foot">{esc(m["cat"])}, {f"{n} setting" + ("s" if n > 1 else "") if n else "no settings"}</span>{more}</div>')
    tokens |= {"{{MOD_GRID}}": "".join(card(m) for m in mods)}
    tokens |= {"{{HUD_LIST}}": hud_cards, "{{HUD_COUNT}}": str(sum(1 for m in mods if m["slug"] == "hud"))}
    print(f"mods.json: {len(mods)} mods, {n_settings} settings, {n_new} new: " + ", ".join(f"{k} {v}" for k, v in counts.items()))
    for src in sorted(SRC.glob("*.html")):
        text = src.read_text()
        for _ in range(2):  # twice: some tokens (the home page's menu) hold others
            for k, v in tokens.items():
                text = text.replace(k, v)
        text = re.sub(r"\{\{KEY:([\w.-]+)\}\}", lambda m: file_key(OUT / "assets" / m.group(1)), text)
        if cosmetics.is_dir():
            text = cosmetic_tiles(text, cosmetics / "catalog.json")
        if n_new == 0:  # no new mods in this release: drop the empty "New 0" filter chip
            text = re.sub(r'\s*<button class="tab" data-f="new">.*?</button>', "", text)
        if src.stem == "changelog":
            text = log_page(text)
        head, body = text.split("\n---\n", 1)
        meta = dict(line.split(": ", 1) for line in head.strip().splitlines())
        out = OUT / src.name
        left = re.findall(r"\{\{[A-Z_]+\}\}", body + meta["description"])
        if left:
            raise SystemExit(f"{src.name}: unknown tokens {sorted(set(left))}")
        html_out = page(src.stem, meta, body, ver, keys)
        # Downloads carry their checksum, so no cache (browser or Cloudflare) can hand out an old build.
        for f in sorted((OUT / "downloads").glob("*")):
            v = hashlib.sha256(f.read_bytes()).hexdigest()[:10]
            html_out = html_out.replace(f'href="/downloads/{f.name}"', f'href="/downloads/{f.name}?v={v}"')
        out.write_text(responsive_imgs(first_block_now(html_out)))
        print(f"built {out.relative_to(ROOT)}")
    mod_pages = write_mod_pages(mods, ver, keys)
    write_guides(guides, tokens, ver, keys)
    write_search_index(mods)
    write_seo_files(ver, mod_pages, guides)


# ---------- the guides (site-src/guides, see its README) ----------

GUIDES = ROOT / "site-src" / "guides"


def load_guides() -> list:
    """Every guide's header lines and text, in the order /guides lists them."""
    out = []
    for f in GUIDES.glob("*.html"):
        head, body = f.read_text().split("\n---\n", 1)
        meta = dict(line.split(": ", 1) for line in head.strip().splitlines())
        out.append(meta | {"slug": f.stem, "body": body})
    return sorted(out, key=lambda g: int(g["order"]))


def guide_cards(guides: list) -> str:
    return "".join(f'<a class="card g-card" href="/guides/{g["slug"]}"><h2>{html.escape(g["short"])}</h2>'
                   f'<p>{html.escape(g["description"])}</p></a>' for g in guides)


def fps_table() -> str:
    """bench.json's measured scenes as a plain table: average FPS, then the slowest 1% of frames."""
    bench = json.loads((ROOT / "site-src" / "bench.json").read_text())
    out = []
    for m in bench["machines"]:
        if not m.get("runs"):
            continue
        cell = lambda r: f'{r[0]:g} <small>slowest {r[1]:g}</small>' if r else "Not measured yet"
        rows = "".join(f'<tr><th scope="row">{html.escape(label)}</th><td>{cell(m["runs"].get(k, {}).get("vanilla"))}</td>'
                       f'<td>{cell(m["runs"].get(k, {}).get("evade"))}</td></tr>' for k, label in bench["scenes"])
        out.append('<div class="g-tablewrap g-fps"><table class="g-table"><thead><tr><th>Scene</th><th>Plain Minecraft</th><th>With Evade</th></tr></thead>'
                   f'<tbody>{rows}</tbody></table></div><p class="note">{html.escape(m["spec"])}</p>')
    return "".join(out)


def cape_row(catalog: pathlib.Path, n: int = 8) -> str:
    """A few of the free capes, as links into the cosmetics page."""
    capes = [i for i in public_items(catalog) if str(i.get("slot", "")).upper() == "CAPE" and i.get("thumbHd")]
    random.Random(4).shuffle(capes)
    out = []
    for it in capes[:n]:
        still = catalog.parent / it["id"] / "still.webp"
        thumb = (f'/cosmetics/{html.escape(it["id"])}/still.webp?v={file_key(still)}', 256) if still.is_file() else cosmetic_thumb(it, catalog.parent)
        name = html.escape(it.get("name") or it["id"])
        out.append(f'<a href="/shop#item={html.escape(it["id"])}"><img src="{thumb[0]}" alt="" width="{thumb[1]}" height="{thumb[1]}" '
                   f'loading="lazy" decoding="async"><span>{name}</span></a>')
    return "".join(out)


def label_cells(table: re.Match) -> str:
    """Each cell of a guide's table carries its column's name, which phones show beside it (guides.css)."""
    heads = [html.escape(plain(h), quote=True) for h in re.findall(r"<th>(.*?)</th>", table.group(0))]

    def row(m):
        n = iter(heads[1:])
        return re.sub(r"<td\b", lambda _: f'<td data-l="{next(n)}"', m.group(0))
    return re.sub(r'<tr><th scope="row">.*?</tr>', row, table.group(0), flags=re.S)


def write_guides(guides: list, tokens: dict, ver: dict, keys: dict) -> None:
    """site/guides/<slug>.html: the guide with its side menu, the next guides and the way to the download."""
    (OUT / "guides").mkdir(exist_ok=True)
    for old in (OUT / "guides").glob("*.html"):
        if old.stem not in {g["slug"] for g in guides}:
            old.unlink()

    def fill(text):
        for _ in range(2):
            for k, v in tokens.items():
                text = text.replace(k, v)
        return text
    for i, g in enumerate(guides):
        body = re.sub(r'<table class="g-table">.*?</table>', label_cells, fill(g["body"]).strip(), flags=re.S)
        meta = {k: fill(g[k]) for k in ("title", "h1", "description", "lead", "short")}
        left = re.findall(r"\{\{[A-Z_]+\}\}", body + "".join(meta.values()))
        if left:
            raise SystemExit(f"guides/{g['slug']}.html: unknown tokens {sorted(set(left))}")
        if len(meta["description"]) > 160:
            warn(f"guides/{g['slug']}.html: the description is {len(meta['description'])} characters; search results cut it near 160")
        toc = "".join(f'<a href="#{a}">{t}</a>' for a, t in re.findall(r'<section class="doc-sec" id="([^"]+)">\s*<h2>(.*?)</h2>', body))
        more = "".join(f'<a href="/guides/{x["slug"]}">{html.escape(x["short"])}</a>' for x in guides if x is not g)
        y, mo, d = g["updated"].split("-")
        day = f'{int(d)} {__import__("calendar").month_name[int(mo)]} {y}'
        end = ('<p>Still stuck? We read every message.</p><a class="btn btn-red" href="/discord">Ask in the Discord</a>'
               if g["slug"] == "install-help" else
               '<p>Evade is free, with every mod and cosmetic unlocked.</p><a class="btn btn-red" href="/download">Download Evade</a>')
        text = f"""<header class="page-hero wrap">
  <p class="g-crumb"><a href="/guides">Guides</a></p>
  <h1 class="rv d1">{html.escape(meta["h1"])}</h1>
  <p class="rv d2">{html.escape(meta["lead"])}</p>
</header>
<section class="wrap page-body">
  <div class="faq-layout guide">
    <aside class="faq-nav" aria-label="On this page">{toc}</aside>
    <div class="doc">
{body}
      <p class="note">Last checked <time datetime="{g["updated"]}">{day}</time>, with Evade {ver["version"]}.</p>
      <div class="card help">{end}</div>
      <nav class="g-more" aria-label="More guides"><h2>More guides</h2><p class="mod-links">{more}</p></nav>
    </div>
  </div>
</section>"""
        out = page(f'guides/{g["slug"]}', {"title": meta["title"], "description": meta["description"], "nav": "guides", "css": "guides.css",
                   "image": f'/assets/og-guides/{g["slug"]}.jpg', "image_alt": f'{meta["h1"]}, a guide from Evade Client'}, text, ver, keys)
        ld = json.dumps({"@context": "https://schema.org", "@graph": [
            {"@type": "BreadcrumbList", "itemListElement": [
                {"@type": "ListItem", "position": 1, "name": "Guides", "item": SITE + "/guides"},
                {"@type": "ListItem", "position": 2, "name": meta["short"], "item": f'{SITE}/guides/{g["slug"]}'}]},
            {"@type": "Article", "headline": meta["title"], "description": meta["description"], "dateModified": g["updated"],
             "mainEntityOfPage": f'{SITE}/guides/{g["slug"]}', "author": {"@type": "Organization", "name": "Evade Client", "url": SITE + "/"}}]},
            ensure_ascii=False).replace("<", "\\u003c")
        out = out.replace("</head>", f'<script type="application/ld+json">{ld}</script>\n</head>', 1)
        for f in sorted((OUT / "downloads").glob("*")):
            out = out.replace(f'href="/downloads/{f.name}"', f'href="/downloads/{f.name}?v={file_key(f)}"')
        (OUT / "guides" / f'{g["slug"]}.html').write_text(responsive_imgs(first_block_now(out)))
    print(f"built {len(guides)} guides in site/guides/")


LOG_TAGS = {"added": "Added", "improved": "Improved", "fixed": "Fixed"}


def log_page(text: str) -> str:
    """The changelog: every entry gets its Added / Improved / Fixed tag (from data-t in the source; "Improved" when an
    entry has none), and the jump list gets one option for each release."""
    rel = re.findall(r'<article class="card rel[^"]*" id="([^"]+)"[^>]*>\s*<div class="rel-head"><h2>(.*?)</h2>', text)

    def tag(m):
        t = m.group(1) if m.group(1) in LOG_TAGS else "improved"
        # a bare <li>: the hourly Discord sync (discord-server/site_content.py) reads these pages and matches exactly that
        return f'<li><span class="tag" data-t="{t}">{LOG_TAGS[t]}</span> <span class="li-t">{m.group(2)}</span></li>'
    head, sep, log = text.partition('<div class="log"')
    log = re.sub(r'<li(?: data-t="(\w+)")?>(.*?)</li>', tag, log, flags=re.S)
    opts = "".join(f'<option value="{html.escape(i)}">{html.escape(plain(t))}</option>' for i, t in rel)
    return head.replace("{{LOG_JUMP}}", opts).replace("{{LOG_COUNT}}", str(len(rel))) + sep + log


def latest_releases(n: int = 3) -> str:
    """/download's "What changed lately": the newest releases with their one-line summary, from the changelog."""
    text, out = (SRC / "changelog.html").read_text(), []
    for m in list(re.finditer(r'<article\b[^>]*id="([^"]+)"[^>]*>(.*?)</article>', text, re.S))[:n]:
        title, when = re.search(r"<h2>(.*?)</h2>", m[2], re.S), re.search(r"<time\b.*?</time>", m[2], re.S)
        line = re.search(r'<p class="rel-sum">(.*?)</p>', m[2], re.S)
        out.append(f'<li><a href="/changelog#{m[1]}"><b>{title[1]}</b>{when[0]}<span>{line[1] if line else ""}</span></a></li>')
    return "".join(out)


def mod_slug(name: str) -> str:
    """The address of a mod's own page: /mods/zoom, /mods/1-7-animations."""
    return re.sub(r"[^a-z0-9]+", "-", name.lower()).strip("-")


# The picture behind each mod page's header, by category (as the features page's detail view).
MOD_IMG = {"server": "/assets/menu-settings.webp", "visuals": "/assets/hud.webp", "hud": "/assets/hud-editor.webp",
           "mods": "/assets/hud.webp", "misc": "/assets/menu.webp"}
SETTING_TYPE = {"slider": "Number", "toggle": "Toggle", "mode": "Mode", "color": "Colour", "key": "Key", "text": "Text"}


def hero_img(src: str) -> str:
    """A mod page's faded backdrop picture: it is the page's largest paint, so it loads first, and phones take the
    half-width copy."""
    cand = half_copy(src.rsplit("/", 1)[-1])
    extra = f' srcset="/assets/{cand}" sizes="(max-width: 1180px) 100vw, 1100px"' if cand else ""
    return f'<img src="{src}" alt="" width="1920" height="1080" fetchpriority="high"{extra}>'


def mod_meta_desc(m: dict, n: int, ver: dict, limit: int = 158) -> str:
    """A mod page's meta description, short enough that search results show all of it."""
    base = f'{m["name"]} for Minecraft {mc_range(ver)}: {m["desc"].strip()}'
    if not base.endswith((".", "!", "?")):
        base += "."
    tails = [(f' {n} setting{"s" if n != 1 else ""}. ' if n else " ") + "Free and server-safe in Evade Client.",
             " Free in Evade Client.", ""]
    for tail in tails:
        if len(base + tail) <= limit:
            return base + tail
    return base[:limit - 1].rsplit(" ", 1)[0].rstrip(",:;") + "\u2026"


def write_mod_pages(mods: list, ver: dict, keys: dict) -> list:
    """site/mods/<slug>.html: a page of its own for every mod (what it does, how to turn it on, every setting with its
    default and range), so each mod can be found by search engines, linked and shared. The features page keeps its
    quick in-page view; these are the addresses search results, the site search and the Showcase link to."""
    esc = lambda x: html.escape(str(x), quote=True)
    rng = lambda st: (f'{esc(st["min"])} to {esc(st["max"])}' if st["type"] == "slider"
                      else ", ".join(map(esc, st.get("options") or [])) or "Any" if st["type"] == "mode"
                      else {"toggle": "On or off", "color": "Any colour", "key": "Any key"}.get(st["type"])
                      or ("Any text" + (f', or <span class="mono">{esc(st["hint"])}</span> in chat' if st.get("hint") else "")
                          if st["type"] == "text" else "Any"))
    (OUT / "mods").mkdir(exist_ok=True)
    slugs = [mod_slug(m["name"]) for m in mods]
    if len(set(slugs)) != len(slugs):
        sys.exit("build-pages: two mods share a page address: " + ", ".join(sorted({x for x in slugs if slugs.count(x) > 1})))
    for old in (OUT / "mods").glob("*.html"):  # a renamed or removed mod leaves no stale page behind
        if old.stem not in slugs:
            old.unlink()
    for i, m in enumerate(mods):
        slug, n = slugs[i], len(m["settings"])
        def row(st):
            note = f"<small>{esc(st['desc'])}</small>" if st.get("desc") else ""
            swatch = (f'<i class="sw" style="background:{esc(st["default"])}"></i>'
                      if st["type"] == "color" and str(st["default"]).startswith("#") else "")
            return (f'<tr class="t-{esc(st["type"])}"><th scope="row">{esc(st["name"])}{note}</th><td>{SETTING_TYPE.get(st["type"], esc(st["type"]))}</td>'
                    f'<td class="def">{swatch}{esc(st["default"])}</td><td>{rng(st)}</td></tr>')
        rows = "".join(row(st) for st in m["settings"])
        same = [x for x in mods if x["cat"] == m["cat"] and x is not m][:8]
        related = "".join(f'<a href="/mods/{mod_slug(x["name"])}">{esc(x["name"])}</a>' for x in same)
        prev_m, next_m = mods[i - 1], mods[(i + 1) % len(mods)]
        sets = (f'<section class="card detail-sec"><h2>What can you change in {esc(m["name"])}?</h2>'
                f'<p>{esc(m["name"])} has {n} setting{"s" if n != 1 else ""}. Each one is in the menu; the defaults below are what a fresh install uses.</p>'
                f'<div class="settable-wrap"><table class="settable"><thead><tr><th>Setting</th><th>Type</th><th>Default</th><th>Range or options</th></tr></thead>'
                f'<tbody>{rows}</tbody></table></div></section>') if n else (
                f'<section class="card detail-sec"><h2>Settings</h2><p>{esc(m["name"])} has no settings: just switch it on.</p></section>')
        body = f"""<section class="wrap page-body mod-page">
  <div class="detail">
    <a class="detail-back" href="/features"><svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true"><path d="M15 18l-6-6 6-6"/></svg> All {len(mods)} mods</a>
    <div class="detail-hero">
      {hero_img(MOD_IMG.get(m["slug"], "/assets/menu.webp"))}
      <div class="detail-hero-in">
        <h1>{esc(m["name"])}</h1>
        <p>{esc(m["desc"])}</p>
      </div>
    </div>
    <div class="detail-body">
      <section class="card detail-sec">
        <h2>What does {esc(m["name"])} do?</h2>
        <p>{esc(m["desc"])} It's in the <b>{esc(m["cat"])}</b> group of Evade Client, free for Minecraft {mc_range(ver)}, and server-safe: quality of life, not a cheat.</p>
      </section>
      <section class="card detail-sec">
        <h2>How do I turn {esc(m["name"])} on?</h2>
        <ol class="steps-num">
          <li><b>Install Evade</b> with the <a href="/download">Evade Launcher</a>, then press Play.</li>
          <li><b>Open the menu</b> with <span class="kbd">Right Shift</span> in game.</li>
          <li><b>Find {esc(m["name"])}</b> under <b>{esc(m["cat"])}</b> (or type to search), click its card to turn it on, and open the gear for its settings. Or type <span class="mono">.toggle {esc(m["name"].replace(" ", ""))}</span> in chat.</li>
        </ol>
      </section>
      {sets}
      <nav class="card detail-sec mod-more" aria-label="More mods">
        <h2>More {esc(m["cat"])} mods</h2>
        <p class="mod-links">{related}</p>
        <p class="mod-pn"><a href="/mods/{mod_slug(prev_m["name"])}">{esc(prev_m["name"])}</a><a href="/mods/{mod_slug(next_m["name"])}">{esc(next_m["name"])}</a></p>
      </nav>
      <div class="cta"><a class="btn btn-red btn-lg" href="/download">Get Evade, free</a><a class="btn btn-ghost btn-lg" href="/features">See all {len(mods)} mods</a></div>
    </div>
  </div>
</section>"""
        meta = {"title": f'{m["name"]} mod', "description": mod_meta_desc(m, n, ver), "nav": "features",
                "image": f"/assets/og-mods/{slug}.jpg", "image_alt": f'{m["name"]}, a {m["cat"]} mod in Evade Client: {m["desc"]}'}
        out = page(f"mods/{slug}", meta, body, ver, keys)
        crumbs = json.dumps({"@context": "https://schema.org", "@type": "BreadcrumbList", "itemListElement": [
            {"@type": "ListItem", "position": 1, "name": "Mods", "item": SITE + "/features"},
            {"@type": "ListItem", "position": 2, "name": m["name"], "item": f"{SITE}/mods/{slug}"}]}, ensure_ascii=False)
        out = out.replace("</head>", f'<script type="application/ld+json">{crumbs}</script>\n</head>', 1)
        (OUT / "mods" / f"{slug}.html").write_text(responsive_imgs(out))
    print(f"built {len(mods)} mod pages in site/mods/")
    return slugs


def write_search_index(mods: list) -> None:
    """site/assets/search.json for the site search (Ctrl+K or the magnifier in the menu bar): every section, FAQ
    answer and release on the built pages, and every mod with its settings. Read from the built pages, so it always
    matches what's on them."""
    def text(h):
        return re.sub(r"\s+", " ", html.unescape(re.sub(r"<[^>]+>", " ", h))).strip()
    out = []
    for f in sorted(OUT.glob("*.html")) + sorted((OUT / "guides").glob("*.html")):
        if f.stem == "404":
            continue
        doc = f.read_text()
        main = doc.split('<main id="main">', 1)[-1].split("</main>", 1)[0]
        # Short names here: the <title> is written for search engines and is too long beside a result.
        page_title = {"index": "Home", "shop": "Cosmetics", "faq": "FAQ", "press": "Press kit", "privacy": "Privacy policy",
                      "clips": "Evade Clips"}.get(f.stem, f.stem.capitalize())
        url = "/" if f.stem == "index" else "/" + f.stem
        if f.parent.name == "guides":
            page_title = re.sub(r"\s+", " ", next(g["short"] for g in load_guides() if g["slug"] == f.stem))
            url = "/guides/" + f.stem
        h1 = re.search(r"<h1[^>]*>(.*?)</h1>", main, re.S)
        lead = re.search(r"<h1[^>]*>.*?</h1>\s*<p[^>]*>(.*?)</p>", main, re.S)
        out.append({"t": page_title, "p": "Page", "u": url,
                    "x": text((h1.group(1) if h1 else "") + " " + (lead.group(1) if lead else ""))[:220]})
        starts = list(re.finditer(r'<(div|details|article|section)\b[^>]*\bid="([^"]+)"[^>]*>', main))
        for i, m in enumerate(starts):
            chunk = main[m.end(): starts[i + 1].start() if i + 1 < len(starts) else len(main)]
            head = re.search(r"<(h2|h3|summary)[^>]*>(.*?)</\1>", chunk, re.S)
            if not head or m.group(2) in ("grid", "shopGrid", "storeFront", "main"):
                continue
            title = text(head.group(2))
            body = text(chunk[head.end():])
            if not title or len(body) < 20:
                continue
            out.append({"t": title, "p": page_title, "u": f"{url}#{m.group(2)}", "x": body[:220]})
    for m in mods:
        out.append({"t": m["name"], "p": "Mod · " + m["cat"], "u": "/mods/" + mod_slug(m["name"]),
                    "x": m["desc"], "k": " ".join(s["name"] for s in m.get("settings", []))[:400]})
    (OUT / "assets" / "search.json").write_text(json.dumps(out, ensure_ascii=False, separators=(",", ":")))
    print(f"search.json: {len(out)} entries")


HALF_MIN = 1400  # screenshots at least this wide get a half-width copy (NAME-half.webp)


@functools.lru_cache(maxsize=None)
def half_copy(name: str) -> str | None:
    """site/assets/NAME-half.webp, a half-width copy of a big screenshot (written from the full one on every build, so
    it always matches), or None for a small picture or without Pillow."""
    src = OUT / "assets" / name
    try:
        from PIL import Image
    except ImportError:
        return None
    if not src.exists() or name.endswith("-half.webp"):
        return None
    with Image.open(src) as im:
        if im.width < HALF_MIN:
            return None
        half = name[:-5] + "-half.webp"
        im.resize((im.width // 2, im.height // 2), Image.LANCZOS).save(OUT / "assets" / half, quality=82, method=6)
        return f"{half} {im.width // 2}w, /assets/{name} {im.width}w"


def first_block_now(page_html: str) -> str:
    """The first scroll-reveal block under a page title is on screen at load, and often the page's largest paint.
    With the plain reveal it stayed invisible until site.js ran (about a second on a slow phone), so it gets "now":
    it rises in with the title instead (site.css html.js .rv.now). Pages without a page-hero title are left alone."""
    head = page_html.find('<header class="page-hero')
    end = page_html.find("</header>", head)
    if head < 0 or end < 0:
        return page_html
    m = re.compile(r'class="([^"]*\brv\b[^"]*)"').search(page_html, end)
    if not m or "now" in m.group(1).split():
        return page_html
    return page_html[:m.start(1)] + m.group(1) + " now" + page_html[m.end(1):]


def responsive_imgs(page_html: str) -> str:
    """Lazy screenshots get a srcset with their half-width copy and sizes="auto": a browser that knows the picture's
    shown size (Chrome, Edge) picks the copy that fits, e.g. half the bytes for a card on a phone; others fall back
    to 100vw and pick the full picture as before. Only lazy images (sizes=auto needs loading=lazy), and never ones
    whose src a script swaps (#showImg)."""
    def fix(m):
        tag = m.group(0)
        if "srcset=" in tag or 'loading="lazy"' not in tag or 'id="showImg"' in tag:
            return tag
        name = re.search(r'src="/assets/([\w-]+\.webp)"', tag)
        cand = name and half_copy(name.group(1))
        return tag if not cand else tag[:-1].rstrip("/ ") + f' srcset="/assets/{cand}" sizes="auto, 100vw">'
    return re.sub(r"<img\b[^>]*>", fix, page_html)


SITE = "https://evadeclient.com"


def noindex(src: pathlib.Path) -> bool:
    """True when a page's header block has "robots: ...noindex..."."""
    head = src.read_text().split("\n---\n", 1)[0]
    return any(line.startswith("robots:") and "noindex" in line for line in head.splitlines())


def csp() -> str:
    """The Content-Security-Policy for every page. Scripts only from this site, Cloudflare Web Analytics and the shop's
    3D viewer (assets/vendor, self-hosted with Subresource Integrity in shop.js); the two inline bits of script in LAYOUT
    (the "js" class and site.js's onerror) are allowed by their hashes, so no other inline script can run."""
    import base64, hashlib
    sha = lambda t: "'sha256-" + base64.b64encode(hashlib.sha256(t.encode()).digest()).decode() + "'"
    # LAYOUT is a str.format template: un-double its braces to hash the script exactly as the pages carry it.
    inline = re.search(r"<script>(.*?)</script>", LAYOUT).group(1).replace("{{", "{").replace("}}", "}")
    handler = re.search(r'onerror="([^"]*)"', LAYOUT).group(1)
    return "; ".join([
        "default-src 'self'",
        f"script-src 'self' {sha(inline)} 'unsafe-hashes' {sha(handler)} https://static.cloudflareinsights.com",
        "style-src 'self' 'unsafe-inline'", "img-src 'self' data: blob:", "font-src 'self'", "media-src 'self'",
        "connect-src 'self' https://cloudflareinsights.com", "worker-src 'self' blob:",
        "frame-ancestors 'none'", "base-uri 'self'", "form-action 'self'", "object-src 'none'", "upgrade-insecure-requests"])


# Pages that show the release (version, sizes, news, mod list) change with every release; the rest only when edited.
RELEASE_PAGES = {"index", "download", "changelog", "features", "clips", "docs"}


def page_date(page: str, ver: dict) -> str:
    """sitemap lastmod: the last commit that touched the page's source, or the release date for release pages,
    whichever is later. Search engines trust lastmod only when it changes with the page, not on every build."""
    import subprocess
    try:
        out = subprocess.run(["git", "log", "-1", "--format=%cs", "--", str(SRC / f"{page}.html")],
                             cwd=ROOT, capture_output=True, text=True, timeout=10).stdout.strip()
    except (OSError, subprocess.SubprocessError):
        out = ""
    dates = [d for d in (out, ver["date"] if page in RELEASE_PAGES else "") if d]
    return max(dates) if dates else ver["date"]


def write_seo_files(ver: dict, mod_pages: list = (), guides: list = ()) -> None:
    """sitemap.xml and robots.txt for search engines, and _headers: HTTPS only, the security headers and caching."""
    # Pages whose header says "robots: noindex" stay out of the sitemap.
    pages = sorted(p.stem for p in SRC.glob("*.html") if p.stem != "404" and not noindex(p))
    prio = {"index": "1.0", "download": "0.9", "features": "0.9", "clips": "0.8"}
    urls = "".join(
        f"  <url><loc>{SITE}{'/' if p == 'index' else '/' + p}</loc><lastmod>{page_date(p, ver)}</lastmod>"
        f"<priority>{prio.get(p, '0.6')}</priority></url>\n" for p in pages)
    # Each mod's page changes with the release that changes the mod list (mods.json comes from the client source).
    urls += "".join(f"  <url><loc>{SITE}/mods/{m}</loc><lastmod>{ver['date']}</lastmod><priority>0.5</priority></url>\n"
                    for m in mod_pages)
    urls += "".join(f"  <url><loc>{SITE}/guides/{g['slug']}</loc><lastmod>{g['updated']}</lastmod><priority>0.7</priority></url>\n"
                    for g in guides)
    (OUT / "sitemap.xml").write_text(
        '<?xml version="1.0" encoding="UTF-8"?>\n'
        f'<urlset xmlns="http://www.sitemaps.org/schemas/sitemap/0.9">\n{urls}</urlset>\n')
    # A plain-text page of facts for AI assistants and other readers that don't run a page (llmstxt.org). It only repeats
    # what the site says; the counts come from the same files as the pages.
    mods = json.loads((OUT / "assets" / "mods.json").read_text())
    n_mods = len(mods["mods"] if isinstance(mods, dict) else mods)
    n_cos = len(public_items(OUT / "cosmetics" / "catalog.json"))
    (OUT / "llms.txt").write_text(f"""# Evade Client

> A free Minecraft: Java Edition client for {mc_list(ver)}. It is a Fabric mod with its own launcher for Windows, macOS and Linux: {n_mods} mods, {n_cos} cosmetics, FPS mods, clip recording and 3D replay. Everything is free. There is nothing to buy.

- Evade Client is not a cheat client. It has no aim help, extra reach, movement tricks or x-ray, and it is not related to the Roblox game Evade.
- Freelook switches itself off on servers that forbid it. Server owners can switch off any Evade mod with the Evade Server API plugin. Each server sets its own rules.
- Current version: {ver["version"]} ({ver["date"]}). It needs Minecraft: Java Edition and Java 21.
- The only official download is {SITE}/download. Every file has a SHA-256 checksum there. The Windows installer isn't code-signed yet, so Windows may show a warning.
- Evade Client is made by the Evade Team. It is not an official Minecraft product and is not associated with Mojang or Microsoft.

## Pages

- [Download]({SITE}/download): installers, checksums, install steps and measured FPS comparison
- [Features]({SITE}/features): every mod and its settings
- [Cosmetics]({SITE}/shop): every cape, wing, hat, pet and emote, all free
- [Evade Clips]({SITE}/clips): instant replay, editor and share links
- [Servers]({SITE}/servers): where Evade is fine to use, and controls for server owners
- [FAQ]({SITE}/faq): safety, versions, installing and updating
- [Guides]({SITE}/guides): install help and how-tos
{chr(10).join(f"- [{g['short']}]({SITE}/guides/{g['slug']}): {g['title'].replace('{{MCS}}', mc_list(ver))}" for g in guides)}
- [Docs]({SITE}/docs): launcher, menu, keybinds, HUD editor and replay
- [Changelog]({SITE}/changelog): what changed in each version
- [Privacy]({SITE}/privacy): exactly what is sent, to whom, and how to turn it off
- [Discord]({SITE}/discord): the official Discord server

## Contact

privacy@evadeclient.com
""")
    (OUT / "robots.txt").write_text(f"User-agent: *\nAllow: /\n\nSitemap: {SITE}/sitemap.xml\n")
    (OUT / "_headers").write_text(
        "/*\n"
        "  Strict-Transport-Security: max-age=31536000; includeSubDomains\n"
        "  X-Content-Type-Options: nosniff\n"
        "  Referrer-Policy: strict-origin-when-cross-origin\n"
        f"  Content-Security-Policy: {csp()}\n"
        # Nobody can show the site inside their own page (clickjacking); old browsers read X-Frame-Options.
        "  X-Frame-Options: DENY\n"
        "  Cross-Origin-Opener-Policy: same-origin\n"
        "  Permissions-Policy: camera=(), microphone=(), geolocation=(), payment=(), usb=()\n"
        # Pictures, videos, CSS and JS: a day in the browser, then refreshed in the background. site.css, site.js and
        # mods.json are linked with a ?v= content hash, so a new version reaches visitors at once. Downloads and pages
        # stay uncached, so nobody gets an old build.
        "\n/assets/*\n  Cache-Control: public, max-age=86400, stale-while-revalidate=604800\n"
        # Cosmetic pictures: the shop and store front always link them with ?v= and the file's hash, so a week in the
        # browser is safe and repeat visits to /shop don't fetch 3 MB again. Models, textures and catalog.json stay
        # uncached (the game and launcher check those by hash themselves).
        "\n/cosmetics/:id/thumb.png\n  Cache-Control: public, max-age=604800, stale-while-revalidate=2592000\n"
        "\n/cosmetics/:id/thumb-hd.png\n  Cache-Control: public, max-age=604800, stale-while-revalidate=2592000\n"
        "\n/cosmetics/:id/thumb-anim.png\n  Cache-Control: public, max-age=604800, stale-while-revalidate=2592000\n"
        "\n/cosmetics/:id/still.webp\n  Cache-Control: public, max-age=604800, stale-while-revalidate=2592000\n"
        "\n/cosmetics/_store/*\n  Cache-Control: public, max-age=604800, stale-while-revalidate=2592000\n"
        + "".join(f"\n/{p.stem}\n  X-Robots-Tag: noindex\n" for p in sorted(SRC.glob("*.html")) if noindex(p)))
    # Guard: the CSP must allow the inline script exactly as the built pages carry it, or every page loses its "js" class.
    import base64
    built = re.search(r"<script>(.*?)</script>", (OUT / "index.html").read_text()).group(1)
    if "sha256-" + base64.b64encode(hashlib.sha256(built.encode()).digest()).decode() not in csp():
        sys.exit("build-pages: the CSP hash doesn't match the inline <script> in index.html")
    print(f"built sitemap.xml ({len(pages)} pages + {len(mod_pages)} mod pages), robots.txt, _headers")


if __name__ == "__main__":
    main()
