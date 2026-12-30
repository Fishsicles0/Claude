import React from 'react';
import {AbsoluteFill} from 'remotion';
import {brand} from '../brandConfig';
import {Captions, Cuts, EndCard, SAFE, Take, Track} from '../ui/Short';
import {Display, Slam} from '../ui/Type';

/** Real in-game takes, player still, camera drifting. Add a take to the list and it joins the cut. */
const looks: [string, string][] = [
  ['saint', 'Sword Saint Fan'], ['potion', 'Potion Rack'], ['mecha', 'Mecha Wings'], ['cat', 'Cat Carrier'], ['moth', 'Luna Moth Wings'],
  ['glass', 'Stained Glass Wings'], ['fae', 'Fae Wings'], ['owl', 'Snowy Owl'], ['pond', 'Koi Pond'],
];
const EACH = 3, INTRO = 4;

const Look: React.FC<{id: string; name: string; n: number}> = ({id, name, n}) => (
  <AbsoluteFill>
    <Take src={`v_${id}.mp4`} w={1080} h={1920} />
    <AbsoluteFill style={{background: 'linear-gradient(180deg, rgba(9,9,11,.56) 0%, rgba(9,9,11,0) 40%)'}} />
    <div style={{position: 'absolute', left: SAFE.left, right: 60, top: 216}}>
      <span className="font-mono" style={{fontSize: 60, fontWeight: 600, color: '#fff', letterSpacing: '-.05em', textShadow: '0 2px 18px rgba(0,0,0,.45)'}}>{n}<span style={{opacity: .6}}>/{looks.length}</span></span>
      <Display size={150} weight={840} style={{marginTop: 14, lineHeight: 0.98, textShadow: '0 4px 40px rgba(0,0,0,.45)'}}><Slam at={0} from={1.12}>{name}</Slam></Display>
    </div>
  </AbsoluteFill>
);

const Intro: React.FC = () => (
  <AbsoluteFill>
    <Take src="v_koi.mp4" w={1080} h={1920} />
    <AbsoluteFill style={{background: 'linear-gradient(180deg, rgba(9,9,11,.6) 0%, rgba(9,9,11,0) 45%)'}} />
    <Captions top={220} shade list={[{at: 0, text: <>New fits.</>, size: 220}, {at: 2, text: <>Which one<br />is yours?</>, size: 180}]} />
  </AbsoluteFill>
);

export const SHORT_COSMETICS = INTRO + looks.length * EACH + 9;
/** The new cosmetics, one every three beats. */
export const ShortCosmetics: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, ...looks.map((_, i) => INTRO + i * EACH), INTRO + looks.length * EACH, SHORT_COSMETICS]}>
      {[<Intro key="i" />, ...looks.map(([id, name], i) => <Look key={id} id={id} name={name} n={i + 1} />), <EndCard key="e" line={`All ${brand.counts.cosmetics} are free.`} />]}
    </Cuts>
    <Track name="short_cosmetics" />
  </AbsoluteFill>
);
