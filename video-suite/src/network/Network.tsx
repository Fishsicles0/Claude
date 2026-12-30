import React from 'react';
import {AbsoluteFill, Img, staticFile, useCurrentFrame, useVideoConfig} from 'remotion';
import {brand} from '../brandConfig';
import {beat, mix, useSpring} from '../lib/motion';
import {Cuts, Push, Take, Track} from '../ui/Short';
import {Display, Rise, Slam} from '../ui/Type';

/** Wide (1920 x 1080) or vertical (1080 x 1920): the same edit, laid out for each. */
const useTall = () => { const {width, height} = useVideoConfig(); return height > width; };
const Shot: React.FC<{name: string; scale?: number; x?: number; y?: number; start?: number; speed?: number}> = ({name, start = 0, ...p}) => {
  const tall = useTall();
  return <Take src={`${tall ? 'net_v' : 'net'}/${name}.mp4`} w={tall ? 1080 : 1920} h={tall ? 1920 : 1080} start={start} {...p} />;
};
const Shade: React.FC = () => <AbsoluteFill style={{background: 'linear-gradient(to top, rgba(9,9,11,.82) 6%, rgba(9,9,11,0) 52%)'}} />;

/** A coordinate that rolls from the last place to this one, like the numbers on your screen when you travel. */
const Coord: React.FC<{axis: string; from: number; to: number; size: number}> = ({axis, from, to, size}) => {
  const k = useSpring(0, 'soft');
  return (
    <span className="font-mono" style={{fontSize: size, fontWeight: 600, letterSpacing: '-.06em', color: brand.color.text, fontVariantNumeric: 'tabular-nums', lineHeight: 1}}>
      <span style={{color: brand.color.accent}}>{axis}</span> {Math.round(mix(Math.min(1, k), from, to))}
    </span>
  );
};

type Site = {file: string; name: string; at: [number, number]; line: string};
const SITES: Site[] = [
  {file: 'citadel', name: 'The Citadel', at: [0, -240], line: 'Towers, gatehouses, one courtyard to hold.'},
  {file: 'conquest', name: 'Conquest', at: [0, 232], line: 'Four shrines. Four colours.'},
  {file: 'ember', name: 'KOTH Ember', at: [200, -200], line: 'Hold the keep. Pick your prize.'},
  {file: 'stairway', name: 'The Stairway', at: [200, 200], line: 'Fight your way up.'},
  {file: 'core', name: 'Core Sanctum', at: [-200, -200], line: 'Inside the standing stones.'},
];

const SiteShot: React.FC<{s: Site; prev: [number, number]}> = ({s, prev}) => {
  const tall = useTall();
  const c = tall ? 92 : 96;
  return (
    <AbsoluteFill>
      <Shot name={s.file} /><Shade />
      <div style={{position: 'absolute', left: tall ? 72 : 96, right: 40, bottom: tall ? 440 : 84}}>
        <div style={{display: 'flex', gap: tall ? 44 : 60, marginBottom: tall ? 26 : 22}}><Coord axis="X" from={prev[0]} to={s.at[0]} size={c} /><Coord axis="Z" from={prev[1]} to={s.at[1]} size={c} /></div>
        <Display size={tall ? 138 : 200} weight={840}><Slam at={0} from={1.1}>{s.name}</Slam></Display>
        <Display size={tall ? 48 : 56} weight={600} style={{letterSpacing: '-.03em', lineHeight: 1.2, marginTop: 18, color: '#D6D6DB'}}><Rise at={8}>{s.line}</Rise></Display>
      </div>
    </AbsoluteFill>
  );
};

const Title: React.FC = () => {
  const tall = useTall();
  const frame = useCurrentFrame();
  return (
    <AbsoluteFill style={{background: brand.color.bg, alignItems: 'center', justifyContent: 'center'}}>
      <Display size={tall ? 460 : 620} weight={860} style={{letterSpacing: '-.07em'}}>{frame < beat(2) ? <Slam key="a" at={0} from={1.2}>HCF</Slam> : <Slam key="b" at={beat(2)} from={1.3}><span style={{color: brand.color.accent}}>2.0</span></Slam>}</Display>
    </AbsoluteFill>
  );
};

