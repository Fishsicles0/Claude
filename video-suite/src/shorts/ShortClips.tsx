import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Captions, Cuts, EndCard, Pic, Push, SAFE, Take, Track} from '../ui/Short';
import {Display, Slam} from '../ui/Type';

const SRC = 'crystal_v.mp4';
/** The frame of the take where the crystal goes off. */
export const POP = 334;
/** Frames where a sword hit lands: one up close, one with a clear view. */
const HIT = {zoom: 393, hit: 237, slow: POP};
const V = {w: 1080, h: 1920};
const Shade: React.FC<{k?: number}> = ({k = 1}) => <AbsoluteFill style={{opacity: k, background: 'linear-gradient(180deg, rgba(9,9,11,.62) 0%, rgba(9,9,11,0) 38%)'}} />;

const Play: React.FC = () => (
  <>
    <Take src={SRC} {...V} start={POP - beat(3)} />
    <Shade />
    <Captions top={220} shade list={[{at: 0, text: ''}, {at: 3.5, text: <>Did you<br />get that?</>, size: 190}]} />
  </>
);

/** The picture runs backwards, then a key goes down. */
const Rewind: React.FC = () => {
  const frame = useCurrentFrame();
  const back = interpolate(frame, [0, beat(3)], [beat(4), 0], clamp);
  return (
    <>
      <AbsoluteFill style={{filter: 'grayscale(1) contrast(1.1)'}}><Take src={SRC} {...V} start={Math.round(POP - beat(3) + back) - frame} /></AbsoluteFill>
      <AbsoluteFill style={{background: 'rgba(9,9,11,.35)'}} />
      <div style={{position: 'absolute', left: SAFE.left, top: 220}}><Display size={210} weight={840} style={{fontVariantNumeric: 'tabular-nums'}}>−{((frame / beat(3)) * 30 > 30 ? 30 : (frame / beat(3)) * 30).toFixed(0)} s</Display></div>
      <svg width="200" height="130" viewBox="0 0 200 130" style={{position: 'absolute', left: SAFE.left, top: 460}}><path d="M95 5v120L5 65ZM190 5v120L100 65Z" fill="#fff" /></svg>
    </>
  );
};

const Key: React.FC = () => {
  const frame = useCurrentFrame();
  const hit = beat(2);
  const d = interpolate(frame, [hit - 4, hit, hit + 10], [0, 1, 0.35], clamp);
  const lit = frame >= hit;
  const drop = useSpring(0, 'slam');
  const saved = useSpring(hit + 6, 'bouncy');
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <div style={{position: 'absolute', left: 210, top: 470, width: 660, height: 660, transform: `scale(${mix(drop, 1.35, 1)})`}}>
        <div style={{position: 'absolute', inset: 0, top: 46, borderRadius: 120, background: lit ? '#7C0F19' : '#050506', boxShadow: `inset 0 0 0 2px ${brand.color.line}`}} />
        <div style={{position: 'absolute', inset: 0, bottom: 46, borderRadius: 120, transform: `translateY(${d * 40}px)`, background: lit ? brand.color.accent : 'linear-gradient(180deg,#26262B,#17171B)', boxShadow: 'inset 0 3px 0 rgba(255,255,255,.2), inset 0 0 0 2px rgba(255,255,255,.1)', display: 'flex', alignItems: 'center', justifyContent: 'center'}}>
          <Display size={300} weight={760}>F8</Display>
        </div>
      </div>
      <div style={{position: 'absolute', left: 0, right: 0, top: 1240, textAlign: 'center', transform: `translateY(${mix(saved, 80, 0)}px)`, opacity: Math.min(1, saved * 1.4)}}><Display size={150} weight={820}>Clip saved.</Display></div>
    </AbsoluteFill>
  );
};

/** The real app, tilted, with a slow push in. */
const App: React.FC<{src: string; cap: React.ReactNode; x0: number; x1: number; scale?: number; top?: number}> = ({src, cap, x0, x1, scale = 1.42, top = 610}) => {
  const frame = useCurrentFrame();
  const k = useSpring(0, 'snap');
  const x = interpolate(frame, [0, beat(4)], [x0, x1], clamp);
  return (
    <AbsoluteFill style={{background: brand.color.bg, perspective: 2200}}>
      <div style={{position: 'absolute', left: x, top, width: 1440 * scale, height: 900 * scale, borderRadius: 26, overflow: 'hidden', transformOrigin: '0 50%', transform: `translateY(${mix(k, 420, 0)}px) rotateY(${mix(k, -18, -7)}deg)`, boxShadow: `0 0 0 2px ${brand.color.lineStrong}, 0 60px 120px rgba(0,0,0,.7)`}}>
        <Pic src={src} style={{width: 1440 * scale, height: 900 * scale}} />
      </div>
      <div style={{position: 'absolute', left: SAFE.left, top: 220}}><Display size={176} weight={840}><Slam at={0} from={1.14}>{cap}</Slam></Display></div>
    </AbsoluteFill>
  );
};

