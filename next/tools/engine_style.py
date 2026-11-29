#!/usr/bin/env python3
"""Puts a map style into the map engine's Java wrapper AAR.

Usage: engine_style.py <OsmAndCore_android.aar> <default.render.xml>

The OpenGL map engine draws with the copy of default.render.xml bundled in OsmAndCore_android.aar
(OsmAndCore_ResourcesBundle/map/styles/default.render.xml.qz, Qt qCompress format), so the
cyberNAV style (recolor.py) has to go in there. Same step as osmand-skin/apply.sh step 8.
"""
import os, shutil, struct, sys, zipfile, zlib

aar, style = sys.argv[1:3]
xml = open(style, "rb").read()
qz = struct.pack(">I", len(xml)) + zlib.compress(xml, 9)
tmp = aar + ".tmp"
hits = 0
with zipfile.ZipFile(aar) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    for item in zin.infolist():
        data = zin.read(item.filename)
        if item.filename.endswith("OsmAndCore_ResourcesBundle/map/styles/default.render.xml.qz"):
            data = qz
            hits += 1
        zout.writestr(item, data)
if hits != 1:
    os.remove(tmp)
    sys.exit(f"engine_style.py: expected 1 bundled default.render.xml.qz in {aar}, found {hits}")
shutil.move(tmp, aar)
print("engine map style replaced with the cyberNAV style")
