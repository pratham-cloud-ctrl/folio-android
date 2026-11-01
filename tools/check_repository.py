#!/usr/bin/env python3
"""Check inline Markdown/HTML links, anchors, fences, JSON and SVG without dependencies."""

from collections import Counter
from html import unescape
from pathlib import Path
import json
import re
import subprocess
import sys
from urllib.parse import unquote, urlsplit
import xml.etree.ElementTree as ET

ROOT = Path(__file__).resolve().parent.parent


def repository_files():
    result = subprocess.run(
        ["git", "ls-files", "--cached", "--others", "--exclude-standard", "-z"],
        cwd=ROOT, check=True, capture_output=True,
    )
    return sorted({
        ROOT / name.decode("utf-8")
        for name in result.stdout.split(b"\0") if name
        and not name.startswith((b"Still/", b"tools/local/"))
    })


def without_fences(text, path, errors):
    lines, fence = [], None
    for line in text.splitlines():
        marker = re.match(r"^\s{0,3}(`{3,}|~{3,})(.*)$", line)
        if fence:
            if marker and marker[1][0] == fence[0] and len(marker[1]) >= fence[1] and not marker[2].strip():
                fence = None
            lines.append("")
        elif marker:
            fence = (marker[1][0], len(marker[1]))
            lines.append("")
        else:
            lines.append(line)
    if fence:
        errors.append(f"{path.relative_to(ROOT)}: unclosed code fence")
    return "\n".join(lines)


def anchors(text):
    found, repeats = set(), Counter()
    for title in re.findall(r"^\s{0,3}#{1,6}\s+(.+?)\s*#*\s*$", text, re.MULTILINE):
        title = re.sub(r"<[^>]+>", "", unescape(title)).lower()
        slug = re.sub(r"[^\w\s-]", "", title).replace(" ", "-")
        count = repeats[slug]
        repeats[slug] += 1
        found.add(f"{slug}-{count}" if count else slug)
    found.update(re.findall(r'(?:id|name)=["\']([^"\']+)["\']', text))
    return found


def check_link(source, link, errors):
    link = unescape(link.strip().strip("<>"))
    parsed = urlsplit(link)
    if parsed.scheme or parsed.netloc:
        return  # External links are deliberately not fetched.
    target = (ROOT / unquote(parsed.path.lstrip("/")) if parsed.path.startswith("/")
              else source.parent / unquote(parsed.path)) if parsed.path else source
    target = target.resolve()
    if not target.is_relative_to(ROOT):
        errors.append(f"{source.relative_to(ROOT)}: link leaves repository: {link}")
    elif not target.exists():
        errors.append(f"{source.relative_to(ROOT)}: missing target: {link}")
    elif parsed.fragment and target.suffix == ".md":
        clean = without_fences(target.read_text(encoding="utf-8-sig"), target, [])
        if unquote(parsed.fragment) not in anchors(clean):
            errors.append(f"{source.relative_to(ROOT)}: missing heading anchor: {link}")


def main():
    errors, documents, links, json_files, svg_files = [], 0, 0, 0, 0
    for path in repository_files():
        if not path.is_file():
            continue
        if path.suffix == ".md":
            documents += 1
            text = without_fences(path.read_text(encoding="utf-8-sig"), path, errors)
            targets = re.findall(r"!?\[[^\]\n]*\]\(([^)\n]+)\)", text)
            targets += re.findall(r'(?:src|href)=["\']([^"\']+)["\']', text)
            for target in targets:
                links += 1
                check_link(path, target, errors)
        elif path.suffix == ".json":
            json_files += 1
            try:
                json.loads(path.read_text(encoding="utf-8-sig"))
            except (ValueError, UnicodeError) as exc:
                errors.append(f"{path.relative_to(ROOT)}: invalid JSON: {exc}")
        elif path.suffix == ".svg":
            svg_files += 1
            try:
                root = ET.parse(path).getroot()
                if root.tag != "{http://www.w3.org/2000/svg}svg":
                    raise ValueError("expected an SVG root element")
            except (ET.ParseError, ValueError) as exc:
                errors.append(f"{path.relative_to(ROOT)}: invalid SVG: {exc}")
    if errors:
        print("\n".join(errors), file=sys.stderr)
        return 1
    print(f"Repository checks passed: {documents} Markdown files, {links} links, "
          f"{json_files} JSON files, {svg_files} SVG files. External URLs were not fetched.")
    return 0


if __name__ == "__main__":
    sys.exit(main())
