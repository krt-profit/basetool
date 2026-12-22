"""Builds standalone.html and serves it under the frontend's Content-Security-Policy.

``python build.py`` writes the file, ``python build.py serve [port]`` also serves it.
"""

import base64
import http.server
import pathlib
import re
import secrets
import sys

HERE = pathlib.Path(__file__).resolve().parent
DS = HERE.parents[2] / ".claude" / "skills" / "das-kartell-design"
SCRIPTS = [
    "data.js",
    "model.js",
    "graphics.js",
    "places.js",
    "paths.js",
    "variants.js",
    "layers.js",
    "scene.js",
    "specimen.js",
    "app.js",
    "details.js",
    "pages.js",
    "ui.js",
]
WEIGHTS = {"Light": 300, "Regular": 400, "Bold": 700}
CSP = (
    "default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'; "
    "img-src 'self' data:; font-src 'self' data:; style-src 'self' 'nonce-{n}'; style-src-attr 'none'; "
    "script-src 'nonce-{n}' 'strict-dynamic'; require-trusted-types-for 'script'; trusted-types krt-html krt-fragment"
)


def css() -> str:
    """Returns Lato as data URIs, the design system's styles and the prototype's own."""
    parts = []
    for name, weight in WEIGHTS.items():
        data = base64.b64encode((DS / "fonts" / f"Lato-{name}.woff2").read_bytes()).decode("ascii")
        parts.append(
            f"@font-face {{ font-family: 'Lato'; src: url(data:font/woff2;base64,{data}) format('woff2'); font-weight: {weight}; }}"
        )
    for file in (DS / "tokens.css", DS / "components" / "bundle.css", HERE / "prototype.css"):
        text = file.read_text(encoding="utf-8")
        parts.append(re.sub(r"@font-face\s*\{[^}]*\}|@import[^;]*;", "", text))
    return "\n".join(parts)


def names(block: str, arrow: str) -> str:
    """Turns an import or export list into object-pattern entries."""
    pairs = [p.split(" as ") for p in (x.strip() for x in block.split(",")) if p]
    return ",".join(f"{p[0]}{arrow}{p[-1]}" if arrow == ":" else f"{p[-1]}:{p[0]}" for p in pairs)


def three() -> str:
    """Wraps the ES modules of three.js into one classic script that defines THREE."""
    vendor = HERE / "vendor"
    core = (vendor / "three.core.min.js").read_text(encoding="utf-8")
    core = re.sub(r"export\{([^}]*)\};?\s*$", lambda m: f"return{{{names(m[1], '')}}};", core)
    main = (vendor / "three.module.min.js").read_text(encoding="utf-8")
    main = re.sub(
        r'import\{([^}]*)\}from"[^"]*";', lambda m: f"const{{{names(m[1], ':')}}}=CORE;", main
    )
    main = re.sub(r'export\{[^}]*\}from"[^"]*";', "", main)
    main = re.sub(
        r"export\{([^}]*)\};?\s*$", lambda m: f"return{{...CORE,{names(m[1], '')}}};", main
    )
    orbit = (vendor / "OrbitControls.js").read_text(encoding="utf-8")
    orbit = re.sub(r"import \{([^}]*)\} from 'three';", r"const {\1} = THREE;", orbit)
    orbit = re.sub(r"export \{[^}]*\};", "return OrbitControls;", orbit)
    return (
        f"const THREE = (() => {{ const CORE = (() => {{ {core}\n }})();\n{main}\n }})();\n"
        f"THREE.OrbitControls = (() => {{ {orbit}\n }})();"
    )


def build() -> str:
    """Assembles the page and writes standalone.html."""
    sprite = re.sub(
        r"<\?xml[^>]*\?>", "", (DS / "assets" / "krt-icons.svg").read_text(encoding="utf-8")
    ).strip()
    sprite = sprite.replace('style="display:none"', 'class="sm-sprite"', 1)
    js = "\n".join([three(), *((HERE / n).read_text(encoding="utf-8") for n in SCRIPTS)])
    page = (HERE / "index.html").read_text(encoding="utf-8")
    page = (
        page.replace("{{CSS}}", css())
        .replace("{{SPRITE}}", sprite)
        .replace("{{JS}}", js.replace("</script", "<\\/script"))
    )
    (HERE / "standalone.html").write_text(
        page.replace("{{NONCE}}", "prototype"), encoding="utf-8", newline="\n"
    )
    print(f"standalone.html: {len(page) // 1024} KiB")
    return page


class Handler(http.server.BaseHTTPRequestHandler):
    """Serves the freshly built page with a new nonce per request."""

    def do_GET(self) -> None:
        """Answers every path with the page."""
        nonce = secrets.token_urlsafe(16)
        body = build().replace("{{NONCE}}", nonce).encode("utf-8")
        self.send_response(200)
        self.send_header("Content-Type", "text/html; charset=utf-8")
        self.send_header("Content-Security-Policy", CSP.replace("{n}", nonce))
        self.send_header("Cache-Control", "no-store")
        self.end_headers()
        self.wfile.write(body)


if __name__ == "__main__":
    build()
    if sys.argv[1:2] == ["serve"]:
        port = int(sys.argv[2]) if len(sys.argv) > 2 else 18766
        http.server.ThreadingHTTPServer(("127.0.0.1", port), Handler).serve_forever()
