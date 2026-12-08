#!/usr/bin/env python3
"""Schreibt packaging/CodeAtlas.ico (ICO-Container mit PNG-Eintraegen 16-256 px) aus packaging/icon/CodeAtlas-*.png."""
import os
import struct

root = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..")
sizes = [16, 32, 64, 128, 256]
pngs = [open(os.path.join(root, "icon", "CodeAtlas-%d.png" % s), "rb").read() for s in sizes]
out = struct.pack("<HHH", 0, 1, len(sizes))
offset = 6 + 16 * len(sizes)
body = b""
for s, p in zip(sizes, pngs):
    out += struct.pack("<BBBBHHII", s % 256, s % 256, 0, 0, 1, 32, len(p), offset + len(body))
    body += p
open(os.path.join(root, "CodeAtlas.ico"), "wb").write(out + body)
