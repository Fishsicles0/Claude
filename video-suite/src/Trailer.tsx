import React from 'react';
import {AbsoluteFill, Audio, Sequence, staticFile} from 'remotion';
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

export const Trailer: React.FC = () => (
  <AbsoluteFill style={{background: brand.color.bg}}>
    {scenes.map((Scene, i) => (
      <Sequence key={i} from={cuts[i]} durationInFrames={cuts[i + 1] - cuts[i]} name={Scene.name}><Scene /></Sequence>
    ))}
    <Audio src={staticFile(brand.audio.trailer)} volume={brand.audio.volume} />
  </AbsoluteFill>
);
