import React from 'react';
import {AbsoluteFill, interpolate, interpolateColors, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import hudTrack from '../tracks/hud4k.json';
import menuTrack from '../tracks/menu4k.json';
import {Captions, Cuts, EndCard, Pointer, Push, SAFE, Take, Track} from '../ui/Short';

/** One switch, as big as the screen allows. */
const Giant: React.FC = () => {
  const frame = useCurrentFrame();
  const on = beat(1);
  const k = useSpring(on, 'bouncy'), c = Math.min(1, Math.max(0, k * 1.2));
  const press = interpolate(frame, [on - 7, on, on + 12], [0, 1, 0], clamp);
  const px = interpolate(frame, [0, on - 7], [860, 560], {...clamp, easing: (x) => 1 - Math.pow(1 - x, 3)}), py = interpolate(frame, [0, on - 7], [1640, 1180], {...clamp, easing: (x) => 1 - Math.pow(1 - x, 3)});
  return (
    <AbsoluteFill style={{background: interpolateColors(c, [0, 1], [brand.color.bg, brand.color.accent])}}>
      <div style={{position: 'absolute', left: 110, top: 800, width: 860, height: 470, borderRadius: 235, padding: 46, transform: `scale(${1 - press * 0.035})`, background: interpolateColors(c, [0, 1], ['#1B1B20', '#FFFFFF']), boxShadow: 'inset 0 0 0 3px rgba(255,255,255,.13), 0 70px 110px rgba(0,0,0,.35)'}}>
        <div style={{width: 378, height: 378, borderRadius: 189, transform: `translateX(${mix(k, 0, 390)}px)`, background: interpolateColors(c, [0, 1], ['#FAFAFA', brand.color.accent]), boxShadow: '0 18px 40px rgba(0,0,0,.3)'}} />
      </div>
      <svg width="190" height="266" viewBox="0 0 20 28" style={{position: 'absolute', left: px, top: py, transform: `scale(${1 - press * 0.14})`, transformOrigin: '0 0', filter: 'drop-shadow(0 16px 22px rgba(0,0,0,.45))'}}>
        <path d="M1.500 1.500v20.200l5.300-4.900 3.500 8 3.700-1.600-3.500-7.900h7.200Z" fill="#fff" stroke="#111" strokeWidth="1.100" strokeLinejoin="round" />
      </svg>
      <Captions top={250} list={[{at: 0, text: <>Make it<br />yours.</>, size: 220}]} />
    </AbsoluteFill>
  );
};

/** A window onto a 4K take of the real client. Each stop is [frame, x, y, scale]: that point of the take sits just below the caption's middle. */
const Pan: React.FC<{src: string; track: {cursor: number[][]}; start?: number; stops: [number, number, number, number][]; children?: React.ReactNode}> = ({src, track, start = 0, stops, children}) => {
  const frame = useCurrentFrame();
  const ease = {...clamp, easing: (x: number) => 1 - Math.pow(1 - x, 3)};
  const at = stops.map((s) => s[0]);
  const v = (i: 1 | 2 | 3) => (stops.length > 1 ? interpolate(frame, at, stops.map((s) => s[i]), ease) : stops[0][i]);
  const s = v(3), X = Math.max(0, Math.min(3840 * s - 1080, v(1) * s - 540)), Y = Math.min(2160 * s - 1920 * 0.6, v(2) * s - 1130);
  return (
    <AbsoluteFill style={{background: brand.color.bg, overflow: 'hidden'}}>
      <Take src={src} w={3840} h={2160} x={-X} y={-Y} scale={s} start={start} />
      <Pointer track={track} x={-X} y={-Y} scale={s} start={start} size={78} />
      <AbsoluteFill style={{background: `linear-gradient(180deg, ${brand.color.bg} 0%, ${brand.color.bg} 27%, rgba(9,9,11,0) 40%, rgba(9,9,11,0) 78%, ${brand.color.bg} 100%)`}} />
      {children}
    </AbsoluteFill>
  );
};

type K = {x: number; y: number; w: number; label: string; hits: number[]};
/** Keys go down on these beats; tools/cues.json has the same list for the sound. */
export const TAPS = {W: [0.25, 2, 3.25], A: [0.75, 2.5], S: [1.25], D: [1.75, 3], L: [4, 4.5, 5, 5.5, 6, 6.5, 7], R: [5.25, 6.75]};
const U = 270, GG = 24;
const keys: K[] = [
  {x: 1, y: 0, w: 1, label: 'W', hits: TAPS.W}, {x: 0, y: 1, w: 1, label: 'A', hits: TAPS.A}, {x: 1, y: 1, w: 1, label: 'S', hits: TAPS.S}, {x: 2, y: 1, w: 1, label: 'D', hits: TAPS.D},
  {x: 0, y: 2, w: 1.5, label: 'LMB', hits: TAPS.L}, {x: 1.5, y: 2, w: 1.5, label: 'RMB', hits: TAPS.R},
];
const Keys: React.FC = () => {
  const frame = useCurrentFrame();
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <div style={{position: 'absolute', left: (1080 - 3 * U - 2 * GG) / 2, top: 640}}>
        {keys.map((k) => {
          const d = Math.max(0, ...k.hits.map((b) => interpolate(frame, [beat(b) - 2, beat(b), beat(b) + 5, beat(b) + 16], [0, 1, 1, 0], clamp)));
          return (
            <div key={k.label} className="font-sans" style={{position: 'absolute', left: k.x * (U + GG), top: k.y * (U + GG), width: k.w * U + (k.w - 1) * GG, height: U, borderRadius: 44, display: 'flex', alignItems: 'center', justifyContent: 'center', fontSize: k.label.length > 1 ? 92 : 128, fontWeight: 720, letterSpacing: '-.03em', color: '#fff', transform: `translateY(${d * 14}px) scale(${1 - d * 0.03})`, background: interpolateColors(d, [0, 1], ['#17171B', brand.color.accent]), boxShadow: `inset 0 0 0 3px rgba(255,255,255,.12), 0 ${mix(d, 26, 8)}px 0 #050506`}}>{k.label}</div>
          );
        })}
      </div>
      <Captions top={250} list={[{at: 0, text: 'Every key.', size: 190}, {at: 4, text: 'Every click.', size: 176}]} />
    </AbsoluteFill>
  );
};

