"""Checks that the built exchange OpenAPI reference renders in a browser.

Serves the built site on the loopback under its base path, opens the reference in headless Chrome
and fails unless Redoc drew the document's title and a menu entry for each of its tags. It also
fails when `reference.css` sets a Redoc variable that the bundle does not know, because the page
would then silently lose that part of the design.
"""

import argparse
import functools
import html
import http.server
import json
import pathlib
import re
import shutil
import subprocess
import sys
import tempfile
import threading

BROWSERS = ("google-chrome", "chrome", "chromium", "chromium-browser")
RENDER_BUDGET_MS = 20_000
BROWSER_TIMEOUT_S = 120
DECLARED = re.compile(r"^\s*(--[a-z0-9-]+):", re.MULTILINE)


class QuietHandler(http.server.SimpleHTTPRequestHandler):
    """Serves files without logging a line per request."""

    def log_message(self, format, *args):
        """Drops the access log line.

        Args:
            format: the log format.
            args: the values of the format.
        """


def missing_from_page(dom: str, document: dict) -> list[str]:
    """Compares the rendered page with the document it shows.

    Args:
        dom: the page's serialised DOM after rendering.
        document: the parsed OpenAPI document.

    Returns:
        One line per part of the document the page does not show.
    """
    problems = []
    title = document["info"]["title"]
    headings = [
        html.unescape(re.sub(r"<[^>]+>", "", heading))
        for heading in re.findall(r"<h1\b.*?</h1>", dom, re.DOTALL)
    ]
    if not any(title in heading for heading in headings):
        problems.append(f"no heading shows the title {title!r}")
    operations = [
        operation
        for path in document["paths"].values()
        for operation in path.values()
        if isinstance(operation, dict)
    ]
    tags = {tag for operation in operations for tag in operation.get("tags", [])}
    if not tags:
        problems.append("the document has no tagged operation to look for")
    for tag in sorted(tags):
        if f'href="#/{tag}"' not in dom:
            problems.append(f"the menu has no entry for the tag {tag!r}")
    return problems


def unknown_variables(theme: str, bundle: str) -> list[str]:
    """Finds the variables the theme sets that the Redoc bundle never mentions.

    Args:
        theme: the text of reference.css.
        bundle: the text of the Redoc bundle.

    Returns:
        One line per unknown variable.
    """
    known = set(re.findall(r"--[a-z0-9-]+", bundle))
    return [
        f"reference.css sets {name}, which the Redoc bundle does not use"
        for name in sorted(set(DECLARED.findall(theme)) - known)
    ]


def render(browser: str, url: str) -> str:
    """Opens a page in headless Chrome and returns its DOM once its scripts have run.

    Args:
        browser: the browser executable.
        url: the page to open.

    Returns:
        The serialised DOM.
    """
    with tempfile.TemporaryDirectory(ignore_cleanup_errors=True) as profile:
        return subprocess.run(
            [
                browser,
                "--headless",
                "--disable-gpu",
                "--no-first-run",
                f"--user-data-dir={profile}",
                f"--virtual-time-budget={RENDER_BUDGET_MS}",
                "--dump-dom",
                url,
            ],
            check=True,
            stdout=subprocess.PIPE,
            timeout=BROWSER_TIMEOUT_S,
        ).stdout.decode("utf-8")


def check(site: pathlib.Path, base: str, browser: str) -> list[str]:
    """Renders the reference of a built site and checks it.

    Args:
        site: the directory of the built site.
        base: the path the site is published under, such as `basetool`.
        browser: the browser executable.

    Returns:
        One line per problem found.
    """
    reference = site / "reference"
    document = json.loads((reference / "openapi.json").read_text(encoding="utf-8"))
    problems = unknown_variables(
        (site / "assets/css/reference.css").read_text(encoding="utf-8"),
        (reference / "redoc.standalone.js").read_text(encoding="utf-8"),
    )
    with tempfile.TemporaryDirectory() as root:
        shutil.copytree(site, pathlib.Path(root) / base)
        handler = functools.partial(QuietHandler, directory=root)
        with http.server.ThreadingHTTPServer(("127.0.0.1", 0), handler) as server:
            threading.Thread(target=server.serve_forever, daemon=True).start()
            dom = render(browser, f"http://127.0.0.1:{server.server_port}/{base}/reference/")
            server.shutdown()
    return problems + missing_from_page(dom, document)


def selftest() -> None:
    """Proves an empty page, a missing menu entry and an unknown variable are reported."""
    document = {
        "info": {"title": "A & B"},
        "paths": {"/x": {"get": {"tags": ["one"]}, "post": {"tags": ["two"]}, "summary": "s"}},
    }
    menu = '<a href="#/one">one</a><a href="#/two">two</a>'
    assert missing_from_page(f"{menu}<h1><b>A &amp; B</b> (1.0)</h1>", document) == []
    assert len(missing_from_page('<div id="redoc"></div>', document)) == 3
    assert missing_from_page('<h1>A &amp; B</h1><a href="#/one">one</a>', document) == [
        "the menu has no entry for the tag 'two'"
    ]
    assert missing_from_page("<h1>C</h1>", {"info": {"title": "C"}, "paths": {}}) == [
        "the document has no tagged operation to look for"
    ]
    theme = ":root {\n    --known: red;\n    --gone: var(--ours);\n}\n"
    assert unknown_variables(theme, "a{color:var(--known)}") == [
        "reference.css sets --gone, which the Redoc bundle does not use"
    ]
    print("selftest ok")


def main() -> int:
    """Checks a built site, or runs the self-test with --selftest.

    Returns:
        The exit status.
    """
    parser = argparse.ArgumentParser(description=__doc__)
    parser.add_argument("--selftest", action="store_true")
    parser.add_argument("--site", type=pathlib.Path, default=pathlib.Path("build/exchange-pages"))
    parser.add_argument("--base", default="basetool")
    parser.add_argument("--browser", default=next(filter(shutil.which, BROWSERS), None))
    args = parser.parse_args()
    if args.selftest:
        selftest()
        return 0
    if not args.browser:
        parser.error(f"none of {', '.join(BROWSERS)} is on PATH; pass --browser")
    problems = check(args.site, args.base, args.browser)
    for problem in problems:
        print(f"::error::{problem}")
    if not problems:
        print("the reference renders")
    return 1 if problems else 0


if __name__ == "__main__":
    sys.exit(main())
