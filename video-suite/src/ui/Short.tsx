import React from 'react';
import {AbsoluteFill, Audio, Freeze, Img, OffthreadVideo, staticFile, useCurrentFrame, useVideoConfig} from 'remotion';
import {brand} from '../brandConfig';
import {beat, mix, useSpring} from '../lib/motion';
import {Display, Rise, Slam, Wordmark} from './Type';

/** Room the apps' own buttons take on a 1080 x 1920 video. Keep words inside this. */
export const SAFE = {top: 170, right: 150, bottom: 430, left: 72};

/** Real footage, drawn at its own size so it's never stretched. `rate` holds each frame as long as that frame rate would. */
export const Take: React.FC<{src: string; w?: number; h?: number; x?: number; y?: number; scale?: number; rate?: number; speed?: number; start?: number; style?: React.CSSProperties}> = ({src, w = 1920, h = 1080, x = 0, y = 0, scale = 1, rate, speed = 1, start = 0, style}) => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  const at = start + (rate ? Math.floor(Math.floor((frame / fps) * rate + 1e-6) * (fps / rate)) : Math.floor(frame * speed));
  return (
    <Freeze frame={at}>
      <OffthreadVideo muted src={staticFile(`footage/${src}`)} style={{position: 'absolute', left: x, top: y, width: w * scale, height: h * scale, maxWidth: 'none', ...style}} />
    </Freeze>
  );
};

/** The mouse pointer of a menu take, from the path it was filmed with. Give it the same x, y, scale and start as the take. */
export const Pointer: React.FC<{track: {cursor: number[][]}; x?: number; y?: number; scale?: number; start?: number; size?: number}> = ({track, x = 0, y = 0, scale = 1, start = 0, size = 64}) => {
  const frame = useCurrentFrame();
  const [cx, cy] = track.cursor[Math.max(0, Math.min(track.cursor.length - 1, start + frame))];
  return (
    <svg width={size} height={size * 1.4} viewBox="0 0 20 28" style={{position: 'absolute', left: x + cx * scale, top: y + cy * scale, filter: 'drop-shadow(0 5px 8px rgba(0,0,0,.5))'}}>
      <path d="M1.500 1.500v20.200l5.300-4.900 3.500 8 3.700-1.600-3.500-7.900h7.200Z" fill="#fff" stroke="#111" strokeWidth="1.300" strokeLinejoin="round" />
    </svg>
  );
};

export type Cap = {at: number; text: React.ReactNode; size?: number; color?: string; slam?: boolean};

/** One caption at a time, cut on the beat. `at` is in beats; an empty text clears the screen. */
export const Captions: React.FC<{list: Cap[]; top: number; left?: number; shade?: boolean; align?: 'left' | 'center'}> = ({list, top, left = SAFE.left, shade, align = 'left'}) => {
  const frame = useCurrentFrame();
  let i = -1;
  while (i < list.length - 1 && beat(list[i + 1].at) <= frame) i++;
  const c = list[i];
  if (!c || !c.text) return null;
  return (
    <div style={{position: 'absolute', left, right: align === 'center' ? left : 40, top, textAlign: align}}>
      <Display key={i} size={c.size ?? 132} weight={840} style={{color: c.color ?? brand.color.text, lineHeight: 0.94, textShadow: shade ? '0 4px 40px rgba(0,0,0,.55), 0 2px 6px rgba(0,0,0,.45)' : undefined}}>
        <Slam at={beat(c.at)} from={1.16}>{c.text}</Slam>
      </Display>
    </div>
  );
};

/** Last card of every vertical video. */
export const EndCard: React.FC<{line?: string; light?: boolean}> = ({line = 'Free. Forever.'}) => {
  const u = useSpring(14, 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <div style={{position: 'absolute', left: 0, right: 0, top: 640, display: 'flex', justifyContent: 'center'}}><Wordmark height={112} at={0} /></div>
      <div style={{position: 'absolute', left: 0, right: 0, top: 880, textAlign: 'center'}}><Display size={104} weight={760}><Rise at={8}>{line}</Rise></Display></div>
      <div style={{position: 'absolute', left: 0, right: 0, top: 1064, display: 'flex', justifyContent: 'center', transform: `translateY(${mix(u, 60, 0)}px)`, opacity: Math.min(1, u)}}>
        <div style={{background: brand.color.accent, borderRadius: 26, padding: '34px 58px'}}><Display size={66} weight={720} style={{letterSpacing: '-.04em', lineHeight: 1}}>{brand.website}</Display></div>
      </div>
      <div className="font-sans" style={{position: 'absolute', left: 0, right: 0, top: 1268, textAlign: 'center', fontSize: 32, color: brand.color.muted, letterSpacing: '-.012em', opacity: Math.min(1, u)}}>Minecraft Java {brand.versions.join(' and ')}</div>
    </AbsoluteFill>
  );
};

export const Track: React.FC<{name: string}> = ({name}) => <Audio src={staticFile(`audio/${name}.wav`)} volume={brand.audio.volume} />;
export const Pic: React.FC<{src: string; style?: React.CSSProperties}> = ({src, style}) => <Img src={staticFile(src)} style={{maxWidth: 'none', ...style}} />;

/** A run of scenes that cut on the beat. */
export const Cuts: React.FC<{at: number[]; children: React.ReactNode[]}> = ({at, children}) => {
  const frame = useCurrentFrame();
  return <>{React.Children.map(children, (c, i) => {
    const a = beat(at[i]), b = beat(at[i + 1]);
    return frame >= a && frame < b ? <At key={i} from={a} len={b - a}>{c}</At> : null;
  })}</>;
};
import {Sequence} from 'remotion';
const At: React.FC<{from: number; len: number; children: React.ReactNode}> = ({from, len, children}) => <Sequence from={from} durationInFrames={len}>{children}</Sequence>;

/** A slow push in, so a card with nothing but words never stands still. */
export const Push: React.FC<{by?: number; children: React.ReactNode}> = ({by = 0.00018, children}) => <AbsoluteFill style={{transform: `scale(${1 + useCurrentFrame() * by})`}}>{children}</AbsoluteFill>;