/** What the editor does, done to the clip on screen. */
const Fx: React.FC<{kind: 'slow' | 'zoom' | 'hit'; label: string}> = ({kind, label}) => {
  const frame = useCurrentFrame();
  const p = beat(1.5);
  const zoom = kind === 'zoom' ? 1 + 0.32 * interpolate(frame, [p, p + 4, p + 40], [0, 1, 0.55], clamp) : 1;
  const shake = kind === 'zoom' ? Math.sin(frame * 2.3) * 15 * interpolate(frame, [p, p + 3, p + 22], [0, 1, 0], clamp) : 0;
  const at = kind === 'slow' ? POP - 14 + frame * 0.35 : HIT[kind] - p + frame;
  const h = interpolate(frame, [p, p + 3, p + 22], [0, 1, 0], clamp);
  return (
    <>
      <AbsoluteFill style={{transform: `scale(${zoom}) translate(${shake}px, ${-shake * 0.6}px)`}}><Take src={SRC} {...V} start={Math.round(at) - frame} /></AbsoluteFill>
      <Shade />
      {kind === 'hit' ? (
        <svg width="420" height="420" viewBox="-50 -50 100 100" style={{position: 'absolute', left: 330, top: 750, opacity: h, transform: `scale(${mix(h, 1.5, 1)})`}}>
          <path d="M-40-40-16-16M40-40 16-16M-40 40-16 16M40 40 16 16" stroke="#fff" strokeWidth="7" strokeLinecap="square" />
        </svg>
      ) : null}
      <Captions top={220} shade list={[{at: 0, text: label, size: 190}]} />
    </>
  );
};

/** 16:9 turns into 9:16. */
const Vertical: React.FC = () => {
  const k = useSpring(beat(1.5), 'heavy');
  const h = mix(k, 608, 1920), y = mix(k, 740, 0);
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      <div style={{position: 'absolute', left: 0, right: 0, top: y, height: h, overflow: 'hidden'}}>
        <div style={{position: 'absolute', left: 0, top: -y, width: 1080, height: 1920}}><Take src={SRC} {...V} start={POP + 6} /></div>
      </div>
      <Shade />
      <Captions top={220} shade list={[{at: 0, text: <>Make it<br />vertical.</>, size: 190}]} />
    </AbsoluteFill>
  );
};

const Share: React.FC = () => {
  const k = useSpring(4, 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.text}}>
      <div style={{position: 'absolute', left: SAFE.left, top: 220}}><Display size={190} weight={840} style={{color: brand.color.bg}}><Slam at={0} from={1.14}>Send a link.</Slam></Display></div>
      <div style={{position: 'absolute', left: 150, top: 520, width: 780, height: 1328, borderRadius: 84, padding: 18, background: '#0B0B0D', transform: `translateY(${mix(k, 900, 0)}px)`, boxShadow: '0 50px 90px rgba(9,9,11,.32)'}}>
        <div style={{width: 744, height: 1292, borderRadius: 66, overflow: 'hidden'}}><Pic src="ui/clips-phone-clip.webp" style={{width: 744}} /></div>
      </div>
    </AbsoluteFill>
  );
};

export const SHORT_CLIPS = 48;
/** Evade Clips: the play, the rewind, the key, the edit, the link. */
export const ShortClips: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 6, 9, 13, 17, 21, 24, 27, 30, 34, 39, SHORT_CLIPS]}>
      {[
        <Play key="p" />, <Rewind key="r" />, <Push key="k"><Key /></Push>,
        <App key="l" src="ui/clips-library.webp" cap="Every play, kept." x0={40} x1={-420} />,
        <App key="e" src="ui/clips-editor-effects.webp" cap="Edit it here." x0={-200} x1={-620} />,
        <Fx key="s" kind="slow" label="Slow it." />, <Fx key="z" kind="zoom" label="Punch in." />, <Fx key="h" kind="hit" label="Hitmarker." />,
        <Vertical key="v" />, <Push key="sh"><Share /></Push>, <EndCard key="end" line="No watermark. Free." />,
      ]}
    </Cuts>
    <Track name="short_clips" />
  </AbsoluteFill>
);
