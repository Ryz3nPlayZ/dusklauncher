/**
 * A wardrobe tile's picture of a skin: the offscreen skinview3d still from
 * lib/skinSnapshot, with the flat paper doll standing in until it lands (or
 * if WebGL is unavailable).
 */
import { useEffect, useState } from 'react';
import steveSkin from '../assets/skins/steve.png';
import type { SkinModel } from '../lib/api';
import { snapshotLook, snapshotSkin } from '../lib/skinSnapshot';
import CapeSwatch from './CapeSwatch';
import SkinDoll from './SkinDoll';

export default function SkinSnapshot({
  skin,
  model = 'auto',
  className,
}: {
  skin?: string | null;
  model?: SkinModel | 'auto';
  className?: string;
}) {
  const src = skin || steveSkin;
  const [png, setPng] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setPng(null);
    snapshotSkin(src, model)
      .then((url) => !cancelled && setPng(url))
      .catch((e) => console.warn('skin snapshot failed', e));
    return () => {
      cancelled = true;
    };
  }, [src, model]);

  if (!png) return <SkinDoll skin={src} scale={6} className={className} />;
  return <img className={['snap', className ?? ''].join(' ')} src={png} alt="" draggable={false} />;
}

/**
 * A cape tile: your own skin from behind, wearing it (or an elytra cut from
 * it), the way OneClient's wardrobe shows capes. The flat cape swatch stands
 * in until the still lands.
 */
export function CapeSnapshot({
  cape,
  skin,
  model = 'auto',
  ears,
  frameMs,
  elytra = false,
}: {
  cape?: string | null;
  skin?: string | null;
  model?: SkinModel | 'auto';
  ears?: string | null;
  frameMs?: number;
  elytra?: boolean;
}) {
  const src = skin || steveSkin;
  const [png, setPng] = useState<string | null>(null);

  useEffect(() => {
    let cancelled = false;
    setPng(null);
    if (!cape) return;
    snapshotLook({ skin: src, model, cape, ears, backEquipment: elytra ? 'elytra' : 'cape' })
      .then((url) => !cancelled && setPng(url))
      .catch((e) => console.warn('cape snapshot failed', e));
    return () => {
      cancelled = true;
    };
  }, [src, model, cape, ears, elytra]);

  if (!png) return <CapeSwatch src={cape} scale={6} frameMs={frameMs} />;
  return <img className="snap" src={png} alt="" draggable={false} />;
}
