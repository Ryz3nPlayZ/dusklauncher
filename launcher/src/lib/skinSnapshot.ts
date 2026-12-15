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
import type * as THREE from 'three';
import type { SkinModel } from './api';
import { buildCatalogModel, type CatalogView } from './catalogMesh';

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

/** slots seen from behind: what hangs off the back */
const BACK_SLOTS = new Set(['back', 'cape', 'wings']);

/**
 * A catalog item on its own, framed to its bounds — the in-game wardrobe's
 * tiles crop a render of the item the same way. The player is there (so the
 * item hangs off the right joints) but drawn invisible.
 */
export function snapshotItem(slot: string, view: CatalogView): Promise<string> {
  const key = `item|${slot}|${view.key}|${view.texture.length}|${view.texture.slice(-32)}`;
  let hit = cache.get(key);
  if (!hit) {
    hit = (queue = queue.catch(() => undefined).then(async () => {
      const [v, three] = await Promise.all([viewer(), import('three')]);
      const p = v.playerObject;
      const model = await buildCatalogModel(three, view);
      const skinObj = p.skin as unknown as Record<string, THREE.Object3D>;
      const parts = model.parts.map(({ part, object }) => {
        const parent = part === 'root' ? p.skin : skinObj[part];
        parent.add(object);
        return { parent, object };
      });
      try {
        p.skin.setInnerLayerVisible(false);
        p.skin.setOuterLayerVisible(false);
        v.loadCape(null);
        v.loadEars(null);
        p.rotation.set(0, 0, 0);
        p.skin.resetJoints();
        v.setSize(W, W);
        p.updateMatrixWorld(true);
        const box = new three.Box3();
        parts.forEach(({ object }) => box.expandByObject(object));
        if (box.isEmpty()) throw new Error(`${view.key}: nothing to draw`);
        const sphere = box.getBoundingSphere(new three.Sphere());
        const back = BACK_SLOTS.has(slot) ? -1 : 1;
        const dir = new three.Vector3(0.55 * back, 0.3, 0.78 * back).normalize();
        const half = (v.camera.fov * Math.PI) / 360;
        v.camera.position.copy(sphere.center).addScaledVector(dir, (sphere.radius / Math.sin(half)) * 1.04);
        v.camera.lookAt(sphere.center);
        v.camera.updateProjectionMatrix();
        v.render();
        return v.canvas.toDataURL('image/png');
      } finally {
        parts.forEach(({ parent, object }) => parent.remove(object));
        model.dispose();
        p.skin.setInnerLayerVisible(true);
        p.skin.setOuterLayerVisible(true);
        v.setSize(W, H);
        v.resetCameraPose();
      }
    })) as Promise<string>;
    cache.set(key, hit);
    hit.catch(() => cache.delete(key));
  }
  return hit;
}
