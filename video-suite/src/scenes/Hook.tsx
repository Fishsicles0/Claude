import React from 'react';
import {AbsoluteFill, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {beat, mix, rnd, useSpring} from '../lib/motion';
import {Display, Slam, Wordmark} from '../ui/Type';

const BREAK = beat(7);
const Dot = () => <span style={{color: brand.color.accent}}>.</span>;

const Second: React.FC = () => (
  <AbsoluteFill className="justify-center" style={{paddingLeft: 110}}>
    <Display size={236} weight={830}>
      <Slam at={beat(4)}>STOP SETTLING</Slam>
      <br />
      <Slam at={beat(5.5)}>FOR BLOAT<Dot /></Slam>
    </Display>
  </AbsoluteFill>
);

/** The frame cut into glass: every shard is the same picture clipped to a triangle, thrown out from the point of impact. */
const Shatter: React.FC<{at: number; children: React.ReactNode}> = ({at, children}) => {
  const frame = useCurrentFrame();
  const f = frame - at;
  if (f < 0) return <>{children}</>;
  if (f > 58) return null;
  const COLS = 11, ROWS = 6, W = 1920, H = 1080, hit = [980, 560];
  const pt = (c: number, r: number) => {
    const s = c * 31 + r * 57;
    const jx = c === 0 || c === COLS ? 0 : (rnd(s) - 0.5) * 120;
    const jy = r === 0 || r === ROWS ? 0 : (rnd(s + 9) - 0.5) * 120;
    return [(c / COLS) * W + jx, (r / ROWS) * H + jy];
  };
  const shards: React.ReactNode[] = [];
  for (let r = 0; r < ROWS; r++) for (let c = 0; c < COLS; c++) for (let half = 0; half < 2; half++) {
    const p = half ? [pt(c, r), pt(c + 1, r + 1), pt(c, r + 1)] : [pt(c, r), pt(c + 1, r), pt(c + 1, r + 1)];
    const cx = (p[0][0] + p[1][0] + p[2][0]) / 3, cy = (p[0][1] + p[1][1] + p[2][1]) / 3;
    const dx = cx - hit[0], dy = cy - hit[1], d = Math.hypot(dx, dy) + 60;
    const seed = r * 100 + c * 3 + half;
    const t = Math.max(0, f - d / 260);                       // the crack travels outwards
    const drag = (1 - Math.exp(-t * 0.055)) / 0.055;           // thrown fast, slowed by air
    const v = 15 + 2600 / (d + 90) + rnd(seed) * 9;
    const x = (dx / d) * v * drag, y = (dy / d) * v * drag * 0.8 + 0.17 * t * t;
    const rot = (rnd(seed + 5) - 0.5) * 7 * t;
    shards.push(
      <AbsoluteFill key={seed} style={{
        clipPath: `polygon(${p.map((q) => `${q[0]}px ${q[1]}px`).join(',')})`,
        transformOrigin: `${cx}px ${cy}px`,
        transform: `perspective(1600px) translate3d(${x}px,${y}px,${(rnd(seed + 2) - 0.2) * 16 * t}px) rotate3d(${rnd(seed + 7) - 0.5},${rnd(seed + 8) - 0.5},.35,${rot}deg)`,
        opacity: Math.max(0, 1 - Math.max(0, t - 20) / 30),
      }}>
        <AbsoluteFill style={{background: t > 0 ? `rgba(255,255,255,${0.028 * rnd(seed + 3)})` : undefined}} />
        {children}
      </AbsoluteFill>,
    );
  }
  return <>{shards}</>;
};

export const Hook: React.FC = () => {
  const frame = useCurrentFrame();
  const first = frame < beat(4) - 1;
  const push = 1 + 0.012 * Math.min(1, frame / beat(4));
  const reveal = useSpring(BREAK + 6, 'soft');
  return (
    <AbsoluteFill style={{background: brand.color.bg}}>
      {frame >= BREAK ? (
        <AbsoluteFill className="items-center justify-center" style={{transform: `scale(${mix(reveal, 0.9, 1)})`}}>
          <Wordmark height={150} at={BREAK + 8} />
        </AbsoluteFill>
      ) : null}
      {first ? (
        <AbsoluteFill className="justify-center" style={{paddingLeft: 110, transform: `scale(${push})`, transformOrigin: '0 50%'}}>
          <Display size={282} weight={830}>
            <Slam at={-6}>STOP PAYING</Slam>
            <br />
            <Slam at={beat(2)}>FOR FRAMES<Dot /></Slam>
          </Display>
        </AbsoluteFill>
      ) : (
        <Shatter at={BREAK}><Second /></Shatter>
      )}
    </AbsoluteFill>
  );
};
