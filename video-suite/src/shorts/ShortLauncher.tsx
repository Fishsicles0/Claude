import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Captions, Cuts, EndCard, Pic, Track} from '../ui/Short';

/** The launcher window is 1180 x 720. Pictures of it are the real pages (tools/launcher-shots). */
const W = 1180, H = 720;
/** Camera on the window: the point u,v of the window sits at x,y of the picture, at `s` pixels per window pixel. */
type Cam = {u: number; v: number; s: number};
const FLOOR = 640;
const Win: React.FC<{src: string; cam: Cam; x?: number; y?: number; edge?: string}> = ({src, cam: at, x = 540, y = 1150, edge = 'rgba(255,255,255,.12)'}) => {
  const cam = {...at, s: at.s * (1 + useCurrentFrame() * 0.0005)}; // never quite still
  return (
  <div style={{position: 'absolute', left: 0, top: 0, transform: `translate(${x - cam.u * cam.s}px, ${y - cam.v * cam.s}px)`, width: W * cam.s, height: H * cam.s, borderRadius: 14 * cam.s, overflow: 'hidden', boxShadow: `0 0 0 2px ${edge}, 0 60px 140px rgba(0,0,0,.45)`}}>
    <Pic src={`ui/launcher/${src}`} style={{width: W * cam.s, height: H * cam.s, display: 'block'}} />
  </div>
  );
};
const between = (a: Cam, b: Cam, k: number): Cam => ({u: mix(k, a.u, b.u), v: mix(k, a.v, b.v), s: a.s * Math.pow(b.s / a.s, k)});
/** Solid at the top so the words never sit on the window. */
const Top: React.FC<{c?: string}> = ({c = brand.color.bg}) => <AbsoluteFill style={{background: `linear-gradient(180deg, ${c} 0, ${c} ${FLOOR - 90}px, rgba(9,9,11,0) ${FLOOR + 40}px)`}} />;

const Press: React.FC = () => {
  const frame = useCurrentFrame();
  const go = useSpring(beat(1.5), 'heavy');
  const cam = between({u: 480, v: 290, s: 1.35}, {u: 300, v: 406, s: 3.1}, Math.min(1, go));
  const hand = useSpring(beat(3.4), 'heavy');
  const hit = beat(5.4), press = interpolate(frame, [hit - 3, hit, hit + 8], [0, 1, 0], clamp);
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <Win src="home.jpg" cam={{...cam, s: cam.s * (1 - press * .02)}} />
      <svg width={150} height={210} viewBox="0 0 20 28" style={{position: 'absolute', left: mix(hand, 1150, 560), top: mix(hand, 1700, 1105), transform: `scale(${1 - press * .16})`, transformOrigin: '0 0', filter: 'drop-shadow(0 8px 14px rgba(0,0,0,.55))'}}>
        <path d="M1.500 1.500v20.200l5.300-4.900 3.500 8 3.700-1.600-3.500-7.900h7.200Z" fill="#fff" stroke="#111" strokeWidth="1.200" strokeLinejoin="round" />
      </svg>
      <Top />
      <Captions top={220} list={[{at: 0, text: <>One launcher.</>, size: 150}, {at: 2, text: <>Press Play.</>, size: 170}]} />
    </AbsoluteFill>
  );
};

const Load: React.FC = () => {
  const frame = useCurrentFrame();
  const p = Math.round(interpolate(frame, [4, beat(5)], [0, 40], clamp));
  const open = frame >= beat(6);
  const k = useSpring(beat(6), 'slam');
  const cam = between({u: 478, v: 300, s: 1.46}, {u: 678, v: 270, s: 2.5}, interpolate(frame, [0, beat(6)], [0, 1], clamp));
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <Win src={open ? 'launching.jpg' : `play-${String(p).padStart(2, '0')}.jpg`} cam={open ? {u: 478, v: 300, s: mix(k, 1.62, 1.46)} : cam} />
      <Top />
      <Captions top={220} list={[{at: 0, text: <>It updates<br />itself.</>, size: 170}, {at: 6, text: <>Then you're<br />playing.</>, size: 170}]} />
    </AbsoluteFill>
  );
};

const Versions: React.FC = () => {
  const frame = useCurrentFrame();
  const k = useSpring(0, 'snap'), z = useSpring(beat(3), 'snap');
  const wide: Cam = {u: 452, v: 325, s: 1.5};
  const cam = frame < beat(3) ? {...wide, v: mix(k, 60, 325)} : between(wide, {u: 290, v: 500, s: 2.7}, z);
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <Win src="versions.jpg" cam={cam} />
      <Top />
      <Captions top={220} list={[{at: 0, text: <>Pick your<br />Minecraft.</>, size: 170}, {at: 3, text: <>Even {brand.versions[brand.versions.length - 1]}.</>, size: 180}]} />
    </AbsoluteFill>
  );
};

const Setups: React.FC = () => {
  const frame = useCurrentFrame();
  const k = useSpring(0, 'snap'), z = useSpring(beat(3), 'heavy');
  const list: Cam = {u: 275, v: 330, s: 2.7}, page: Cam = {u: 800, v: 330, s: 1.42};
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <Win src={frame < beat(3) ? 'instances.jpg' : 'instances-builds.jpg'} cam={frame < beat(3) ? {...list, u: mix(k, -60, 275)} : between(list, page, Math.min(1, z))} />
      <Top />
      <Captions top={220} list={[{at: 0, text: <>A setup for<br />every game.</>, size: 160}, {at: 3, text: <>Own mods.<br />Own settings.</>, size: 150}]} />
    </AbsoluteFill>
  );
};

/** The whole window changes colour on every beat, and so does the room behind it. */
const LOOKS: [string, string, string][] = [['home.jpg', '#E11D2E', '#fff'], ['home-1.jpg', '#F97316', '#09090B'], ['home-2.jpg', '#22C55E', '#09090B'], ['home-4.jpg', '#3D8BFF', '#fff'], ['home-light.jpg', '#FAFAFA', '#09090B'], ['home.jpg', '#09090B', '#fff']];
const Colours: React.FC = () => {
  const frame = useCurrentFrame();
  const i = Math.min(LOOKS.length - 1, LOOKS.findIndex((_, n) => frame < beat(26 + n + 1) - beat(26)) === -1 ? LOOKS.length - 1 : LOOKS.findIndex((_, n) => frame < beat(26 + n + 1) - beat(26)));
  const [src, bg, ink] = LOOKS[i];
  const since = frame - (beat(26 + i) - beat(26));
  const pop = interpolate(since, [0, 9], [1.035, 1], clamp);
  return (
    <AbsoluteFill style={{background: bg}}>
      <Win src={src} cam={{u: 60, v: 360, s: 1.62 * pop}} x={150} y={1250} edge="rgba(9,9,11,.25)" />
      <Captions top={220} list={[{at: 0, text: <>Make it<br />your colour.</>, size: 170, color: ink, }]} />
    </AbsoluteFill>
  );
};

export const SHORT_LAUNCHER = 40;
export const ShortLauncher: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 6, 14, 20, 26, 32, SHORT_LAUNCHER]}>{[<Press key="a" />, <Load key="b" />, <Versions key="c" />, <Setups key="d" />, <Colours key="e" />, <EndCard key="f" line="One download. Free." />]}</Cuts>
    <Track name="short_launcher" />
  </AbsoluteFill>
);
