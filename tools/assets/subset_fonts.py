"""Subset the Android app's TTFs to WOFF2 for the web app."""
import os, sys
from fontTools import subset
from fontTools.ttLib import TTFont

SRC, OUT = sys.argv[1], sys.argv[2]
FONTS = {
    'cinzel_semibold.ttf': 'cinzel-600', 'cinzel_bold.ttf': 'cinzel-700', 'cinzel_black.ttf': 'cinzel-900',
    'inter_regular.ttf': 'inter-400', 'inter_medium.ttf': 'inter-500', 'inter_semibold.ttf': 'inter-600',
    'inter_bold.ttf': 'inter-700', 'inter_extrabold.ttf': 'inter-800',
}
RANGES = [
    (0x0020, 0x007E),  # Basic Latin
    (0x00A0, 0x00FF),  # Latin-1 Supplement (incl. middle dot, multiplication sign)
    (0x0100, 0x017F),  # Latin Extended-A
    (0x0192, 0x0192), (0x0218, 0x021B), (0x0237, 0x0237),
    (0x02BB, 0x02BC), (0x02C6, 0x02C7), (0x02C9, 0x02C9), (0x02D8, 0x02DD),
    (0x1E9E, 0x1E9E),
    (0x2000, 0x206F),  # General Punctuation (dashes, quotes, bullets, ellipsis, bidi marks)
    (0x2070, 0x2070), (0x2074, 0x2079),  # superscript digits
    (0x20AC, 0x20AC),  # euro
    (0x2113, 0x2113), (0x2116, 0x2116), (0x2122, 0x2122), (0x2126, 0x2126),
    (0x2190, 0x21FF),  # Arrows
    (0x2212, 0x2212), (0x2215, 0x2215), (0x2219, 0x2219), (0x221E, 0x221E),
    (0x2248, 0x2248), (0x2260, 0x2260), (0x2264, 0x2265),
    (0x2303, 0x2303), (0x2318, 0x2318), (0x2325, 0x2326), (0x232B, 0x232B),
    (0x25A0, 0x25FF),  # Geometric Shapes
    (0x2605, 0x2606),  # stars
    (0x2660, 0x2667),  # card suits
    (0x2713, 0x2718),  # check marks and crosses
    (0x2764, 0x2764),
    (0xFEFF, 0xFEFF), (0xFFFD, 0xFFFD),
]
UNICODES = [u for a, b in RANGES for u in range(a, b + 1)]
FEATURES = ['*']  # keep every OpenType layout feature (kerning, ligatures, tabular figures, ...)

os.makedirs(OUT, exist_ok=True)
for src, name in FONTS.items():
    font = TTFont(os.path.join(SRC, src))
    opts = subset.Options()
    opts.flavor = 'woff2'
    opts.layout_features = FEATURES
    opts.name_IDs = ['*']
    opts.name_languages = [0x409]
    opts.hinting = False
    opts.notdef_outline = True
    opts.glyph_names = False
    opts.drop_tables += ['DSIG']
    sub = subset.Subsetter(options=opts)
    sub.populate(unicodes=UNICODES)
    sub.subset(font)
    path = os.path.join(OUT, name + '.woff2')
    font.flavor = 'woff2'
    font.save(path)
    cmap = font.getBestCmap()
    feats = sorted({fr.FeatureTag for t in ('GSUB', 'GPOS') if t in font for fr in font[t].table.FeatureList.FeatureRecord})
    missing = ''.join(c for c in '★✓✕×−…·•→←' if ord(c) not in cmap)
    print(f'{name}.woff2 {os.path.getsize(path)} bytes, {len(cmap)} chars, features {",".join(feats)}; missing: {missing or "none"}')
