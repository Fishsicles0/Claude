import React from 'react';
import {AbsoluteFill, OffthreadVideo, staticFile, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, mix, useSpring} from '../lib/motion';
import {ClickGui, Cursor, icons, Mod} from '../ui/ClickGui';
import {Display, Rise} from '../ui/Type';

const T0 = beat(9);
/** Scene frames where each switch flips. The game footage was filmed with the same mod turned on at the same moment. */
export const FLIPS = [84, 138, 195, 249];
const OPEN = beat(20) - T0;

const mods: Mod[] = [
  {name: 'Keystrokes', desc: 'Your keys and clicks, live', icon: icons.keys, onAt: FLIPS[0]},
  {name: 'Toggle Sprint', desc: 'Sprint without holding the key', icon: icons.sprint, onAt: FLIPS[1]},
  {name: 'Armor HUD', desc: 'Armour durability and supplies', icon: icons.armor, onAt: FLIPS[2]},
  {name: 'Hitboxes', desc: 'Outlines around players', icon: icons.hitbox, onAt: FLIPS[3]},
  {name: 'Zoom', desc: 'Hold a key to zoom in', icon: icons.zoom},
];

export const Interface: React.FC = () => {
  const frame = useCurrentFrame();
  const enter = useSpring(0, 'soft');
  const panel = useSpring(8, 'snap');
  const open = useSpring(OPEN, 'soft');
  // The game sits back and to the right while the menu is up, then takes the whole frame.
  const x = mix(open, mix(enter, 900, 286), 0), s = mix(open, mix(enter, 0.5, 0.63), 1), ry = mix(open, mix(enter, -26, -8), 0);
  const row = (i: number) => ({x: 108 + 632, y: 338 + i * 107});
  return (
    <AbsoluteFill style={{background: brand.color.bg, perspective: 2200}}>
      <AbsoluteFill style={{transform: `translateX(${x}px) rotateY(${ry}deg) scale(${s})`, borderRadius: mix(open, 26, 0), overflow: 'hidden', boxShadow: `0 0 0 ${mix(open, 1.5, 0)}px ${brand.color.lineStrong}`}}>
        <OffthreadVideo src={staticFile('footage/ad_toggle.mp4')} muted style={{width: '100%', height: '100%'}} />
        <AbsoluteFill style={{background: `linear-gradient(to top, rgba(9,9,11,${0.8 * open}), rgba(9,9,11,${0.5 * open}) 30%, rgba(9,9,11,0) 56%)`}} />
      </AbsoluteFill>
      <div style={{position: 'absolute', left: 108, top: 178, transform: `translateX(${mix(panel, -900, 0) - open * 1000}px) rotateY(${mix(panel, 40, 7)}deg)`, transformOrigin: '0 50%'}}>
        <ClickGui mods={mods} at={8} />
      </div>
      {open < 0.5 ? (
        <Cursor stops={[{at: 0, x: 1100, y: 1150}, {at: 46, x: 560, y: 560}, ...FLIPS.map((at, i) => ({at, ...row(i), click: true})), {at: OPEN, x: 820, y: 780}]} />
      ) : null}
      <div style={{position: 'absolute', left: 84, bottom: 236}}>
        <Display size={104}><Rise at={OPEN + 8}>{brand.counts.mods} mods.</Rise> <Rise at={OPEN + 28}><span style={{color: '#B9B9C2'}}>Turn on what you use.</span></Rise></Display>
      </div>
    </AbsoluteFill>
  );
};
