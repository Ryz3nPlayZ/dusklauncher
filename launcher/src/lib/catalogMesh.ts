/**
 * Essential-format (Bedrock geometry) catalog items on the skinview3d player —
 * what Dusk+ wears from `loadout.models`.
 *
 * Bedrock model space is pixels, y up, the figure facing −z; skinview3d's is
 * the same with the figure facing +z, so a point v maps to c(v) = (x, y, −z).
 * Each top-level part bone (head, body, arm_left …) is hung off the matching
 * skinview3d part through a container placed at J − c(P), where P is that
 * joint's Bedrock pivot and J where skinview3d puts the joint inside the part
 * (only the body differs: its group sits at the torso's centre, 6 px below
 * the neck). Inside a container the coordinates are plain c(Bedrock).
 */
import type * as THREE from 'three';
import { canvasTexture } from './accessoryMesh';

type V3 = [number, number, number];
type FaceName = 'north' | 'south' | 'east' | 'west' | 'up' | 'down';
interface Face {
  uv: [number, number];
  uv_size: [number, number];
}
interface Cube {
  origin: V3;
  size: V3;
  uv?: [number, number] | Partial<Record<FaceName, Face>>;
  inflate?: number;
  mirror?: boolean;
}
interface Bone {
  name: string;
  parent?: string;
  pivot?: V3;
  rotation?: V3;
  mirror?: boolean;
  cubes?: Cube[];
}
interface Geometry {
  'minecraft:geometry'?: {
    description?: { texture_width?: number; texture_height?: number };
    bones?: Bone[];
  }[];
}

/** a catalog item ready to draw: its geometry JSON and one look's PNG */
export interface CatalogView {
  key: string;
  geometry: unknown;
  texture: string;
}

/** skinview3d part names, as LocalGeometry.PART_BY_NAME maps bones in game */
const PART: Record<string, string> = {};
for (const [part, names] of Object.entries({
  head: ['head', '__head__'],
  body: ['body', '__body__'],
  leftArm: ['arm_left', 'left_arm', 'leftArm', '__arm_left__'],
  rightArm: ['arm_right', 'right_arm', 'rightArm', '__arm_right__'],
  leftLeg: ['leg_left', 'left_leg', 'leftLeg', '__leg_left__'],
  rightLeg: ['leg_right', 'right_leg', 'rightLeg', '__leg_right__'],
})) {
  for (const n of names) PART[n] = part;
}

/** each joint's Bedrock pivot; `root` is the skin group itself (at the neck) */
const PIVOT: Record<string, V3> = {
  root: [0, 24, 0],
  head: [0, 24, 0],
  body: [0, 24, 0],
  rightArm: [-5, 22, 0],
  leftArm: [5, 22, 0],
  rightLeg: [-1.9, 12, 0],
  leftLeg: [1.9, 12, 0],
};

const c = (v: V3 = [0, 0, 0]): V3 => [v[0], v[1], -v[2]];
const DEG = Math.PI / 180;

/** load the PNG and keep only the first frame of an animated strip */
async function firstFrame(dataUrl: string, texW: number, texH: number): Promise<HTMLCanvasElement> {
  const img = new Image();
  img.src = dataUrl;
  await img.decode();
  const canvas = document.createElement('canvas');
  canvas.width = img.width;
  canvas.height = Math.min(img.height, Math.max(1, Math.round((img.width * texH) / texW)));
  canvas.getContext('2d')!.drawImage(img, 0, 0);
  return canvas;
}

/** A pixel rect [x1, y1, x2, y2] in BoxGeometry's per-face vertex order (TL, TR, BL, BR). */
function faceUVs(r: number[], w: number, h: number): number[] {
  const [x1, y1, x2, y2] = r;
  return [x1 / w, 1 - y1 / h, x2 / w, 1 - y1 / h, x1 / w, 1 - y2 / h, x2 / w, 1 - y2 / h];
}