const Fight: React.FC = () => (
  <AbsoluteFill>
    <Take src="duel_v.mp4" w={1080} h={1920} start={120} />
    <AbsoluteFill style={{background: 'linear-gradient(180deg, rgba(9,9,11,.55) 0%, rgba(9,9,11,0) 34%)'}} />
    <Captions top={SAFE.top + 60} shade list={[{at: 0, text: 'Your setup.', size: 176}, {at: 4, text: 'Your rules.', size: 176}]} />
  </AbsoluteFill>
);

export const SHORT_B = 44;
/** Short B, "Aesthetic flex": no music at first, only switches, keys and clicks. */
export const ShortB: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 4, 10, 18, 26, 34, SHORT_B]}>
      {[
        <Push key="g"><Giant /></Push>,
        <Pan key="m" src="menu4k.mp4" track={menuTrack} start={47} stops={[[0, 1560, 830, 1.15], [9, 1560, 830, 1.15], [27, 3360, 830, 1.15], [120, 3360, 880, 1.15], [152, 2900, 1260, 0.62]]}><Captions top={250} list={[{at: 0, text: <>Pick your<br />mods.</>, size: 190}]} /></Pan>,
        <Pan key="h" src="hud4k.mp4" track={hudTrack} start={6} stops={[[0, 3300, 1500, 1], [26, 3300, 1500, 1], [89, 2500, 1000, 1], [215, 2500, 1000, 1.07]]}><Captions top={250} list={[{at: 0, text: 'Drag it.', size: 220}, {at: 4, text: 'Drop it.', size: 220}]} /></Pan>,
        <Keys key="k" />, <Fight key="f" />, <EndCard key="e" />,
      ]}
    </Cuts>
    <Track name="short_b" />
  </AbsoluteFill>
);
