import React from 'react';
import {interpolateColors, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {clamp, mix, useSpring} from '../lib/motion';
import {interpolate} from 'remotion';
import {Wordmark} from './Type';

export type Mod = {name: string; desc: string; icon: React.ReactNode; onAt?: number; on?: boolean};
const S = (p: {children: React.ReactNode}) => (
  <svg width="26" height="26" viewBox="0 0 24 24" fill="none" stroke="currentColor" strokeWidth="1.8" strokeLinecap="round" strokeLinejoin="round">{p.children}</svg>
);
export const icons = {
  keys: <S><rect x="8.5" y="3" width="7" height="7" rx="1.6" /><rect x="1.5" y="12" width="6.4" height="7" rx="1.6" /><rect x="8.8" y="12" width="6.4" height="7" rx="1.6" /><rect x="16.1" y="12" width="6.4" height="7" rx="1.6" /></S>,
  sprint: <S><path d="M4 7h7M2 12h7M4 17h5" /><path d="m13 6 6 6-6 6" /></S>,
  armor: <S><path d="M8 3 3 6l1.5 5L7 10.5V21h10V10.5l2.500.5L21 6l-5-3c-.6 2-2 3-4 3S8.600 5 8 3Z" /></S>,
  hitbox: <S><path d="M4 8V4h4M16 4h4v4M20 16v4h-4M8 20H4v-4" /><rect x="9" y="8" width="6" height="8" rx="1" /></S>,
  zoom: <S><circle cx="10.500" cy="10.500" r="6.500" /><path d="m20.500 20.500-5-5M10.500 8v5M8 10.500h5" /></S>,
};

export const Toggle: React.FC<{at?: number; on?: boolean}> = ({at, on}) => {
  const s = useSpring(at ?? 99999, 'bouncy');
  const k = on ? 1 : at === undefined ? 0 : s;
  const c = Math.min(1, Math.max(0, k));
  return (
    <div style={{width: 62, height: 34, borderRadius: 17, padding: 4, background: interpolateColors(c, [0, 1], ['#26262C', brand.color.accent]), boxShadow: `inset 0 0 0 1px ${interpolateColors(c, [0, 1], ['rgba(255,255,255,.12)', 'rgba(255,255,255,.22)'])}`}}>
      <div style={{width: 26, height: 26, borderRadius: 13, background: '#fff', transform: `translateX(${mix(k, 0, 28)}px)`}} />
    </div>
  );
};

const Row: React.FC<{m: Mod; i: number; at: number}> = ({m, i, at}) => {
  const frame = useCurrentFrame();
  const enter = useSpring(at + 8 + i * 4, 'snap');
  const s = useSpring(m.onAt ?? 99999, 'snap');
  const c = Math.min(1, Math.max(0, m.on ? 1 : m.onAt === undefined ? 0 : s));
  const press = m.onAt === undefined ? 0 : interpolate(frame, [m.onAt - 5, m.onAt, m.onAt + 9], [0, 1, 0], clamp);
  return (
    <div className="flex items-center" style={{
      height: 96, padding: '0 24px', gap: 20, borderRadius: 14, opacity: enter, transform: `translateY(${mix(enter, 26, 0)}px) scale(${1 - press * 0.014})`,
      background: interpolateColors(c, [0, 1], ['rgba(255,255,255,.022)', 'rgba(225,29,46,.13)']),
      boxShadow: `inset 0 0 0 1px ${interpolateColors(c, [0, 1], ['rgba(255,255,255,.085)', 'rgba(225,29,46,.62)'])}`,
    }}>
      <div className="flex items-center justify-center" style={{width: 52, height: 52, borderRadius: 11, background: 'rgba(255,255,255,.04)', color: interpolateColors(c, [0, 1], ['#8B8B95', '#FF5563'])}}>{m.icon}</div>
      <div style={{flex: 1}}>
        <div style={{fontSize: 25, fontWeight: 620, letterSpacing: '-.018em', color: brand.color.text}}>{m.name}</div>
        <div style={{fontSize: 18, color: brand.color.muted, marginTop: 3, letterSpacing: '-.006em'}}>{m.desc}</div>
      </div>
      <Toggle at={m.onAt} on={m.on} />
    </div>
  );
};

/** The mod menu, drawn from the real one's layout: name, what it does, one switch. */
export const ClickGui: React.FC<{mods: Mod[]; at: number; width?: number}> = ({mods, at, width = 690}) => (
  <div className="font-sans" style={{width, padding: 26, borderRadius: 26, background: 'rgba(14,14,17,.93)', boxShadow: `inset 0 0 0 1px ${brand.color.lineStrong}, inset 0 1px 0 rgba(255,255,255,.12), 0 60px 120px rgba(0,0,0,.6)`}}>
    <div className="flex items-center justify-between" style={{padding: '4px 6px 22px'}}>
      <Wordmark height={25} at={at + 4} />
      <div style={{fontSize: 18, color: brand.color.muted, padding: '9px 16px', borderRadius: 10, boxShadow: `inset 0 0 0 1px ${brand.color.line}`}}>Search {brand.counts.mods} mods</div>
    </div>
    <div className="flex flex-col" style={{gap: 11}}>{mods.map((m, i) => <Row key={m.name} m={m} i={i} at={at} />)}</div>
  </div>
);

/** A pointer that springs from stop to stop and dips when it clicks. */
export const Cursor: React.FC<{stops: {at: number; x: number; y: number; click?: boolean}[]; size?: number}> = ({stops, size = 40}) => {
  const frame = useCurrentFrame();
  let i = 0;
  while (i < stops.length - 1 && stops[i + 1].at <= frame) i++;
  const a = stops[i], b = stops[Math.min(i + 1, stops.length - 1)];
  const span = Math.min(26, Math.max(1, b.at - a.at - 6));                      // moves late, arrives a few frames early
  const k = a === b ? 1 : interpolate(frame, [b.at - 4 - span, b.at - 4], [0, 1], {...clamp, easing: (x) => 1 - Math.pow(1 - x, 3.2) * (1 - 0.2 * x)});
  const dip = Math.max(...stops.map((s) => (s.click ? interpolate(frame, [s.at - 4, s.at, s.at + 8], [0, 1, 0], clamp) : 0)));
  return (
    <svg width={size} height={size * 1.4} viewBox="0 0 20 28" style={{position: 'absolute', left: mix(k, a.x, b.x), top: mix(k, a.y, b.y), transform: `scale(${1 - dip * 0.18})`, transformOrigin: '0 0', filter: 'drop-shadow(0 6px 10px rgba(0,0,0,.5))'}}>
      <path d="M1.500 1.500v20.200l5.300-4.900 3.500 8 3.700-1.600-3.500-7.900h7.200Z" fill="#fff" stroke="#111" strokeWidth="1.400" strokeLinejoin="round" />
    </svg>
  );
};
