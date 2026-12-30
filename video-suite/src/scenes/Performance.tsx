import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Display, Mono, Rise} from '../ui/Type';

const B = brand.metrics;
const A2 = beat(32) - beat(25), A3 = beat(37) - beat(25);

/** Counts up fast, then settles on the measured value. */
const Counter: React.FC = () => {
  const frame = useCurrentFrame();
  const k = 1 - Math.pow(1 - interpolate(frame, [8, 118], [0, 1], clamp), 4);
  const v = B.fps.value * k;
  const out = useSpring(A2 - 10, 'snap');
  const N = 97;
  return (
    <AbsoluteFill style={{transform: `translateY(${-1080 * out}px)`}}>
      <div style={{position: 'absolute', left: 104, top: 150}}>
        <Display size={92} style={{lineHeight: 1}}><Rise at={2}>Built-in graphics.</Rise></Display>
      </div>
      <div className="flex items-end" style={{position: 'absolute', left: 88, top: 268}}>
        <Display size={500} weight={760} style={{fontVariantNumeric: 'tabular-nums', letterSpacing: '-.06em', lineHeight: 1}}>{v.toFixed(1)}</Display>
        <div style={{marginBottom: 92, marginLeft: 44}}><Display size={58} weight={600} style={{color: brand.color.muted, letterSpacing: '-.03em', lineHeight: 1.05}}>FPS<br />average</Display></div>
      </div>
      <div className="flex items-end justify-between" style={{position: 'absolute', left: 104, right: 104, top: 806, height: 74}}>
        {Array.from({length: N}, (_, i) => {
          const lit = i / (N - 1) <= k;
          const edge = Math.max(0, 1 - Math.abs(i / (N - 1) - k) * 22);
          return <div key={i} style={{width: 4, height: (i % 8 === 0 ? 46 : 26) + edge * 28, background: lit ? (edge > 0.05 ? brand.color.accent : brand.color.text) : 'rgba(255,255,255,.14)'}} />;
        })}
      </div>
    </AbsoluteFill>
  );
};

const Bar: React.FC<{at: number; label: string; value: number; max: number; hot?: boolean}> = ({at, label, value, max, hot}) => {
  const k = useSpring(at, 'heavy');
  return (
    <div style={{marginTop: 44}}>
      <div className="flex items-baseline justify-between" style={{marginBottom: 14}}>
        <span className="font-sans" style={{fontSize: 38, fontWeight: 600, letterSpacing: '-.025em', color: hot ? brand.color.text : brand.color.muted}}>{label}</span>
        <Display size={hot ? 104 : 60} style={{fontVariantNumeric: 'tabular-nums', color: hot ? brand.color.text : brand.color.muted}}>{(value * Math.min(1, k)).toFixed(1)}<span style={{fontSize: 34, fontWeight: 600, letterSpacing: '-.02em', color: brand.color.muted}}> FPS</span></Display>
      </div>
      <div style={{height: hot ? 34 : 18, background: 'rgba(255,255,255,.06)', borderRadius: 5, overflow: 'hidden'}}>
        <div style={{height: '100%', width: `${(value / max) * 100 * k}%`, background: hot ? brand.color.accent : '#6C6C76', borderRadius: 5}} />
      </div>
    </div>
  );
};

const Lows: React.FC = () => {
  const inn = useSpring(A2 - 10, 'snap');
  const out = useSpring(A3 - 10, 'snap');
  return (
    <AbsoluteFill style={{transform: `translateY(${1080 * (1 - inn) - 1080 * out}px)`}}>
      <div className="grid" style={{position: 'absolute', left: 104, right: 104, top: 150, gridTemplateColumns: '760px 1fr', columnGap: 110}}>
        <Display size={128} style={{lineHeight: 0.96}}>Worst moments, {(B.lows.with / B.lows.without).toFixed(1)}× faster.</Display>
        <div>
          <Mono size={26}>1% low, crowded server lobby</Mono>
          <Bar at={A2 + 4} label="Vanilla" value={B.lows.without} max={B.lows.with} />
          <Bar at={A2 + 14} label={brand.name} value={B.lows.with} max={B.lows.with} hot />
        </div>
      </div>
    </AbsoluteFill>
  );
};

const Engine: React.FC = () => {
  const frame = useCurrentFrame();
  const inn = useSpring(A3 - 10, 'snap');
  const per = 11;
  return (
    <AbsoluteFill style={{transform: `translateY(${1080 * (1 - inn)}px)`}}>
      <div style={{position: 'absolute', left: 104, top: 150, width: 760}}>
        <Display size={128} style={{lineHeight: 0.96}}>{brand.engine.length} speed mods. Set up for you.</Display>
      </div>
      <div className="flex flex-col" style={{position: 'absolute', left: 1010, top: 142}}>
        {brand.engine.map((n, i) => {
          const on = frame >= A3 + 4 + i * per;
          return <Display key={n} size={70} weight={640} style={{lineHeight: 1.2, letterSpacing: '-.04em', color: on ? brand.color.text : '#2D2D34'}}>{n}</Display>;
        })}
      </div>
    </AbsoluteFill>
  );
};

export const Performance: React.FC = () => {
  const frame = useCurrentFrame();
  const note = frame < A2 - 4 ? B.fps.source : frame < A3 - 4 ? B.lows.source : 'Each mod belongs to its own author and is downloaded from Modrinth.';
  return (
    <AbsoluteFill style={{background: brand.color.bg, overflow: 'hidden'}}>
      <Counter /><Lows /><Engine />
      <div className="font-sans" style={{position: 'absolute', left: 104, right: 104, bottom: 58, fontSize: 24, letterSpacing: '-.008em', color: mix(1, 0, 1) ? '#8E8E98' : '', opacity: 1}}>{note}</div>
    </AbsoluteFill>
  );
};
