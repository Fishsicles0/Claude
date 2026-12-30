# Evade video suite

Every Evade video, as code. Remotion (React + TypeScript + Tailwind), 60 fps, cut to a 130 BPM soundtrack that we made ourselves.

## Set up

You need Node 20 or newer.

```bash
npm install
npm run studio      # preview, scrub and edit in the browser
```

From an empty folder, the same project starts with:

```bash
npm init -y
npm i remotion@4.0.552 @remotion/cli@4.0.552 @remotion/bundler@4.0.552 @remotion/renderer@4.0.552 @remotion/fonts@4.0.552 @remotion/tailwind-v4@4.0.552 react@19 react-dom@19 tailwindcss@4
npm i -D typescript @types/react
```

## Render

High-bitrate H.264, 1920 x 1080, 60 fps:

```bash
npx remotion render Trailer out/evade-trailer.mp4 --codec=h264 --video-bitrate=40M --x264-preset=slow --pixel-format=yuv420p --color-space=bt709 --image-format=png --audio-codec=aac --audio-bitrate=320k
```

4K for YouTube: add `--scale=2` and use `--video-bitrate=80M`. The type and graphics are drawn at full 4K. The game footage is 1080p.

Any other video: put its name where it says `Trailer`.

| Name | What it is | Size | Length |
| --- | --- | --- | --- |
| `Trailer` | Main commercial | 1920 x 1080 | 30 s |
| `ModWall` | All 128 mods switching on | 1920 x 1080 | 20.8 s |
| `ShortA` | Performance shock | 1080 x 1920 | 20.3 s |
| `ShortB` | Aesthetic flex | 1080 x 1920 | 20.3 s |
| `ShortC` | Anti-paywall | 1080 x 1920 | 20.3 s |
| `ShortClips` | Evade Clips | 1080 x 1920 | 22.2 s |
| `ShortCosmetics` | New cosmetics | 1080 x 1920 | 18.5 s |
| `ShortSite` | The website | 1080 x 1920 | 18.5 s |
| `ShortLauncher` | The launcher | 1080 x 1920 | 18.5 s |
| `NetHcf`, `NetHcfTall` | Evade Network, HCF 2.0 | wide, vertical | 25.8 s |
| `NetKitpvp`, `NetKitpvpTall` | Evade Network, KitPvP | wide, vertical | 20.3 s |

## Change the brand

Open `src/brandConfig.ts`. Name, colour, logo files, address, versions, counts, FPS numbers and the soundtrack are all there. After a rename, set `logoMark` and `logoWord` to `''` and the new name is set in type.

Only measured numbers belong in `metrics`. Each one has a `source` line that the videos show on screen, so change both together.

## Change the sound

Replace a file in `public/audio` with any 130 BPM track of the same length and the cuts still land on the beat. To rebuild ours: `python3 tools/music.py trailer` (needs numpy and scipy). `tools/cues.json` says what plays when.

## Where things are

- `src/scenes` the five scenes of the trailer
- `src/shorts` the vertical videos
- `src/ui` type, the menu, captions, end card
- `public/audio` is made by `python3 tools/music.py` and also ships with the project files
- `public/footage` real in-game takes, filmed with the client's own test harness (`FootageAds.java` in the client repo). They are too big for git, so they ship as five zips, `evade-footage-1-of-5.zip` to `5-of-5.zip`. Unzip all five into the same place as the code zip, so the clips land in `suite/public/footage`
- `tools/site-film.cjs` films the website one exact frame at a time
