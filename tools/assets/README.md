# Asset build scripts

These rebuild the web app's fonts and icons from the Android app's sources. The outputs are
committed, so you only need these after changing those sources.

```bash
pip install fonttools brotli pyoxipng
python subset_fonts.py ../../android/hit-stay/app/src/main/res/font ../../hit-stay/fonts   # WOFF2 subsets
node make-icons.cjs ../../hit-stay/icons                                                   # SVG + PNG icons (needs Playwright's Chromium)
python optimize_pngs.py ../../hit-stay/icons                                               # lossless PNG optimisation
```