function cubeMesh(three: typeof THREE, cube: Cube, mirror: boolean, texW: number, texH: number, mats: THREE.Material[]) {
  const inflate = cube.inflate ?? 0;
  const [dx, dy, dz] = cube.size;
  const geo = new three.BoxGeometry(
    Math.max(dx + 2 * inflate, 0.001),
    Math.max(dy + 2 * inflate, 0.001),
    Math.max(dz + 2 * inflate, 0.001),
  );
  // faces in BoxGeometry order: +x (west), −x (east), +y (up), −y (down), +z (north), −z (south)
  let rects: (number[] | null)[];
  if (Array.isArray(cube.uv) || !cube.uv) {
    const [u, v] = (cube.uv as [number, number] | undefined) ?? [0, 0];
    rects = [
      [u + dz + dx, v + dz, u + 2 * dz + dx, v + dz + dy],
      [u, v + dz, u + dz, v + dz + dy],
      [u + dz, v, u + dz + dx, v + dz],
      [u + dz + dx, v + dz, u + dz + 2 * dx, v],
      [u + dz, v + dz, u + dz + dx, v + dz + dy],
      [u + 2 * dz + dx, v + dz, u + 2 * dz + 2 * dx, v + dz + dy],
    ];
    if (mirror) rects = [rects[1], rects[0], ...rects.slice(2)];
  } else {
    const faces = cube.uv;
    rects = (['west', 'east', 'up', 'down', 'north', 'south'] as FaceName[]).map((n) => {
      const f = faces[n];
      return f ? [f.uv[0], f.uv[1], f.uv[0] + f.uv_size[0], f.uv[1] + f.uv_size[1]] : null;
    });
  }
  const uvs: number[] = [];
  rects.forEach((r, i) => {
    const rect = r ?? [0, 0, 0, 0];
    uvs.push(...faceUVs(mirror ? [rect[2], rect[1], rect[0], rect[3]] : rect, texW, texH));
    // a face the item leaves out is drawn with the invisible material
    geo.groups[i].materialIndex = r ? 0 : 1;
  });
  geo.setAttribute('uv', new three.Float32BufferAttribute(uvs, 2));
  const mesh = new three.Mesh(geo, mats);
  const [ox, oy, oz] = cube.origin;
  mesh.position.set(ox + dx / 2, oy + dy / 2, -(oz + dz / 2));
  return mesh;
}

/**
 * Build one item. Returns each container with the skinview3d part it hangs
 * from ('root' = the skin group) and a dispose for the GPU resources.
 */
export async function buildCatalogModel(three: typeof THREE, view: CatalogView) {
  const g = (view.geometry as Geometry)['minecraft:geometry']?.[0];
  const bones = g?.bones ?? [];
  const texW = g?.description?.texture_width ?? 64;
  const texH = g?.description?.texture_height ?? 64;
  const texture = canvasTexture(three, await firstFrame(view.texture, texW, texH));
  const mats = [
    new three.MeshStandardMaterial({ map: texture, side: three.DoubleSide, transparent: true, alphaTest: 0.1 }),
    new three.MeshBasicMaterial({ visible: false }),
  ];

  const containers = new Map<string, THREE.Group>();
  const container = (part: string) => {
    let box = containers.get(part);
    if (!box) {
      box = new three.Group();
      box.name = `catalog-${view.key}-${part}`;
      const p = c(PIVOT[part]);
      box.position.set(-p[0], (part === 'body' ? 6 : 0) - p[1], -p[2]);
      containers.set(part, box);
    }
    return box;
  };

  const byName = new Map(bones.map((b) => [b.name, b]));
  const groups = new Map<string, THREE.Group>();
  const build = (bone: Bone): THREE.Group => {
    const done = groups.get(bone.name);
    if (done) return done;
    const group = new three.Group();
    groups.set(bone.name, group);
    const parentBone = bone.parent ? byName.get(bone.parent) : undefined;
    const part = PART[bone.name];
    const pivot = c(bone.pivot);
    if (part || !parentBone) {
      // a part bone (or a top-level one) starts at its joint, wherever it sits in the tree
      group.position.set(...pivot);
      container(part ?? 'root').add(group);
    } else {
      const pp = c(parentBone.pivot);
      group.position.set(pivot[0] - pp[0], pivot[1] - pp[1], pivot[2] - pp[2]);
      build(parentBone).add(group);
    }
    const [rx, ry, rz] = bone.rotation ?? [0, 0, 0];
    group.rotation.set(rx * DEG, -ry * DEG, -rz * DEG, 'ZYX');
    for (const cube of bone.cubes ?? []) {
      const mesh = cubeMesh(three, cube, cube.mirror ?? bone.mirror ?? false, texW, texH, mats);
      mesh.position.set(mesh.position.x - pivot[0], mesh.position.y - pivot[1], mesh.position.z - pivot[2]);
      group.add(mesh);
    }
    return group;
  };
  bones.forEach(build);

  return {
    parts: [...containers].map(([part, object]) => ({ part, object })),
    dispose() {
      for (const box of containers.values()) {
        box.traverse((o) => (o as THREE.Mesh).isMesh && (o as THREE.Mesh).geometry.dispose());
      }
      mats.forEach((m) => m.dispose());
      texture.dispose();
    },
  };
}
