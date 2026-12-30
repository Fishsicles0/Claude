/**
 * Everything you'd want to change is here: name, colour, numbers, versions, address and sound.
 * Every video in the project reads this file.
 */
export const brand = {
  /** The brand name. Change this one line to rename every video. */
  name: 'Evade' as string,
  suffix: 'Client' as string,

  /** Logo files in /public. Set both to '' and the name is set in type instead (use that after a rename). */
  logoMark: 'brand/logo-mark.svg' as string,
  logoWord: 'brand/logo-word-large.png' as string,

  website: 'evadeclient.com' as string,

  color: {
    accent: '#E11D2E',
    accentSoft: 'rgba(225,29,46,.14)',
    bg: '#09090B',
    panel: '#101013',
    raised: '#17171B',
    text: '#FAFAFA',
    muted: '#A1A1AA',
    faint: '#5B5B64',
    line: 'rgba(255,255,255,.09)',
    lineStrong: 'rgba(255,255,255,.16)',
  },

  /** Shown on the end card. Add '1.8.9' here on the day 1.8.9 support is released, not before. */
  versions: ['1.21.11', '26.3'],

  counts: {mods: 128, cosmetics: 380},

  /**
   * Only measured numbers. When a faster run is measured, change the value AND its source line.
   * (A "1,200+ FPS" run has not been measured on any machine yet.)
   */
  metrics: {
    fps: {
      value: 165.9,
      label: 'FPS average',
      source: 'Measured in game, 9 December 2026: Ryzen 7 250 with built-in Radeon 780M graphics, Max FPS mode. Your numbers will vary.',
    },
    lows: {
      without: 4.5,
      with: 25.2,
      source: 'Crowded server lobby, one test machine with no graphics card, 854 x 480, Minecraft 1.21.11. Vanilla against Max FPS mode, 9 December 2026.',
    },
  },

  /** Performance mods the launcher sets up for you. Each belongs to its own author. */
  engine: ['Sodium', 'Lithium', 'FerriteCore', 'ImmediatelyFast', 'Entity Culling', 'More Culling', 'Krypton', 'BadOptimizations'],

  /** The Minecraft server. Its videos never mix with the client's. */
  network: {name: 'Evade Network' as string, icon: 'net/icon.webp' as string, ip: 'play.evadenetwork.com' as string},

  audio: {trailer: 'audio/trailer.wav', volume: 1},
};

export const fullName = `${brand.name} ${brand.suffix}`;
