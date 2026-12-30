import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Captions, Cuts, EndCard, Push, SAFE, Take, Track} from '../ui/Short';
import {Display, Slam} from '../ui/Type';

/** A shop tag that drops in with a price, gets struck out and flips to "Free". */
const Tag: React.FC<{price: string; flipAt: number; big?: boolean}> = ({price, flipAt, big}) => {
  const frame = useCurrentFrame();
  const drop = useSpring(0, 'bouncy');
  const f = interpolate(frame, [flipAt - 4, flipAt + 5], [0, 180], clamp);
  const cut = interpolate(frame, [flipAt - 16, flipAt - 8], [0, 1], clamp);
  const free = f > 90;
  const S = big ? 1.28 : 1;
  return (
    <div style={{position: 'absolute', right: 110, top: 900, transform: `translateY(${mix(drop, -700, 0)}px) rotate(${mix(drop, 16, -6)}deg)`, transformOrigin: '50% -200px'}}>
      <div style={{width: 430 * S, height: 236 * S, borderRadius: 30, background: free ? brand.color.accent : '#fff', transform: `scaleY(${Math.abs(Math.cos((f * Math.PI) / 180))})`, display: 'flex', alignItems: 'center', justifyContent: 'center', boxShadow: '0 40px 70px rgba(0,0,0,.42)', position: 'relative'}}>
        <div style={{position: 'absolute', left: 26, top: '50%', width: 30, height: 30, marginTop: -15, borderRadius: 15, background: 'rgba(9,9,11,.82)'}} />
        <Display size={(free ? 158 : 128) * S} weight={860} style={{color: free ? '#fff' : brand.color.bg, lineHeight: 1, marginLeft: 34}}>{free ? 'Free' : price}</Display>
        {!free ? <div style={{position: 'absolute', left: 74, top: '48%', height: 17 * S, width: (320 * S) * cut, background: brand.color.accent}} /> : null}
      </div>
    </div>
  );
};

const Look: React.FC<{src: string; price: string; flip: number; name?: string; big?: boolean; start?: number}> = ({src, price, flip, name, big, start = 0}) => (
  <AbsoluteFill>
    <Take src={src} w={1080} h={1920} start={start} />
    <AbsoluteFill style={{background: 'linear-gradient(180deg, rgba(9,9,11,.5) 0%, rgba(9,9,11,0) 34%, rgba(9,9,11,0) 70%, rgba(9,9,11,.45) 100%)'}} />
    {name ? <div style={{position: 'absolute', left: SAFE.left, top: 236}}><Display size={118} weight={820} style={{textShadow: '0 4px 40px rgba(0,0,0,.5)', width: 860}}><Slam at={0} from={1.12}>{name}</Slam></Display></div> : null}
    <Tag price={price} flipAt={beat(flip)} big={big} />
  </AbsoluteFill>
);

const Hook: React.FC = () => (
  <>
    <Look src="v_koi.mp4" price="Paid?" flip={6} big />
    <Captions top={236} shade list={[{at: 0, text: <>Pay for<br />wings?</>, size: 210}, {at: 4, text: 'Nah.', size: 260}, {at: 6, text: 'Free.', size: 260}]} />
  </>
);

const Row: React.FC<{at: number; n: string; label: string}> = ({at, n, label}) => (
  <div style={{marginBottom: 62}}>
    <Display size={236} weight={860} style={{color: brand.color.bg, lineHeight: 0.9, letterSpacing: '-.065em'}}><Slam at={beat(at)}>{n}</Slam></Display>
    <Display size={100} weight={760} style={{color: brand.color.bg, lineHeight: 1.05}}><Slam at={beat(at) + 3} from={1.12}>{label}</Slam></Display>
  </div>
);
const Sum: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.text}}>
    <div style={{position: 'absolute', left: 64, top: 250}}>
      <Row at={0} n={`${brand.counts.cosmetics}`} label="cosmetics" />
      <Row at={2} n={`${brand.counts.mods}`} label="mods" />
      <div><Display size={330} weight={860} style={{color: brand.color.accent, letterSpacing: '-.07em', lineHeight: 0.95}}><Slam at={beat(4)}>Free.</Slam></Display></div>
    </div>
  </AbsoluteFill>
);

const Nope: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Captions top={620} list={[{at: 0, text: <>No price<br />tags.</>, size: 210}, {at: 2, text: 'No coins.', size: 230}, {at: 4, text: <>No premium<br />tier.</>, size: 180}]} />
  </AbsoluteFill>
);

export const SHORT_C = 44;
/** Short C, "Anti-paywall": every shop tag flips to "Free". No client is named and no amount is claimed. */
export const ShortC: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 8, 11, 14, 17, 20, 28, 35, SHORT_C]}>
      {[
        <Hook key="h" />,
        <Look key="1" src="v_mecha.mp4" name="Mecha Wings" price="Paid?" flip={1.5} />,
        <Look key="2" src="v_dragon.mp4" name="Imperial Dragon Cape" price="Paid?" flip={1.5} />,
        <Look key="3" src="v_glass.mp4" name="Stained Glass Wings" price="Paid?" flip={1.5} />,
        <Look key="4" src="v_moth.mp4" name="Luna Moth Wings" price="Paid?" flip={1.5} />,
        <Push key="s"><Sum /></Push>, <Push key="n"><Nope /></Push>, <EndCard key="e" />,
      ]}
    </Cuts>
    <Track name="short_c" />
  </AbsoluteFill>
);
