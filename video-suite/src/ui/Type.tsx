import React from 'react';
import {Img, staticFile, useCurrentFrame} from 'remotion';
import {brand} from '../brandConfig';
import {mix, useSpring} from '../lib/motion';

/** Big headline type: tight, heavy. */
export const Display: React.FC<{size: number; children: React.ReactNode; weight?: number; style?: React.CSSProperties; className?: string}> = ({size, children, weight = 780, style, className}) => (
  <div className={`font-sans text-paper ${className ?? ''}`} style={{fontSize: size, fontWeight: weight, letterSpacing: '-0.052em', lineHeight: 0.92, fontVariationSettings: '"opsz" 32', ...style}}>
    {children}
  </div>
);

/** A word that lands on the beat: arrives large and settles. */
export const Slam: React.FC<{at: number; children: React.ReactNode; from?: number}> = ({at, children, from = 1.34}) => {
  const frame = useCurrentFrame();
  const k = useSpring(at, 'slam');
  return (
    <span style={{display: 'inline-block', transform: `scale(${mix(k, from, 1)})`, filter: k < 0.985 ? `blur(${Math.max(0, (1 - k) * 14)}px)` : undefined, opacity: frame < at ? 0 : Math.min(1, 0.35 + k), transformOrigin: '0% 60%'}}>
      {children}
    </span>
  );
};

/** Rises out of a mask, for quieter lines. */
export const Rise: React.FC<{at: number; children: React.ReactNode; style?: React.CSSProperties}> = ({at, children, style}) => {
  const k = useSpring(at, 'snap');
  return (
    <span style={{display: 'inline-block', overflow: 'hidden', verticalAlign: 'bottom', padding: '.16em .06em .16em 0', margin: '-.16em -.06em -.16em 0', ...style}}>
      <span style={{display: 'inline-block', transform: `translateY(${mix(k, 130, 0)}%)`}}>{children}</span>
    </span>
  );
};

/** The brand: logo files when they're set, otherwise the name in type. `height` is the letter height in px. */
export const Wordmark: React.FC<{height: number; at?: number}> = ({height, at = 0}) => {
  const a = useSpring(at, 'slam');
  const b = useSpring(at + 5, 'snap');
  return (
    <div className="flex items-center" style={{gap: height * 0.36}}>
      {brand.logoMark ? (
        <Img src={staticFile(brand.logoMark)} style={{height: height * 1.45, transform: `translateX(${mix(a, -height * 1.6, 0)}px) scale(${mix(a, 1.25, 1)})`, opacity: Math.min(1, a * 1.6)}} />
      ) : null}
      <div style={{overflow: 'hidden', padding: height * 0.12, margin: -height * 0.12}}>
        <div style={{transform: `translateX(${mix(b, -112, 0)}%)`}}>
          {brand.logoWord ? <Img src={staticFile(brand.logoWord)} style={{height, display: 'block'}} /> : <Display size={height * 1.36} weight={820}>{brand.name}</Display>}
        </div>
      </div>
    </div>
  );
};

export const Mono: React.FC<{children: React.ReactNode; size?: number; color?: string; style?: React.CSSProperties}> = ({children, size = 20, color = brand.color.muted, style}) => (
  <span className="font-mono" style={{fontSize: size, color, letterSpacing: '-0.01em', fontVariantNumeric: 'tabular-nums', ...style}}>{children}</span>
);
