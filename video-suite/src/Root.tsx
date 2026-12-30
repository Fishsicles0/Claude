import './style.css';
import './lib/fonts';
import React from 'react';
import {Composition} from 'remotion';
import {Trailer} from './Trailer';
import {beat} from './lib/motion';
import {SHORT_A, ShortA} from './shorts/ShortA';
import {SHORT_B, ShortB} from './shorts/ShortB';
import {SHORT_C, ShortC} from './shorts/ShortC';
import {SHORT_CLIPS, ShortClips} from './shorts/ShortClips';
import {SHORT_COSMETICS, ShortCosmetics} from './shorts/ShortCosmetics';
import {MOD_WALL, ModWall} from './ModWall';
import {SHORT_SITE, ShortSite} from './shorts/ShortSite';
import {SHORT_LAUNCHER, ShortLauncher} from './shorts/ShortLauncher';
import {NET_HCF, NET_KITPVP, NetHcf, NetKitpvp} from './network/Network';

const tall = {width: 1080, height: 1920, fps: 60} as const;

export const Root: React.FC = () => (
  <>
    <Composition id="Trailer" component={Trailer} width={1920} height={1080} fps={60} durationInFrames={1800} />
    <Composition id="ShortA" component={ShortA} {...tall} durationInFrames={beat(SHORT_A)} />
    <Composition id="ShortB" component={ShortB} {...tall} durationInFrames={beat(SHORT_B)} />
    <Composition id="ShortC" component={ShortC} {...tall} durationInFrames={beat(SHORT_C)} />
    <Composition id="ShortClips" component={ShortClips} {...tall} durationInFrames={beat(SHORT_CLIPS)} />
    <Composition id="ShortCosmetics" component={ShortCosmetics} {...tall} durationInFrames={beat(SHORT_COSMETICS)} />
    <Composition id="ModWall" component={ModWall} width={1920} height={1080} fps={60} durationInFrames={beat(MOD_WALL)} />
    <Composition id="ShortSite" component={ShortSite} {...tall} durationInFrames={beat(SHORT_SITE)} />
    <Composition id="ShortLauncher" component={ShortLauncher} {...tall} durationInFrames={beat(SHORT_LAUNCHER)} />
    <Composition id="NetHcf" component={NetHcf} width={1920} height={1080} fps={60} durationInFrames={beat(NET_HCF)} />
    <Composition id="NetHcfTall" component={NetHcf} {...tall} durationInFrames={beat(NET_HCF)} />
    <Composition id="NetKitpvp" component={NetKitpvp} width={1920} height={1080} fps={60} durationInFrames={beat(NET_KITPVP)} />
    <Composition id="NetKitpvpTall" component={NetKitpvp} {...tall} durationInFrames={beat(NET_KITPVP)} />
  </>
);