const Number: React.FC<{n: number; line: string}> = ({n, line}) => {
  const tall = useTall();
  const k = useSpring(0, 'soft');
  return (
    <AbsoluteFill style={{background: brand.color.text}}>
      <div style={{position: 'absolute', left: tall ? 72 : 110, top: tall ? 520 : 110}}>
        <Display size={tall ? 620 : 640} weight={860} style={{color: brand.color.bg, letterSpacing: '-.075em', lineHeight: .84, fontVariantNumeric: 'tabular-nums'}}>{Math.round(mix(Math.min(1, k), 0, n))}</Display>
        <Display size={tall ? 104 : 132} weight={780} style={{color: brand.color.bg, marginTop: 60, lineHeight: 1}}><Rise at={3}>{line}</Rise></Display>
      </div>
    </AbsoluteFill>
  );
};

const EVENTS = ['Skydrops', 'Feast', 'Payload', 'Hot Zone', 'The Rift'];
const Events: React.FC = () => {
  const tall = useTall();
  const frame = useCurrentFrame();
  const on = Math.min(EVENTS.length - 1, EVENTS.reduce((n, _, i) => (frame >= beat(43 + i) - beat(43) ? i : n), 0));
  return (
    <AbsoluteFill style={{background: brand.color.bg, justifyContent: 'center', paddingLeft: tall ? 72 : 110}}>
      {EVENTS.map((e, i) => <Display key={e} size={tall ? 178 : 176} weight={840} style={{lineHeight: 1.03, color: i === on ? brand.color.text : i < on ? '#4A4A52' : 'rgba(255,255,255,.07)'}}>{e}</Display>)}
    </AbsoluteFill>
  );
};

const NetEnd: React.FC<{line: string}> = ({line}) => {
  const tall = useTall();
  const k = useSpring(0, 'slam'), u = useSpring(beat(1), 'snap');
  return (
    <AbsoluteFill style={{background: brand.color.bg, alignItems: 'center', justifyContent: 'center', paddingBottom: tall ? 160 : 0}}>
      <Img src={staticFile(brand.network.icon)} style={{width: 190, height: 190, borderRadius: 40, transform: `scale(${mix(k, 1.3, 1)})`, opacity: Math.min(1, k * 1.5)}} />
      <Display size={tall ? 138 : 170} weight={840} style={{marginTop: 52}}><Rise at={4}>{brand.network.name}</Rise></Display>
      <Display size={tall ? 52 : 58} weight={600} style={{marginTop: 26, letterSpacing: '-.03em', lineHeight: 1.2, color: '#C9C9D0'}}><Rise at={9}>{line}</Rise></Display>
      <div className="font-mono" style={{marginTop: 64, background: brand.color.accent, color: '#fff', borderRadius: 26, padding: tall ? '34px 46px' : '32px 56px', fontSize: tall ? 58 : 66, fontWeight: 600, letterSpacing: '-.05em', opacity: Math.min(1, u), transform: `translateY(${mix(u, 50, 0)}px)`}}>{brand.network.ip}</div>
    </AbsoluteFill>
  );
};

export const NET_HCF = 56;
export const NetHcf: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 4, 10, 16, 22, 28, 34, 37, 40, 43, 48, NET_HCF]}>{[
      <Push key="t"><Title /></Push>,
      ...SITES.map((s, i) => <SiteShot key={s.file} s={s} prev={i ? SITES[i - 1].at : [0, 0]} />),
      <Push key="1"><Number n={16} line="custom enchants." /></Push>, <Push key="2"><Number n={16} line="ability items." /></Push>, <Push key="3"><Number n={50} line="free pass tiers." /></Push>,
      <Push key="e"><Events /></Push>, <NetEnd key="x" line="HCF 2.0 is live. Free to play." />,
    ]}</Cuts>
    <Track name="net_hcf" />
  </AbsoluteFill>
);

const ARENAS = ['volcano', 'ice', 'jungle', 'nether', 'oriental', 'end', 'tropical', 'mesa', 'underwater', 'fantasy'];
const Name = (a: string) => a === 'end' ? 'The End' : a[0].toUpperCase() + a.slice(1);

