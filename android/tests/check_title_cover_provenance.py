#!/usr/bin/env python3
"""The title's bundled cover scene ships only with its provenance.

android/app/src/main/assets/title/ is where a cleared, non-AI cover scene goes
(TitleArt.BUNDLED). Every file there other than PROVENANCE.md must be named in
PROVENANCE.md, which must give the author, the source, a licence that allows
redistribution in the APK, and say the picture is not AI-generated. No ROM
data, captures or Nintendo artwork belong there at all (docs/ASSETS.md).

Usage: check_title_cover_provenance.py [assets/title dir]
       check_title_cover_provenance.py --self-test
"""
import os
import re
import sys
import tempfile

DEFAULT = "android/app/src/main/assets/title"
REQUIRED = {
    "Author": r"^\s*[-*]?\s*Author:\s*\S",
    "Source": r"^\s*[-*]?\s*Source:\s*\S",
    "Licence": r"^\s*[-*]?\s*Licen[cs]e:\s*\S",
    "AI-generated: no": r"^\s*[-*]?\s*AI-generated:\s*no\b",
}
FORBIDDEN = re.compile(r"\b(nintendo|mario kart|mk64|rom dump|screenshot|screen capture|captured)\b", re.I)


def problems(folder):
    if not os.path.isdir(folder):
        return []  # Nothing bundled: the title uses the branded cover.
    files = sorted(f for f in os.listdir(folder) if f != "PROVENANCE.md")
    if not files:
        return []
    prov = os.path.join(folder, "PROVENANCE.md")
    if not os.path.isfile(prov):
        return [f"{folder}: {', '.join(files)} bundled without PROVENANCE.md"]
    text = open(prov, encoding="utf-8").read()
    out = []
    for name in files:
        if name not in text:
            out.append(f"{prov}: {name} is not described")
    for label, pattern in REQUIRED.items():
        if not re.search(pattern, text, re.I | re.M):
            out.append(f"{prov}: missing '{label}'")
    hit = FORBIDDEN.search(text)
    if hit:
        out.append(f"{prov}: names '{hit.group(0)}': no Nintendo art, ROM data or captures may be bundled")
    return out


def self_test():
    good = ("# Title cover\n\ncover.webp\n- Author: A. Painter\n- Source: commissioned for this project\n"
            "- Licence: CC BY 4.0\n- AI-generated: no\n")
    cases = [
        ({}, True),
        ({"PROVENANCE.md": good}, True),
        ({"cover.webp": "x", "PROVENANCE.md": good}, True),
        ({"cover.webp": "x"}, False),
        ({"cover.webp": "x", "PROVENANCE.md": good.replace("- AI-generated: no\n", "")}, False),
        ({"cover.webp": "x", "PROVENANCE.md": good.replace("AI-generated: no", "AI-generated: yes")}, False),
        ({"cover.webp": "x", "PROVENANCE.md": good.replace("cover.webp\n", "")}, False),
        ({"cover.webp": "x", "PROVENANCE.md": good + "Based on a Mario Kart 64 screenshot.\n"}, False),
    ]
    for files, ok in cases:
        root = tempfile.mkdtemp(prefix="title-cover-")
        folder = os.path.join(root, "title")
        os.mkdir(folder)
        for name, body in files.items():
            with open(os.path.join(folder, name), "w", encoding="utf-8") as f:
                f.write(body)
        found = problems(folder)
        assert (not found) == ok, (files.keys(), found)
    assert problems(os.path.join(tempfile.mkdtemp(prefix="title-cover-"), "absent")) == []
    print("title cover provenance checker: self-test passed")


if __name__ == "__main__":
    if sys.argv[1:] == ["--self-test"]:
        self_test()
        sys.exit(0)
    found = problems(sys.argv[1] if len(sys.argv) > 1 else DEFAULT)
    for p in found:
        print(f"::error::{p}")
    if not found:
        print("title cover: nothing bundled without provenance")
    sys.exit(1 if found else 0)
