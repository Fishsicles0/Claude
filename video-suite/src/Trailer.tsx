import React from 'react';
import {AbsoluteFill, Audio, Sequence, staticFile, useCurrentFrame} from 'remotion';
import {brand} from './brandConfig';
import {beat} from './lib/motion';
import {Hook} from './scenes/Hook';
import {Interface} from './scenes/Interface';
import {Launch} from './scenes/Launch';
import {Manifesto} from './scenes/Manifesto';
import {Performance} from './scenes/Performance';

/** 30 seconds at 60 fps is exactly 65 beats of 130 BPM, so every cut is on a beat. */
const cuts = [beat(0), beat(9), beat(25), beat(41), beat(54), beat(65)];
const scenes = [Hook, Interface, Performance, Manifesto, Launch];

/** A push so slow you feel it more than see it. Nothing on screen ever stands still. */
const Push: React.FC<{by: number; children: React.ReactNode}> = ({by, children}) => <AbsoluteFill style={{transform: `scale(${1 + useCurrentFrame() * by})`}}>{children}</AbsoluteFill>;

export const Trailer: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    {scenes.map((Scene, i) => (
      <Sequence key={i} from={cuts[i]} durationInFrames={cuts[i + 1] - cuts[i]} name={Scene.name}>{i > 1 ? <Push by={0.00012}><Scene /></Push> : <Scene />}</Sequence>
    ))}
    <Audio src={staticFile(brand.audio.trailer)} volume={brand.audio.volume} />
  </AbsoluteFill>
);
