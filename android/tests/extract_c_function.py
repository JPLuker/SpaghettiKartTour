#!/usr/bin/env python3
"""Copy C functions out of the game's sources verbatim, for host tests.

usage: extract_c_function.py OUT SOURCE NAME [NAME ...] [-- SOURCE NAME ...]

Each NAME is a function defined at column 0 in SOURCE ("void NAME(" or
"static void NAME(" ...). Its text, from the signature line to the first "}"
at column 0, is written to OUT, prefixed by a #line so compiler messages point
at the real file. The tests then run the shipped logic, not a copy of it: if
the game's function changes, the test runs the changed code. Fails loudly if a
function is missing, so a rename can't silently skip a test.
"""
import re
import sys


def extract(path, name):
    lines = open(path, encoding="utf-8").read().split("\n")
    sig = re.compile(r"^(static\s+)?(inline\s+)?[A-Za-z_][\w\s\*:]*\b" + re.escape(name) + r"\s*\(")
    for i, line in enumerate(lines):
        code = line.split("//")[0].rstrip()  # a prototype may carry a trailing comment
        if sig.match(line) and not code.endswith(";"):
            for j in range(i, len(lines)):
                if lines[j].startswith("}"):
                    return '#line %d "%s"\n' % (i + 1, path) + "\n".join(lines[i:j + 1]) + "\n"
    sys.exit("extract_c_function: %s not found in %s" % (name, path))


def main(argv):
    out, rest = argv[0], argv[1:]
    chunks, source = [], None
    expect_source = True
    for arg in rest:
        if arg == "--":
            expect_source = True
        elif expect_source:
            source, expect_source = arg, False
        else:
            chunks.append(extract(source, arg))
    open(out, "w", encoding="utf-8").write("\n".join(chunks))


if __name__ == "__main__":
    main(sys.argv[1:])
