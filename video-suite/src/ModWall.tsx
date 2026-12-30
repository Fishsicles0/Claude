import React from 'react';
import {AbsoluteFill, Sequence, useCurrentFrame} from 'remotion';
import {interpolateColors} from 'remotion';
import {brand} from './brandConfig';
import {beat, mix, useSpring} from './lib/motion';
import mods from './mods.json';
import hudTrack from './tracks/hud4k.json';
import {Pointer, Take, Track} from './ui/Short';
import {Display, Rise, Slam, Wordmark} from './ui/Type';

const COLS = 8, W = 430, H = 150, GAP = 20;
const X = (i: number) => (i % COLS) * (W + GAP), Y = (i: number) => Math.floor(i / COLS) * (H + GAP);
const FW = COLS * (W + GAP) - GAP, FH = Math.ceil(mods.length / COLS) * (H + GAP) - GAP;
const START = 4, WAVE = 14; // beats: the switches flip across this stretch

/** When a tile's switch flips: a wave out from the middle of the wall. */
const flip = (i: number) => {
  const dx = (X(i) + W / 2 - FW / 2) / FW, dy = (Y(i) + H / 2 - FH / 2) / FH;
  return beat(START) + Math.pow(Math.min(1, Math.hypot(dx, dy) / 0.7), 0.8) * (beat(START + WAVE) - beat(START));
};

const Tile: React.FC<{i: number; frame: number}> = ({i, frame}) => {
  const at = flip(i);
  const k = Math.max(0, Math.min(1, (frame - at) / 7)), e = 1 - Math.pow(1 - k, 3);
  const pop = frame > at ? Math.max(0, 1 - (frame - at) / 16) : 0;
  const c = (a: string, b: string) => interpolateColors(e, [0, 1], [a, b]);
  return (
    <div className="font-sans" style={{position: 'absolute', left: X(i), top: Y(i), width: W, height: H, borderRadius: 24, padding: '0 30px', display: 'flex', alignItems: 'center', justifyContent: 'space-between', transform: `scale(${1 + pop * 0.05})`, background: c('#101013', '#B51624'), boxShadow: `inset 0 0 0 2px ${c('rgba(255,255,255,.09)', 'rgba(255,255,255,.28)')}`}}>
      <span style={{fontSize: 33, lineHeight: 1.08, fontWeight: 660, letterSpacing: '-.03em', color: c('#71717B', '#FFFFFF'), width: 280}}>{mods[i][0]}</span>
      <span style={{width: 74, height: 42, borderRadius: 21, padding: 5, background: c('#26262C', '#FFFFFF')}}><span style={{display: 'block', width: 32, height: 32, borderRadius: 16, transform: `translateX(${32 * e}px)`, background: c('#8B8B95', brand.color.accent)}} /></span>
    </div>
  );
};

/** All 128 switches on one wall; the camera starts on one and pulls out until you can see every one. */
const Wall: React.FC = () => {
  const frame = useCurrentFrame();
  const k = Math.min(1, Math.max(0, frame / beat(START + WAVE)));
  const e = k * k * (3 - 2 * k);
  const s = Math.exp(mix(e, Math.log(2.1), Math.log(1920 / (FW * 1.06))));
  const on = mods.reduce((n, _, i) => n + (frame >= flip(i) ? 1 : 0), 0);
  const cx = mix(e, X(59) + W / 2, FW / 2), cy = mix(e, Y(59) + H / 2, FH / 2);
  const count = useSpring(beat(START + WAVE) - 6, 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.bg, overflow: 'hidden', perspective: 2400}}>
      <div style={{position: 'absolute', left: 960, top: 540, transform: `rotateX(${mix(e, 24, 0)}deg) rotateZ(${mix(e, -7, 0)}deg) scale(${s}) translate(${-cx}px, ${-cy}px)`, transformOrigin: '0 0', width: FW, height: FH}}>
        {mods.map((_, i) => <Tile key={i} i={i} frame={frame} />)}
      </div>
      {frame < beat(START) ? <><AbsoluteFill style={{background: 'rgba(9,9,11,.62)'}} />
        <div style={{position: 'absolute', left: 90, bottom: 84}}><Display size={300} weight={860} style={{lineHeight: 0.92}}>{frame < beat(3) ? <Slam key="a" at={2} from={1.14}>Every mod<br />is free.</Slam> : <Slam key="b" at={beat(3)} from={1.14}>So turn<br />them all on.</Slam>}</Display></div></> : null}
      <AbsoluteFill style={{background: `rgba(9,9,11,${0.8 * count})`}} />
      <div style={{position: 'absolute', left: 0, right: 0, top: 300, textAlign: 'center', opacity: Math.min(1, count), transform: `scale(${mix(count, 1.2, 1)})`}}><Display size={420} weight={840} style={{fontVariantNumeric: 'tabular-nums', letterSpacing: '-.065em'}}>{on} on.</Display></div>
    </AbsoluteFill>
  );
};

