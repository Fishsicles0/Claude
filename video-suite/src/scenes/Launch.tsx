import React from 'react';
import {AbsoluteFill, interpolate, interpolateColors, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Cursor} from '../ui/ClickGui';
import {Display, Rise, Wordmark} from '../ui/Type';

const T0 = beat(54);
const CLICK = 97, DONE = beat(60.5) - T0;

export const Launch: React.FC = () => {
  const frame = useCurrentFrame();
  const card = useSpring(16, 'snap');
  const press = interpolate(frame, [CLICK - 5, CLICK, CLICK + 10], [0, 1, 0], clamp);
  const load = interpolate(frame, [CLICK + 5, DONE], [0, 1], {...clamp, easing: (x) => 1 - Math.pow(1 - x, 2.2)});
  const done = useSpring(DONE, 'bouncy');
  const busy = frame > CLICK;
  return (
    <AbsoluteFill className="items-center" style={{background: brand.color.bg}}>
      <div style={{marginTop: 176}}><Wordmark height={122} at={0} /></div>
      <div style={{marginTop: 92, width: 820, height: 168, borderRadius: 30, position: 'relative', overflow: 'hidden', transform: `translateY(${mix(card, 160, 0)}px) scale(${1 - press * 0.035})`, opacity: Math.min(1, card * 1.5),
        background: busy ? '#1B1B20' : brand.color.accent, boxShadow: `inset 0 0 0 1px ${brand.color.lineStrong}, inset 0 1.5px 0 rgba(255,255,255,.22)`}}>
        {busy ? <div style={{position: 'absolute', inset: 0, width: `${load * 100}%`, background: interpolateColors(Math.min(1, Math.max(0, done)), [0, 1], ['#3A3A42', brand.color.accent])}} /> : null}
        <div className="flex items-center justify-center" style={{position: 'absolute', inset: 0, gap: 28}}>
          <svg width="54" height="54" viewBox="0 0 24 24" fill="none" stroke="#fff" strokeWidth="2.500" strokeLinecap="round" strokeLinejoin="round" style={{transform: `scale(${done > 0.01 ? mix(done, 0.4, 1) : 1})`}}>
            {frame >= DONE ? <path d="m4 12.500 5.200 5.200L20 6.500" /> : <path d={`M12 3.500v11M7 10l5 5 5-5M4 20.500h16`} />}
          </svg>
          <Display size={64} weight={700} style={{letterSpacing: '-.042em', fontVariantNumeric: 'tabular-nums'}}>{frame >= DONE ? 'Ready to play' : busy ? `${Math.round(load * 100)}%` : 'Download free'}</Display>
        </div>
      </div>
      <div style={{marginTop: 88}}><Display size={118} weight={760}><Rise at={beat(58) - T0}>{brand.website}</Rise></Display></div>
      <div className="flex items-center" style={{marginTop: 40, gap: 18}}>
        <span className="font-sans" style={{fontSize: 34, color: brand.color.muted, letterSpacing: '-.02em'}}><Rise at={beat(58.5) - T0}>Minecraft Java {brand.versions.join(' and ')}. For Windows, macOS and Linux.</Rise></span>
      </div>
      {frame < DONE + 6 ? <Cursor size={48} stops={[{at: 0, x: 1500, y: 1180}, {at: 44, x: 1420, y: 820}, {at: CLICK, x: 1180, y: 500, click: true}, {at: DONE + 6, x: 1250, y: 620}]} /> : null}
    </AbsoluteFill>
  );
};
