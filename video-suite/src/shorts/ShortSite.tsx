import React from 'react';
import {AbsoluteFill, interpolate, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, clamp, mix, useSpring} from '../lib/motion';
import {Captions, Cuts, EndCard, Take, Track} from '../ui/Short';

/** The real website, filmed on a phone-sized screen (tools/site-film.cjs). One take, no cuts. */
const Phone: React.FC = () => {
  const frame = useCurrentFrame();
  const k = useSpring(0, 'heavy');
  const S = 0.74, w = 1080 * S, h = 1920 * S;
  const turn = interpolate(frame, [0, beat(31)], [-5, 5], clamp);
  return (
    <AbsoluteFill style={{background: brand.color.text, perspective: 2600}}>
      <div style={{position: 'absolute', left: (1080 - w) / 2 - 18, top: 470, width: w + 36, height: h + 36, borderRadius: 92, background: '#0B0B0D', padding: 18, transform: `translateY(${mix(k, 1100, 0)}px) rotateY(${turn}deg)`, boxShadow: '0 60px 120px rgba(9,9,11,.35), inset 0 0 0 2px #2A2A30'}}>
        <div style={{position: 'relative', width: w, height: h, borderRadius: 74, overflow: 'hidden', background: brand.color.bg}}><Take src="site.mp4" w={1080} h={1920} scale={S} /></div>
      </div>
      <Captions top={190} list={[
        {at: 0, text: <>Our website<br />is a demo.</>, size: 140, color: brand.color.bg}, {at: 5, text: <>The menu<br />works.</>, size: 140, color: brand.color.bg},
        {at: 10.5, text: <>So does<br />the wardrobe.</>, size: 134, color: brand.color.bg}, {at: 18, text: <>Wear it<br />first.</>, size: 140, color: brand.color.bg}, {at: 24, text: <>Then get it<br />for $0.</>, size: 140, color: brand.color.accent},
      ]} />
    </AbsoluteFill>
  );
};

export const SHORT_SITE = 40;
export const ShortSite: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    <Cuts at={[0, 31, SHORT_SITE]}>{[<Phone key="p" />, <EndCard key="e" line="Try it now." />]}</Cuts>
    <Track name="short_site" />
  </AbsoluteFill>
);
