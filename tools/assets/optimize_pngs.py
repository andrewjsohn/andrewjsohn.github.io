"""Lossless PNG optimisation (oxipng) for the rendered icons. Usage: python optimize_pngs.py <dir>"""
import os, sys
import oxipng
d = sys.argv[1]
for f in sorted(os.listdir(d)):
    if f.endswith('.png'):
        p = os.path.join(d, f); before = os.path.getsize(p)
        oxipng.optimize(p, level=4, strip=oxipng.StripChunks.safe())
        print(f, before, '->', os.path.getsize(p))
