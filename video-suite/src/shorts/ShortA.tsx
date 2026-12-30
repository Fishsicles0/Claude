import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Captions, Cuts, EndCard, Push, SAFE, Take, Track} from '../ui/Short';
import {Display, Slam} from '../ui/Type';

const M = brand.metrics;
const REVEAL = beat(9);
const HALF = 838, BAND = 244;

const Half: React.FC<{top: number; rate: number; name: string; hot?: boolean}> = ({top, rate, name, hot}) => {
  const k = useSpring(REVEAL, 'slam');
  return (
    <div style={{position: 'absolute', left: 0, top, width: 1080, height: HALF, overflow: 'hidden'}}>
      <Take src="duel.mp4" x={-535} y={-160} scale={1.12} rate={rate} start={30} />
      <div className="font-sans" style={{position: 'absolute', left: SAFE.left, top: hot ? 48 : SAFE.top, fontSize: 44, fontWeight: 700, letterSpacing: '-.03em', color: '#fff', background: hot ? brand.color.accent : '#111114', padding: '14px 24px', borderRadius: 14}}>{name}</div>
      <div style={{position: 'absolute', left: SAFE.left - 6, top: hot ? 140 : SAFE.top + 92, transform: `scale(${mix(k, 1.3, 1)})`, transformOrigin: '0 50%', opacity: Math.min(1, k * 1.5)}}>
        <Display size={210} weight={820} style={{fontVariantNumeric: 'tabular-nums', textShadow: '0 6px 50px rgba(0,0,0,.6)', lineHeight: 1}}>{rate.toFixed(1)}<span style={{fontSize: 74, letterSpacing: '-.03em'}}> FPS</span></Display>
      </div>
    </div>
  );
};

const Split: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Half top={0} rate={M.lows.without} name="Vanilla" />
    <Half top={HALF + BAND} rate={M.lows.with} name={brand.name} hot />
    <Captions top={HALF + 54} list={[{at: 0, text: 'Same PC.', size: 146}, {at: 2, text: 'Same server.', size: 146}, {at: 4, text: 'Which one lags?', size: 128}, {at: 9, text: 'Worst moments.', size: 128}, {at: 13, text: 'Not even close.', size: 136}]} />
    <Note>The same fight, shown at each one's measured 1% low FPS. {M.lows.source}</Note>
  </AbsoluteFill>
);

const Note: React.FC<{children: React.ReactNode}> = ({children}) => (
  <div className="font-sans" style={{position: 'absolute', left: SAFE.left, right: SAFE.right + 40, top: 1520, fontSize: 23, lineHeight: 1.35, color: '#fff', background: 'rgba(9,9,11,.72)', borderRadius: 16, padding: '16px 22px', letterSpacing: '-.005em'}}>{children}</div>
);

const Times: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.accent}}>
    <div style={{position: 'absolute', left: 48, top: 560}}><Display size={500} weight={860} style={{letterSpacing: '-.075em', lineHeight: 0.9}}><Slam at={0}>{(M.lows.with / M.lows.without).toFixed(1)}×</Slam></Display></div>
    <div style={{position: 'absolute', left: 72, top: 1050}}><Display size={136} weight={840}><Slam at={beat(2)} from={1.16}>Smoother<br />when it counts.</Slam></Display></div>
  </AbsoluteFill>
);

const Real: React.FC = () => {
  const frame = useCurrentFrame();
  const v = M.fps.value * (1 - Math.pow(1 - interpolate(frame, [beat(3), beat(6)], [0, 1], clamp), 4));
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <Take src="duel_v.mp4" w={1080} h={1920} start={150} />
      <AbsoluteFill style={{background: 'linear-gradient(180deg, rgba(9,9,11,.72) 0%, rgba(9,9,11,.12) 46%, rgba(9,9,11,0) 60%, rgba(9,9,11,.6) 88%)'}} />
      <Captions top={230} list={[{at: 0, text: <>Built-in<br />graphics?</>, size: 170}, {at: 3, text: <span style={{fontVariantNumeric: 'tabular-nums'}}>{v.toFixed(1)}</span>, size: 330}]} />
      {frame >= beat(3) ? <div style={{position: 'absolute', left: SAFE.left, top: 560}}><Display size={84} weight={700}>FPS average</Display></div> : null}
      <Note>{M.fps.source}</Note>
    </AbsoluteFill>
  );
};

/** Short A, "Performance shock": one clip, played at each client's measured frame rate. */
export const SHORT_A = 44;
export const ShortA: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 17, 23, 33, 37, SHORT_A]}>
      {[<Split key="a" />, <Push key="b"><Times /></Push>, <Real key="c" />, <Push key="d"><Cost /></Push>, <EndCard key="e" />]}
    </Cuts>
    <Track name="short_a" />
  </AbsoluteFill>
);

const Cost: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.text}}>
    <div style={{position: 'absolute', left: 60, top: 620}}><Display size={190} weight={840} style={{color: brand.color.bg}}><Slam at={0}>The price?</Slam></Display></div>
    <div style={{position: 'absolute', left: 52, top: 860}}><Display size={400} weight={860} style={{color: brand.color.accent, letterSpacing: '-.07em', lineHeight: 0.95}}><Slam at={beat(2)}>Free.</Slam></Display></div>
  </AbsoluteFill>
);
