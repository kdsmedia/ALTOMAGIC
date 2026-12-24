# Branding

`altomagic-icon-source.png` is the 1024×1024 master used for every icon size.
It is currently the generated stand-in (`tools/draw_icon_master.py`). Drop the
final artwork over it — square, 1024×1024 or larger, no transparency needed —
and rerun the commands below to update all densities at once.

Then generate every size:

```bash
python3 tools/make_icons.py ALTOMEDIA/branding/altomagic-icon-source.png
```

Generated output:

| Target | Size |
| --- | --- |
| `mipmap-mdpi/ic_launcher.png` | 48×48 |
| `mipmap-hdpi/ic_launcher.png` | 72×72 |
| `mipmap-xhdpi/ic_launcher.png` | 96×96 |
| `mipmap-xxhdpi/ic_launcher.png` | 144×144 |
| `mipmap-xxxhdpi/ic_launcher.png` | 192×192 |
| `mipmap-*/ic_launcher_round.png` | same sizes, circular mask |
| `mipmap-*/ic_launcher_foreground.png` | 108 / 162 / 216 / 324 / 432 (adaptive layer) |
| `mipmap-*/ic_launcher_background.png` | same, flat `#0A0C10` |
| `ALTOMEDIA/play-store-icon-512.png` | 512×512, no alpha |
| `ALTOMEDIA/play-store-feature-graphic-1024x500.png` | 1024×500 |
