import React from 'react';
import {AbsoluteFill, OffthreadVideo, Sequence, staticFile} from 'remotion';
import {brand} from '../brandConfig';
import {beat, useSpring} from '../lib/motion';
import {Display, Slam, Wordmark} from '../ui/Type';

const T0 = beat(41);
const L = [0, 2, 4, 6].map((n) => beat(41 + n) - T0);
const TABLE = beat(49) - T0;
/** Real in-game takes, one per beat. */
const looks = ['glass', 'moth', 'mecha', 'koi', 'saint', 'fae'];
const LOOK0 = L[1];

const Mark: React.FC<{at: number; ok: boolean}> = ({at, ok}) => {
  const k = useSpring(at, 'bouncy');
  return (
    <svg width="64" height="64" viewBox="0 0 24 24" fill="none" stroke={ok ? '#fff' : '#73737D'} strokeWidth={ok ? 2.8 : 2.2} strokeLinecap="round" strokeLinejoin="round" style={{transform: `scale(${k})`}}>
      {ok ? <><circle cx="12" cy="12" r="12" fill={brand.color.accent} stroke="none" /><path d="m6.800 12.400 3.500 3.500 7-7.600" /></> : <path d="M6 6l12 12M18 6 6 18" />}
    </svg>
  );
};

/** Paid clients in general; no client is named. */
const rows = ['Every cosmetic free', 'No shop', 'No premium tier'];

export const Manifesto: React.FC = () => {
  const t = useSpring(TABLE - 8, 'snap');
  const reveal = useSpring(LOOK0, 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.bg, overflow: 'hidden'}}>
      <AbsoluteFill style={{background: brand.color.text, transform: `translateY(${-1080 * t}px)`}}>
        {looks.map((id, i) => {
          const from = Math.round(LOOK0 + (beat(41 + i) - T0)), to = i === looks.length - 1 ? 400 : Math.round(LOOK0 + (beat(42 + i) - T0));
          return (
            <Sequence key={id} from={from} durationInFrames={to - from} layout="none">
              <div style={{position: 'absolute', left: 1120, top: 0, width: 800, height: 1080, overflow: 'hidden', transform: `translateX(${800 * (1 - reveal)}px)`}}>
                <OffthreadVideo muted src={staticFile(`footage/look_${id}.mp4`)} style={{position: 'absolute', height: 1080, width: 1920, left: -560, top: 0, maxWidth: 'none'}} />
              </div>
            </Sequence>
          );
        })}
        <div style={{position: 'absolute', left: 90, top: 100}}>
          <Display size={178} weight={840} style={{color: brand.color.bg, whiteSpace: 'nowrap', lineHeight: 0.99}}>
            <Slam at={L[0] - 3}>EVERY MOD.</Slam><br />
            <Slam at={L[1]}>EVERY</Slam><br />
            <Slam at={L[1] + 3}>COSMETIC.</Slam><br />
            <span style={{color: brand.color.accent}}>
              <Slam at={L[2]}>100% FREE.</Slam><br />
              <Slam at={L[3]}>FOREVER.</Slam>
            </span>
          </Display>
        </div>
      </AbsoluteFill>
      <AbsoluteFill style={{transform: `translateY(${1080 * (1 - t)}px)`, padding: '170px 180px'}}>
        <div className="grid items-end" style={{gridTemplateColumns: '1fr 340px 340px', paddingBottom: 46}}>
          <span />
          <Display size={42} weight={600} style={{textAlign: 'center', color: brand.color.muted, letterSpacing: '-.03em'}}>Paid clients</Display>
          <div className="flex justify-center"><Wordmark height={46} at={TABLE} /></div>
        </div>
        {rows.map((r, i) => (
          <div key={r} className="grid items-center" style={{gridTemplateColumns: '1fr 340px 340px', height: 178, borderTop: `1px solid ${brand.color.lineStrong}`}}>
            <Display size={68} weight={680} style={{letterSpacing: '-.042em'}}>{r}</Display>
            <div className="flex justify-center"><Mark at={TABLE + 18 + i * 14} ok={false} /></div>
            <div className="flex justify-center"><Mark at={TABLE + 26 + i * 14} ok /></div>
          </div>
        ))}
      </AbsoluteFill>
    </AbsoluteFill>
  );
};