/** Starts on the whole screen, then punches in on the piece being named. `wide` takes are 4K, so the close-up stays sharp. */
const Feature: React.FC<{src: string; name: string; line: string; start?: number; look?: [number, number]}> = ({src, name, line, start, look}) => {
  const k = useSpring(beat(1), 'snap');
  const s = look ? mix(k, 0.5, 1) : 1;
  const x = look ? mix(k, 0, Math.min(0, Math.max(1920 - 3840, 960 - look[0]))) : 0, y = look ? mix(k, 0, Math.min(0, Math.max(1080 - 2160, 540 - look[1]))) : 0;
  return (
    <AbsoluteFill style={{overflow: 'hidden'}}>
      <Take src={src} start={start} w={look ? 3840 : 1920} h={look ? 2160 : 1080} scale={s} x={x} y={y} />
      {src === 'hud4k.mp4' ? <Pointer track={hudTrack} x={x} y={y} scale={s} start={start} /> : null}
      <AbsoluteFill style={{background: 'linear-gradient(35deg, rgba(9,9,11,.92) 6%, rgba(9,9,11,.5) 30%, rgba(9,9,11,0) 52%)'}} />
      <div style={{position: 'absolute', left: 90, bottom: 84}}>
        <Display size={190} weight={840}><Slam at={0} from={1.12}>{name}</Slam></Display>
        <Display size={60} weight={600} style={{color: '#D6D6DB', letterSpacing: '-.03em', lineHeight: 1.2, marginTop: 14}}><Rise at={7}>{line}</Rise></Display>
      </div>
    </AbsoluteFill>
  );
};

const End: React.FC = () => {
  const u = useSpring(12, 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.bg, alignItems: 'center', justifyContent: 'center'}}>
      <Wordmark height={130} />
      <Display size={96} weight={740} style={{marginTop: 90}}><Rise at={8}>{brand.counts.mods} mods. Free.</Rise></Display>
      <div style={{marginTop: 64, background: brand.color.accent, borderRadius: 24, padding: '28px 52px', opacity: Math.min(1, u), transform: `translateY(${mix(u, 50, 0)}px)`}}><Display size={60} weight={720} style={{letterSpacing: '-.04em', lineHeight: 1}}>{brand.website}</Display></div>
    </AbsoluteFill>
  );
};

const F0 = 21;
const features: [string, string, string, number, [number, number]?][] = [
  ['zoom.mp4', 'Zoom', 'Hold a key. Scroll for more.', 20],
  ['duel4k.mp4', 'Keystrokes', 'Every key and click, live.', 120, [3400, 1700]],
  ['hud4k.mp4', 'HUD Editor', 'Drag anything anywhere.', 20, [2900, 1300]],
  ['crystal4k.mp4', 'Cooldowns', 'Attack, pearl and gapple timers.', 167, [1920, 300]],
];
export const MOD_WALL = F0 + features.length * 4 + 8;
export const ModWall: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Sequence durationInFrames={beat(F0)}><Wall /></Sequence>
    {features.map(([src, name, line, start, look], i) => (
      <Sequence key={name} from={beat(F0 + i * 4)} durationInFrames={beat(F0 + i * 4 + 4) - beat(F0 + i * 4)}><Feature src={src} name={name} line={line} start={start} look={look} /></Sequence>
    ))}
    <Sequence from={beat(F0 + features.length * 4)}><End /></Sequence>
    <Track name="mod_wall" />
  </AbsoluteFill>
);
