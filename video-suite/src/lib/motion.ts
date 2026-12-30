import {interpolate, spring, useCurrentFrame, useVideoConfig} from 'remotion';

export const BPM = 130;
/** The frame a beat lands on at 60 fps. */
export const beat = (n: number) => Math.round((n * 60 * 60) / BPM);

export const SPRING = {
  slam: {damping: 17, stiffness: 320, mass: 0.6},
  snap: {damping: 22, stiffness: 260, mass: 0.7},
  soft: {damping: 26, stiffness: 120, mass: 1},
  heavy: {damping: 30, stiffness: 70, mass: 1.2},
  bouncy: {damping: 13, stiffness: 240, mass: 0.6},
} as const;

/** 0 to 1 on a spring that starts at frame `at`. */
export const useSpring = (at: number, config: keyof typeof SPRING = 'snap') => {
  const frame = useCurrentFrame();
  const {fps} = useVideoConfig();
  return spring({frame: frame - at, fps, config: SPRING[config]});
};

export const mix = (k: number, a: number, b: number) => a + (b - a) * k;
export const clamp = {extrapolateLeft: 'clamp', extrapolateRight: 'clamp'} as const;
export const fade = (frame: number, a: number, b: number) => interpolate(frame, [a, b], [0, 1], clamp);
/** Repeatable randomness: the same seed gives the same number on every render. */
export const rnd = (seed: number) => {
  const x = Math.sin(seed * 127.1 + 311.7) * 43758.5453;
  return x - Math.floor(x);
};
