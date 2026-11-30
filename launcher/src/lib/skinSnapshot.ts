/**
 * Still renders for the wardrobe grids: one shared offscreen skinview3d
 * viewer draws each look once to a PNG, so a tile shows the real model (the
 * overlay layer standing off the body, slim arms, shading, a cape on the
 * back) without a WebGL context per tile. Stills are cached per look for
 * the session.
 *
 * Framing after OneClient's wardrobe: a three-quarter turn and a relaxed
 * stance rather than a mugshot; capes from behind, worn on your own skin.
 */
import type * as SV from 'skinview3d';
import type { SkinModel } from './api';

/* CSS pixels; drawn at 2× so the tiles stay sharp on Retina screens */
const W = 256;
const H = 416;

const cache = new Map<string, Promise<string>>();
let viewerPromise: Promise<SV.SkinViewer> | null = null;
/* one viewer, one look at a time: renders queue behind each other */
let queue: Promise<unknown> = Promise.resolve();

async function viewer(): Promise<SV.SkinViewer> {
  return (viewerPromise ??= import('skinview3d').then((lib) => {
    const canvas = document.createElement('canvas');
    const v = new lib.SkinViewer({
      canvas,
      width: W,
      height: H,
      pixelRatio: 2,
      renderPaused: true,
      preserveDrawingBuffer: true,
      enableControls: false,
    });
    v.fov = 38;
    v.zoom = 0.98;
    v.globalLight.intensity = 2.4;
    v.cameraLight.intensity = 0.75;
    return v;
  }));
}

/** the first frame of a cape sheet: an animated MinecraftCapes strip
 *  (height ≠ width/2) is cut to its top frame */
async function firstCapeFrame(src: string): Promise<HTMLCanvasElement | HTMLImageElement> {
  const img = new Image();
  img.src = src;
  await img.decode();
  const w = img.naturalWidth;
  const frameH = Math.max(1, Math.floor(w / 2));
  if (img.naturalHeight === frameH) return img;
  const c = document.createElement('canvas');
  c.width = w;
  c.height = frameH;
  c.getContext('2d')!.drawImage(img, 0, 0, w, frameH, 0, 0, w, frameH);
  return c;
}

/* a relaxed stance: arms off the sides a touch, one leg forward */
function pose(v: SV.SkinViewer, turn: number) {
  const p = v.playerObject;
  p.rotation.set(0, turn, 0);
  const s = p.skin;
  s.head.rotation.set(0.06, -turn * 0.35, 0);
  s.rightArm.rotation.set(0.22, 0, 0.07);
  s.leftArm.rotation.set(-0.22, 0, -0.07);
  s.rightLeg.rotation.set(-0.16, 0, 0);
  s.leftLeg.rotation.set(0.16, 0, 0);
}

export interface Look {
  skin: string;
  model?: SkinModel | 'auto';
  /** a cape sheet (data URL); with one, the still shows the back */
  cape?: string | null;
  /** 14×7 MinecraftCapes ears */
  ears?: string | null;
  backEquipment?: 'cape' | 'elytra';
}

/** a data-URL PNG of the look, or a rejection if a sheet fails to load */
export function snapshotLook(look: Look): Promise<string> {
  const model = look.model ?? 'auto';
  const back = look.backEquipment ?? 'cape';
  const key = [model, back, look.skin, look.cape ?? '', look.ears ?? ''].join('|');
  let hit = cache.get(key);
  if (!hit) {
    // a failed render must not reject every later one queued behind it
    hit = (queue = queue.catch(() => undefined).then(async () => {
      const v = await viewer();
      await v.loadSkin(look.skin, {
        model: model === 'auto' ? 'auto-detect' : model === 'slim' ? 'slim' : 'default',
      });
      if (look.cape) v.loadCape(await firstCapeFrame(look.cape), { backEquipment: back });
      else v.loadCape(null);
      if (look.ears) await Promise.resolve(v.loadEars(look.ears, { textureType: 'standalone' }));
      else v.loadEars(null);
      // capes face away (three-quarter from behind); skins face in
      pose(v, look.cape ? Math.PI - 0.62 : 0.42);
      if (look.cape) v.playerObject.cape.rotation.x = 0.14;
      v.render();
      return v.canvas.toDataURL('image/png');
    })) as Promise<string>;
    cache.set(key, hit);
    hit.catch(() => cache.delete(key));
  }
  return hit;
}

/** a skin on its own, standing three-quarter on */
export function snapshotSkin(src: string, model: SkinModel | 'auto' = 'auto'): Promise<string> {
  return snapshotLook({ skin: src, model });
}