const Arena: React.FC<{a: string; i: number}> = ({a, i}) => {
  const tall = useTall();
  return (
    <AbsoluteFill>
      <Shot name={a} start={30} /><Shade />
      <div style={{position: 'absolute', left: tall ? 72 : 96, bottom: tall ? 450 : 76}}>
        <span className="font-mono" style={{fontSize: 54, fontWeight: 600, color: '#fff', letterSpacing: '-.05em'}}>{String(i + 1).padStart(2, '0')}<span style={{opacity: .5}}>/10</span></span>
        <Display size={tall ? 176 : 250} weight={860} style={{marginTop: 12}}><Slam at={0} from={1.12}>{Name(a)}</Slam></Display>
      </div>
    </AbsoluteFill>
  );
};

/** All ten at once: the picture pulls back from one arena to the whole set. */
const Wall: React.FC = () => {
  const tall = useTall();
  const {width: W, height: H} = useVideoConfig();
  const k = useSpring(0, 'heavy');
  const cols = tall ? 2 : 5, rows = 10 / cols, g = 10;
  const w = (W - g * (cols - 1)) / cols, h = (H - g * (rows - 1)) / rows;
  const s = Math.max(w / (tall ? 1080 : 1920), h / (tall ? 1920 : 1080));
  const vw = (tall ? 1080 : 1920) * s, vh = (tall ? 1920 : 1080) * s;
  const zoom = mix(Math.min(1, k), cols, 1);
  return (
    <AbsoluteFill style={{background: brand.color.bg, overflow: 'hidden'}}>
      <div style={{position: 'absolute', width: W, height: H, transformOrigin: tall ? '0 50%' : '50% 0', transform: `scale(${zoom})`}}>
        {ARENAS.map((a, i) => <div key={a} style={{position: 'absolute', overflow: 'hidden', left: (i % cols) * (w + g), top: Math.floor(i / cols) * (h + g), width: w, height: h}}><Shot name={a} speed={0.5} scale={s} x={(w - vw) / 2} y={(h - vh) / 2} /></div>)}
      </div>
      <AbsoluteFill style={{background: `rgba(9,9,11,${.46 * Math.min(1, k)})`, alignItems: 'center', justifyContent: 'center'}}>
        <Display size={tall ? 184 : 300} weight={860} style={{textAlign: 'center'}}><Slam at={beat(2)} from={1.2}>Ten arenas.</Slam></Display>
      </AbsoluteFill>
    </AbsoluteFill>
  );
};

const KitTitle: React.FC = () => {
  const tall = useTall();
  return (
    <AbsoluteFill>
      <Shot name="island" /><AbsoluteFill style={{background: 'rgba(9,9,11,.24)'}} />
      <AbsoluteFill style={{alignItems: 'center', justifyContent: 'center'}}><Display size={tall ? 200 : 330} weight={860} style={{textAlign: 'center', lineHeight: .9}}><Slam at={0} from={1.2}>Where will</Slam><br /><Slam at={beat(1)} from={1.2}>you fight?</Slam></Display></AbsoluteFill>
    </AbsoluteFill>
  );
};

const Agora: React.FC = () => {
  const tall = useTall();
  return (
    <AbsoluteFill>
      <Shot name="agora" /><Shade />
      <div style={{position: 'absolute', left: tall ? 72 : 96, bottom: tall ? 450 : 80}}>
        <Display size={tall ? 190 : 230} weight={860}><Slam at={0} from={1.12}>The Agora</Slam></Display>
        <Display size={tall ? 50 : 60} weight={600} style={{letterSpacing: '-.03em', lineHeight: 1.2, marginTop: 18, color: '#D6D6DB'}}><Rise at={7}>The original KitPvP map. Full time.</Rise></Display>
      </div>
    </AbsoluteFill>
  );
};

export const NET_KITPVP = 44;
export const NetKitpvp: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, ...ARENAS.map((_, i) => 4 + 2 * i), 24, 30, 36, NET_KITPVP]}>{[
      <KitTitle key="t" />, ...ARENAS.map((a, i) => <Arena key={a} a={a} i={i} />), <Wall key="w" />, <Agora key="a" />, <NetEnd key="x" line="KitPvP and duels. Free to play." />,
    ]}</Cuts>
    <Track name="net_kitpvp" />
  </AbsoluteFill>
);
