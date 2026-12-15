Rebuild: put banner.html + shot.js next to bg-full.png (PNG of evadenetwork-site coming-soon-v6 assets/bg.webp), favicon.svg and the Montserrat woff2 files.
`node shot.js 24` -> banner-468x60.png + 24 shine frames; copy f023 to f024..f059 (hold).
GIF: ffmpeg -framerate 24 -i f%03d.png -vf "split[a][b];[a]palettegen=max_colors=256:stats_mode=full[p];[b][p]paletteuse=dither=none:diff_mode=rectangle" -loop 0 banner-468x60.gif
(dither=none: dithered versions showed grain in the red sky; this one is closest to the PNG.)
