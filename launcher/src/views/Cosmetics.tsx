import { useCallback, useEffect, useMemo, useRef, useState } from 'react';
import AccessorySwatch from '../components/AccessorySwatch';
import PlayerRender, { POSES, type AccessoryView, type Pose } from '../components/PlayerRender';
import SkinSnapshot, { CapeSnapshot } from '../components/SkinSnapshot';
import { snapshotItem } from '../lib/skinSnapshot';
import Outfits from '../components/Outfits';
import PixelGlyph from '../components/px/PixelGlyph';
import { NavCell, NavLabel, PxBox, PxButton, TT } from '../components/px/Px';
import type { CatalogView } from '../lib/catalogMesh';
import {
  api,
  isTauri,
  type Account,
  type AccessoryEntry,
  type AccessoryModelJson,
  type AccountCape,
  type CapeEntry,
  type CatalogItem,
  type ModelCatalog,
  type Loadout,
  type Skin,
  type SkinModel,
} from '../lib/api';
import { detectSkinModel } from '../lib/skin';

/** the cape slot of a loadout, or null when nothing is equipped */
const equippedCape = (l: Loadout | null) => (typeof l?.cape === 'number' ? l.cape : null);
/** the accessories slot of a loadout (ids, in wear order) */
const equippedAccessories = (l: Loadout | null): number[] =>
  Array.isArray(l?.accessories) ? l.accessories.filter((v): v is number => typeof v === 'number') : [];
const sameIds = (a: number[], b: number[]) => a.length === b.length && a.every((v, i) => v === b[i]);

type Tab = 'SKINS' | 'CAPES' | 'ACCESSORIES' | 'OUTFITS' | 'WARDROBE';

export default function Cosmetics({
  account,
  pose,
  onPose,
  onSkinChange,
  onStore,
}: {
  account: Account | null;
  pose: Pose;
  onPose: (p: Pose) => void;
  onSkinChange: () => Promise<void> | void;
  /** the wardrobe only lists what the store has bought; this is the way there */
  onStore: () => void;
}) {
  const [skins, setSkins] = useState<Skin[]>([]);
  const [data, setData] = useState<Record<string, string>>({});
  /* what the PNG says about each skin's arms. The PNG carries no flag: the
     model sent with the skin is what the game uses, so a skin can override
     this (its model) when the pixels read wrong */
  const [detected, setDetected] = useState<Record<string, SkinModel>>({});
  const [picked, setPicked] = useState<string | null>(null);
  const [tab, setTab] = useState<Tab>('SKINS');
  const [note, setNote] = useState<string | null>(null);
  /** the skin being renamed, with the name typed so far */
  const [renaming, setRenaming] = useState<{ skin: string; name: string } | null>(null);
  const [trashing, setTrashing] = useState<string | null>(null);

  // the look: the registry bundled in the client mod + the launcher-wide loadout
  const [capes, setCapes] = useState<CapeEntry[]>([]);
  const [capeData, setCapeData] = useState<Record<number, { cape: string; ears?: string }>>({});
  const [accessories, setAccessories] = useState<AccessoryEntry[]>([]);
  const [accData, setAccData] = useState<Record<number, { texture: string; model: AccessoryModelJson }>>({});
  const [loadout, setLoadout] = useState<Loadout | null>(null);
  const [pickedCape, setPickedCape] = useState<number | null>(null);
  const [pickedAcc, setPickedAcc] = useState<number[]>([]);
  const [elytra, setElytra] = useState(false);
  const [capeNote, setCapeNote] = useState<string | null>(null);
  // the capes Mojang gave the account itself (Migrator, events…): switched
  // live through the profile API, no relog
  const [capeSource, setCapeSource] = useState<'DUSK' | 'MINECRAFT'>('DUSK');
  const [mcCapes, setMcCapes] = useState<AccountCape[] | null>(null);
  const [mcBusy, setMcBusy] = useState(false);
  const loadMcCapes = useCallback(async () => {
    try {
      setMcCapes(await api.listAccountCapes());
    } catch (e) {
      setMcCapes([]);
      setCapeNote(String(e));
    }
  }, []);
  useEffect(() => {
    if (tab === 'CAPES' && capeSource === 'MINECRAFT' && mcCapes === null) void loadMcCapes();
  }, [tab, capeSource, mcCapes, loadMcCapes]);
  const wearMcCape = async (id: string | null) => {
    if (mcBusy) return;
    setMcBusy(true);
    setCapeNote(null);
    try {
      await api.setAccountCape(id);
      await loadMcCapes();
    } catch (e) {
      setCapeNote(String(e));
    } finally {
      setMcBusy(false);
    }
  };
  const mcWorn = mcCapes?.find((c) => c.active)?.id ?? null;

  const load = useCallback(async () => {
    const list = await api.listSkins();
    setSkins(list);
    const entries = await Promise.all(
      list.map(async (s) => [s.name, await api.readSkin(s.name).catch(() => '')] as const),
    );
    setData(Object.fromEntries(entries.filter(([, v]) => v)));
    setPicked((cur) => cur ?? list.find((s) => s.selected)?.name ?? null);
    const models = await Promise.all(
      entries
        .filter(([, v]) => v)
        .map(async ([name, png]) => [name, await detectSkinModel(png).catch(() => 'classic' as const)] as const),
    );
    setDetected(Object.fromEntries(models));
  }, []);

  useEffect(() => {
    void load();
  }, [load]);

  const loadWardrobe = useCallback(async () => {
    setCapeNote(null);
    try {
      const [catalog, lo, inv] = await Promise.all([api.listCosmetics(), api.getLoadout(), api.getInventory()]);
      // the wardrobe is what you own; the whole catalog is the store's
      const owned = new Set(inv.owned);
      catalog.capes = catalog.capes.filter((c) => owned.has(c.id));
      catalog.accessories = catalog.accessories.filter((a) => owned.has(a.id));
      setCapes(catalog.capes);
      setAccessories(catalog.accessories);
      setLoadout(lo);
      setPickedCape(equippedCape(lo));
      setPickedAcc(equippedAccessories(lo));
      const [capeEntries, accEntries] = await Promise.all([
        Promise.all(
          catalog.capes.map(async (c) => {
            const cape = await api.readCosmeticTexture('cape', c.id).catch(() => '');
            const ears = c.ears ? await api.readCosmeticTexture('ears', c.id).catch(() => '') : '';
            return [c.id, { cape, ears: ears || undefined }] as const;
          }),
        ),
        Promise.all(
          catalog.accessories.map(async (a) => {
            const [texture, model] = await Promise.all([
              api.readCosmeticTexture('accessory', a.id).catch(() => ''),
              api.readCosmeticModel(a.id).catch(() => null),
            ]);
            return [a.id, texture && model ? { texture, model } : null] as const;
          }),
        ),
      ]);
      setCapeData(Object.fromEntries(capeEntries.filter(([, v]) => v.cape)));
      setAccData(Object.fromEntries(accEntries.filter((e): e is readonly [number, { texture: string; model: AccessoryModelJson }] => !!e[1])));
    } catch (e) {
      setCapes([]);
      setAccessories([]);
      setCapeNote(String(e));
    }
  }, []);

  useEffect(() => {
    if (tab !== 'SKINS' && loadout === null) void loadWardrobe();
  }, [tab, loadout, loadWardrobe]);

  const current = skins.find((s) => s.selected) ?? null;
  const modelOf = (s: Skin | undefined): SkinModel | undefined => s?.model ?? (s ? detected[s.name] : undefined);
  const pickedSkin = skins.find((s) => s.name === picked);
  /** the arm model the upload declares: the skin's own pick, else read off the PNG */
  const pickedModel: SkinModel = modelOf(pickedSkin) ?? 'classic';
  /** the previewed skin is the one already on the account / selected locally,
   *  with the arms the account has for it */
  const applied =
    !!picked && picked === current?.name && (!account?.skinVariant || account.skinVariant === pickedModel);
  const flipArms = async () => {
    if (!pickedSkin) return;
    const next: SkinModel = pickedModel === 'slim' ? 'classic' : 'slim';
    // matching what the PNG reads is the same as no pick
    const pin = next === detected[pickedSkin.name] ? null : next;
    setNote(null);
    try {
      await api.setSkinModel(pickedSkin.name, pin);
      setSkins((cur) => cur.map((s) => (s.name === pickedSkin.name ? { ...s, model: pin ?? undefined } : s)));
    } catch (e) {
      setNote(String(e));
    }
  };
  /** the same rule the backend holds a name to */
  const nameProblem = (name: string): string | null => {
    const n = name.trim();
    if (n === '' || n.length > 48) return 'A name is 1-48 characters.';
    if (/[/\\.]/.test(n)) return 'A name can’t have / \\ or . in it.';
    if (n !== renaming?.skin && skins.some((s) => s.name === n)) return 'Another skin has that name.';
    return null;
  };
  const renameSkin = async (from: string, to: string) => {
    to = to.trim();
    setRenaming(null);
    if (to === from) return;
    setNote(null);
    try {
      await api.renameSkin(from, to);
      if (picked === from) setPicked(to);
      await load();
    } catch (e) {
      setNote(String(e));
    }
  };
  const deleteSkin = async (name: string) => {
    setTrashing(null);
    setNote(null);
    try {
      await api.deleteSkin(name);
      // load() keeps a pick it already has, so let go of this one first
      if (picked === name) setPicked(null);
      await load();
    } catch (e) {
      setNote(String(e));
    }
  };
  const resetSkin = async () => {
    setNote(null);
    try {
      await api.resetSkin();
      await load();
      await onSkinChange();
    } catch (e) {
      setNote(String(e));
    }
  };
  const wornCape = equippedCape(loadout);
  const wornAcc = useMemo(() => equippedAccessories(loadout), [loadout]);
  const lookDirty = pickedCape !== wornCape || !sameIds(pickedAcc, wornAcc);

  /** the accessories the viewer should wear right now (picked, with assets) */
  const previewAccessories = useMemo<AccessoryView[]>(
    () =>
      pickedAcc.flatMap((id) => {
        const entry = accessories.find((a) => a.id === id);
        const data = accData[id];
        return entry && data ? [{ entry, model: data.model, texture: data.texture }] : [];
      }),
    [pickedAcc, accessories, accData],
  );

  const toggleAccessory = useCallback((id: number) => {
    setPickedAcc((cur) => (cur.includes(id) ? cur.filter((v) => v !== id) : [...cur, id]));
  }, []);

  /** the loadout with the picked cape + accessories in it */
  const pickedLook = useMemo(() => {
    const next: Loadout = { ...(loadout ?? {}) };
    if (pickedCape === null) delete next.cape;
    else next.cape = pickedCape;
    if (pickedAcc.length === 0) delete next.accessories;
    else next.accessories = pickedAcc;
    return next;
  }, [loadout, pickedCape, pickedAcc]);

  const applyLook = useCallback(async () => {
    setCapeNote(null);
    try {
      const saved = await api.setLoadout(pickedLook);
      setLoadout(saved);
      setPickedCape(equippedCape(saved));
      setPickedAcc(equippedAccessories(saved));
    } catch (e) {
      setCapeNote(String(e));
    }
  }, [pickedLook]);

  const cancelLook = useCallback(() => {
    setPickedCape(wornCape);
    setPickedAcc(wornAcc);
  }, [wornCape, wornAcc]);

  const importSkin = useCallback(async () => {
    setNote(null);
    try {
      const added = await api.importSkin();
      if (added) {
        await load();
        setPicked(added.name);
      }
    } catch (e) {
      setNote(String(e));
    }
  }, [load]);

  return (
    <div className="page">
      <div className="page__head">
        <h1 className="page__title">Cosmetics</h1>
        <PxButton family="soft" height="md" onClick={() => void importSkin()}>
          <TT size={20} tone="accent">
            ADD SKIN
          </TT>
        </PxButton>
      </div>

      {/* the page window: navbar + translucent pane */}
      <div className="win">
        <div className="win__bar">
          <NavCell label="SKINS" active={tab === 'SKINS'} onClick={() => setTab('SKINS')} />
          <NavCell label="CAPES" active={tab === 'CAPES'} onClick={() => setTab('CAPES')} />
          <NavCell label="ACCESSORIES" active={tab === 'ACCESSORIES'} onClick={() => setTab('ACCESSORIES')} />
          <NavCell label="OUTFITS" active={tab === 'OUTFITS'} onClick={() => setTab('OUTFITS')} />
          <NavCell label="WARDROBE" active={tab === 'WARDROBE'} onClick={() => setTab('WARDROBE')} />
          <div className="win__fill" />
          <NavLabel keep label={current ? current.name : 'No skin selected'} />
        </div>

        <div className="win__body">
          {tab === 'WARDROBE' ? (
            <CatalogWardrobe
              skin={current ? data[current.name] : null}
              model={modelOf(current ?? undefined)}
              pose={pose}
              loadout={loadout}
              loadoutNote={capeNote}
              onSaved={setLoadout}
            />
          ) : tab !== 'SKINS' ? (
            <div className="wardrobe">
              {/* the viewer column: the account's skin wearing the picked look */}
              <PxBox family="panel" className="viewer">
                <div className="viewer__stage">
                  <PlayerRender
                    skin={current ? data[current.name] : null}
                    model={modelOf(current ?? undefined) ?? 'auto'}
                    cape={pickedCape === null ? null : capeData[pickedCape]?.cape}
                    capeFrameMs={pickedCape === null ? 100 : (capes.find((c) => c.id === pickedCape)?.frameMs ?? 100)}
                    ears={pickedCape === null ? null : capeData[pickedCape]?.ears}
                    accessories={previewAccessories}
                    pose={pose}
                    zoom={0.62}
                    backEquipment={elytra ? 'elytra' : 'cape'}
                    interactive
                    className="viewer__canvas"
                  />
                </div>

                <div className="viewer__actions">
                  <PxButton family="grey" height="fill" disabled={!lookDirty} onClick={cancelLook}>
                    <TT size={16}>CANCEL</TT>
                  </PxButton>
                  <PxButton
                    family="install"
                    height="fill"
                    disabled={!lookDirty}
                    title="Worn in-game by every Fabric instance through the bundled client mod"
                    onClick={() => void applyLook()}
                  >
                    <TT size={16}>APPLY LOOK</TT>
                  </PxButton>
                </div>
              </PxBox>

              <div className="win win--inner wardrobe__gallery">
                <div className="win__bar">
                  <NavCell
                    label={pose}
                    onClick={() => onPose(POSES[(POSES.indexOf(pose) + 1) % POSES.length])}
                  />
                  <NavCell label="ELYTRA" active={elytra} onClick={() => setElytra((v) => !v)} />
                  {tab === 'CAPES' && (
                    <NavCell
                      label={capeSource}
                      onClick={() => {
                        setCapeNote(null);
                        setCapeSource((s) => (s === 'DUSK' ? 'MINECRAFT' : 'DUSK'));
                      }}
                    />
                  )}
                  <div className="win__fill" />
                  <NavLabel
                    label={
                      tab === 'CAPES' && capeSource === 'MINECRAFT'
                        ? `${mcCapes?.length ?? 0} MINECRAFT CAPE${mcCapes?.length === 1 ? '' : 'S'}`
                        : tab === 'CAPES'
                        ? `${capes.length} CAPE${capes.length === 1 ? '' : 'S'}`
                        : tab === 'OUTFITS'
                        ? 'SAVED LOOKS'
                        : `${accessories.length} ACCESSOR${accessories.length === 1 ? 'Y' : 'IES'}`
                    }
                  />
                </div>

                <div className="win__body">
                  {tab === 'OUTFITS' ? (
                    <Outfits
                      capes={capes}
                      accessories={accessories}
                      look={pickedLook}
                      onWear={(o) => {
                        // only what's still owned goes on the viewer
                        const cape = equippedCape(o.loadout);
                        setPickedCape(cape !== null && capes.some((c) => c.id === cape) ? cape : null);
                        setPickedAcc(equippedAccessories(o.loadout).filter((id) => accessories.some((a) => a.id === id)));
                      }}
                    />
                  ) : tab === 'CAPES' && capeSource === 'MINECRAFT' ? (
                    <div className="skin-grid scroll">
                      {/* applied on click: Mojang has no "draft", and it needs no relog */}
                      <PxBox
                        family={mcWorn === null ? 'green' : 'panel'}
                        className="skin-tile"
                        onClick={() => void wearMcCape(null)}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => e.key === 'Enter' && void wearMcCape(null)}
                      >
                        <div className="skin-tile__stage">
                          <span className="skin-tile__none" />
                        </div>
                        <span className="skin-tile__name">
                          <TT size={16} tone={mcWorn === null ? 'green' : 'dim'}>
                            NONE
                          </TT>
                        </span>
                      </PxBox>
                      {(mcCapes ?? []).map((c) => (
                        <PxBox
                          key={c.id}
                          family={c.active ? 'green' : 'panel'}
                          className="skin-tile"
                          onClick={() => void wearMcCape(c.id)}
                          role="button"
                          tabIndex={0}
                          onKeyDown={(e) => e.key === 'Enter' && void wearMcCape(c.id)}
                        >
                          <div className="skin-tile__stage">
                            <CapeSnapshot
                              cape={c.texture}
                              skin={current ? data[current.name] : null}
                              model={modelOf(current ?? undefined) ?? 'auto'}
                              elytra={elytra}
                            />
                          </div>
                          <span className="skin-tile__name">
                            <TT size={16} tone={c.active ? 'green' : 'dim'} keep>
                              {c.name}
                            </TT>
                          </span>
                        </PxBox>
                      ))}
                      <span className="meta wardrobe__note" style={{ gridColumn: '1 / -1' }}>
                        {mcCapes === null
                          ? 'Loading your Minecraft capes…'
                          : mcCapes.length === 0
                          ? 'This account has no Minecraft capes.'
                          : 'Changes apply right away. Others see them after they rejoin. A worn Dusk cape shows over this one for Dusk players.'}
                      </span>
                    </div>
                  ) : tab === 'CAPES' ? (
                    <div className="skin-grid scroll">
                      <PxBox
                        /* "none" is a real choice: the green ring when nothing is worn */
                        family={pickedCape === null ? 'accent' : wornCape === null ? 'green' : 'panel'}
                        className="skin-tile"
                        onClick={() => setPickedCape(null)}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => e.key === 'Enter' && setPickedCape(null)}
                      >
                        <div className="skin-tile__stage">
                          <span className="skin-tile__none" />
                        </div>
                        <span className="skin-tile__name">
                          <TT size={16} tone={wornCape === null ? 'green' : 'dim'}>
                            NONE
                          </TT>
                        </span>
                      </PxBox>

                      {capes.map((c) => (
                        <PxBox
                          key={c.id}
                          family={pickedCape === c.id ? 'accent' : wornCape === c.id ? 'green' : 'panel'}
                          className="skin-tile"
                          onClick={() => setPickedCape(c.id)}
                          role="button"
                          tabIndex={0}
                          onKeyDown={(e) => e.key === 'Enter' && setPickedCape(c.id)}
                          title={[c.glint && 'glint', c.ears && 'ears', c.upsideDown && 'upside down']
                            .filter(Boolean)
                            .join(' · ')}
                        >
                          <div className="skin-tile__stage">
                            <CapeSnapshot
                              cape={capeData[c.id]?.cape}
                              ears={capeData[c.id]?.ears}
                              frameMs={c.frameMs}
                              skin={current ? data[current.name] : null}
                              model={modelOf(current ?? undefined) ?? 'auto'}
                              elytra={elytra}
                            />
                          </div>
                          <span className="skin-tile__name">
                            <TT size={16} tone={wornCape === c.id ? 'green' : 'dim'} keep>
                              {c.name}
                            </TT>
                          </span>
                        </PxBox>
                      ))}
                      <GetMoreTile onClick={onStore} />
                    </div>
                  ) : (
                    <div className="skin-grid scroll">
                      {/* accessories stack: every tile is a toggle */}
                      {accessories.map((a) => {
                        const on = pickedAcc.includes(a.id);
                        const worn = wornAcc.includes(a.id);
                        return (
                          <PxBox
                            key={a.id}
                            family={on ? 'accent' : worn ? 'green' : 'panel'}
                            className="skin-tile"
                            onClick={() => toggleAccessory(a.id)}
                            role="checkbox"
                            aria-checked={on}
                            tabIndex={0}
                            onKeyDown={(e) => e.key === 'Enter' && toggleAccessory(a.id)}
                            title={`${a.attachment.replace('_', ' ')}${a.source ? ` · ${a.source}` : ''}`}
                          >
                            <div className="skin-tile__stage">
                              <AccessorySwatch src={accData[a.id]?.texture} model={accData[a.id]?.model} entry={a} />
                            </div>
                            <span className="skin-tile__name">
                              <TT size={16} tone={worn ? 'green' : 'dim'} keep>
                                {a.name}
                              </TT>
                            </span>
                          </PxBox>
                        );
                      })}
                      <GetMoreTile onClick={onStore} />
                    </div>
                  )}

                  {capeNote && <span className="meta wardrobe__note">{capeNote}</span>}
                </div>
              </div>
            </div>
          ) : (
            <div className="wardrobe">
              {/* the viewer column */}
              <PxBox family="panel" className="viewer">
                <div className="viewer__stage">
                  <PlayerRender
                    skin={picked ? data[picked] : null}
                    model={pickedModel}
                    pose={pose}
                    zoom={0.62}
                    interactive
                    className="viewer__canvas"
                  />
                </div>

                <div className="viewer__actions">
                  <PxButton
                    family="grey"
                    height="fill"
                    disabled={!picked || picked === current?.name}
                    onClick={() => setPicked(current?.name ?? null)}
                  >
                    <TT size={16}>CANCEL</TT>
                  </PxButton>
                  <PxButton
                    family="install"
                    height="fill"
                    disabled={!picked || applied}
                    title={
                      applied
                        ? 'This skin is already applied'
                        : picked === current?.name
                        ? `Apply again with ${pickedModel} arms`
                        : account?.authenticated
                        ? 'Apply to your Minecraft account'
                        : account?.offline
                        ? 'Apply on Dusk: other Dusk players see it on you'
                        : 'Stores the choice locally; applying to the account needs a Microsoft sign-in'
                    }
                    onClick={async () => {
                      if (!picked) return;
                      setNote(null);
                      try {
                        // marked applied only once the upload took
                        if (account?.authenticated || account?.offline) await api.uploadSkin(picked, pickedModel);
                        await api.selectSkin(picked);
                        await load();
                        await onSkinChange();
                      } catch (e) {
                        setNote(String(e));
                      }
                    }}
                  >
                    <TT size={16}>{applied ? 'APPLIED' : 'APPLY'}</TT>
                  </PxButton>
                </div>
              </PxBox>

              {/* the gallery: a window of its own inside this one */}
              <div className="win win--inner wardrobe__gallery">
                <div className="win__bar">
                  <NavCell
                    label={pose}
                    onClick={() => onPose(POSES[(POSES.indexOf(pose) + 1) % POSES.length])}
                  />
                  {pickedSkin && (
                    <NavCell
                      label={`${pickedModel === 'slim' ? 'SLIM' : 'CLASSIC'} ARMS`}
                      title={`${pickedSkin.model ? 'Picked' : 'Read off the skin'}: the model sent with it. Switch if the arms look wrong.`}
                      onClick={() => void flipArms()}
                    />
                  )}
                  {pickedSkin && isTauri && (
                    <>
                      <NavCell
                        label="RENAME"
                        title="The name it's listed under here"
                        onClick={() => setRenaming({ skin: pickedSkin.name, name: pickedSkin.name })}
                      />
                      <NavCell
                        label="DELETE"
                        title="Take it out of the wardrobe (an applied skin stays on the account)"
                        onClick={() => setTrashing(pickedSkin.name)}
                      />
                    </>
                  )}
                  {isTauri && (account?.authenticated || account?.offline) && (
                    <NavCell
                      label="DEFAULT SKIN"
                      title="Take the custom skin off the account: it wears a default one until you apply a skin again"
                      onClick={() => void resetSkin()}
                    />
                  )}
                  <div className="win__fill" />
                  <NavLabel label={`${skins.length} SKIN${skins.length === 1 ? '' : 'S'}`} />
                </div>

                <div className="win__body">
                  <div className="skin-grid scroll">
                    <PxButton
                      family="grey"
                      height="fill"
                      className="skin-tile"
                      onClick={() => void importSkin()}
                    >
                      <span className="skin-tile__stage">
                        <span className="skin-tile__plus" />
                      </span>
                      <span className="skin-tile__name">
                        <TT size={16} tone="dim">
                          ADD SKIN
                        </TT>
                      </span>
                    </PxButton>

                    {skins.map((s) => (
                      <PxBox
                        key={s.name}
                        /* the skin on the account wears the green ring; the
                           one being previewed, the accent */
                        family={picked === s.name ? 'accent' : s.selected ? 'green' : 'panel'}
                        className="skin-tile"
                        onClick={() => setPicked(s.name)}
                        role="button"
                        tabIndex={0}
                        onKeyDown={(e) => e.key === 'Enter' && setPicked(s.name)}
                      >
                        <div className="skin-tile__stage">
                          <SkinSnapshot skin={data[s.name]} model={modelOf(s) ?? 'auto'} />
                        </div>
                        <span className="skin-tile__name">
                          <TT size={16} tone={s.selected ? 'green' : 'dim'} keep>
                            {s.name}
                          </TT>
                        </span>
                      </PxBox>
                    ))}
                  </div>

                  {(note || !account?.authenticated) && (
                    <span className="meta wardrobe__note">
                      {note ??
                        (account?.offline
                          ? 'Cracked account: your skin is kept on Dusk, so Dusk players see it on you in singleplayer, LAN and offline-mode servers.'
                          : isTauri
                          ? 'Sign in with Microsoft to apply a skin to your account — the wardrobe still stores it locally.'
                          : 'Browser preview: skins live in the desktop app.')}
                    </span>
                  )}
                </div>
              </div>
            </div>
          )}
        </div>
      </div>
      {renaming && (
        <div className="modal-scrim" onClick={() => setRenaming(null)}>
          <PxBox family="red" className="px--window modal" onClick={(e) => e.stopPropagation()}>
            <form
              className="worlds__form"
              onSubmit={(e) => {
                e.preventDefault();
                if (!nameProblem(renaming.name)) void renameSkin(renaming.skin, renaming.name);
              }}
            >
              <TT size={22}>RENAME SKIN</TT>
              <span className="meta">{nameProblem(renaming.name) ?? 'The name it’s listed under in the wardrobe.'}</span>
              <div className="modal__row">
                <span className="modal__label">
                  <TT size={16} tone="sub">
                    NAME
                  </TT>
                </span>
                <PxBox family="panel" height="md">
                  <input
                    className="input"
                    value={renaming.name}
                    maxLength={48}
                    autoFocus
                    spellCheck={false}
                    onFocus={(e) => e.currentTarget.select()}
                    onChange={(e) => setRenaming({ ...renaming, name: e.target.value })}
                  />
                </PxBox>
              </div>
              <div className="modal__row modal__row--tall">
                <PxButton family="grey" height="md" type="button" onClick={() => setRenaming(null)}>
                  <TT size={20}>CANCEL</TT>
                </PxButton>
                <PxButton family="accent" height="md" type="submit" disabled={!!nameProblem(renaming.name)}>
                  <TT size={20} tone="accent">
                    RENAME
                  </TT>
                </PxButton>
              </div>
            </form>
          </PxBox>
        </div>
      )}
      {trashing && (
        <div className="modal-scrim" onClick={() => setTrashing(null)}>
          <PxBox family="red" className="px--window modal" onClick={(e) => e.stopPropagation()}>
            <TT size={22} tone="red">
              DELETE SKIN?
            </TT>
            <span className="meta">
              “{trashing}” moves to the trash.
              {trashing === current?.name ? ' It stays on your account until you apply another.' : ''}
            </span>
            <div className="modal__row modal__row--tall">
              <PxButton family="grey" height="md" onClick={() => setTrashing(null)}>
                <TT size={20}>CANCEL</TT>
              </PxButton>
              <PxButton family="red" height="md" onClick={() => void deleteSkin(trashing)}>
                <TT size={20} tone="red">
                  DELETE
                </TT>
              </PxButton>
            </div>
          </PxBox>
        </div>
      )}
    </div>
  );
}

/** the last tile of a wardrobe grid: the way to the store */
function GetMoreTile({ onClick }: { onClick: () => void }) {
  return (
    <PxButton family="grey" height="fill" className="skin-tile" onClick={onClick} title="Open the store">
      <span className="skin-tile__stage">
        <span className="skin-tile__plus" />
      </span>
      <span className="skin-tile__name">
        <TT size={16} tone="dim">
          GET MORE
        </TT>
      </span>
    </PxButton>
  );
}

/* ── WARDROBE: the Essential-format catalog Dusk+ wears ─────────────────
   What is worn lives in `loadout.models`, the way Dusk+ writes it
   (LocalCatalogFiles.toLoadout): SLOT → ITEM_KEY, and the look as
   `variant:ITEM_KEY` → its label. Entries this view doesn't know (marker
   slots, items another instance has) are kept as they are. */

type Models = Record<string, unknown>;

const SLOT_NAMES: Record<string, string> = {
  accessory: 'Accessories', cape: 'Capes', effect: 'Effects', full_body: 'Full body', hat: 'Hats',
  head: 'Hair', pet: 'Pets', top: 'Tops',
};
const slotName = (slot: string) => SLOT_NAMES[slot] ?? slot.charAt(0).toUpperCase() + slot.slice(1).replace(/_/g, ' ');
/** a look folder's label, as Dusk+ shows and stores it ("dark_blue" → "Dark blue") */
const lookLabel = (folder: string) => {
  const t = folder.replace(/_/g, ' ').trim();
  return t.charAt(0).toUpperCase() + t.slice(1);
};
const modelsOf = (l: Loadout | null): Models =>
  l?.models && typeof l.models === 'object' && !Array.isArray(l.models) ? { ...(l.models as Models) } : {};
/** the entry in `models` matching `name`, whatever its case */
const keyIn = (m: Models, name: string) => Object.keys(m).find((k) => k.toUpperCase() === name.toUpperCase());
/** take off whatever `slot` wears, with its look */
function dropSlot(m: Models, slot: string) {
  const k = keyIn(m, slot);
  if (!k) return;
  const v = m[k];
  delete m[k];
  const look = typeof v === 'string' ? keyIn(m, `variant:${v}`) : undefined;
  if (look) delete m[look];
}

function CatalogWardrobe({
  skin,
  model,
  pose,
  loadout,
  loadoutNote,
  onSaved,
}: {
  skin: string | null;
  model: SkinModel | undefined;
  pose: Pose;
  loadout: Loadout | null;
  loadoutNote: string | null;
  onSaved: (l: Loadout) => void;
}) {
  const [catalog, setCatalog] = useState<ModelCatalog | null>(null);
  const [note, setNote] = useState<string | null>(null);
  const [query, setQuery] = useState('');
  const [slot, setSlot] = useState<string | null>(null);
  const [onlyWorn, setOnlyWorn] = useState(false);
  const [hover, setHover] = useState<CatalogItem | null>(null);
  const [selected, setSelected] = useState<CatalogItem | null>(null);
  const [views, setViews] = useState<Record<string, CatalogView>>({});
  const loading = useRef(new Set<string>());
  const slim = model === 'slim';

  useEffect(() => {
    api.listCatalog().then(setCatalog, (e) => {
      setCatalog({ instance: null, items: [] });
      setNote(String(e));
    });
  }, []);

  // what is worn: the saved models, plus edits not yet saved
  const [models, setModels] = useState<Models>(() => modelsOf(loadout));
  const [dirty, setDirty] = useState(false);
  const loadoutRef = useRef(loadout);
  loadoutRef.current = loadout;
  const seq = useRef(0);
  useEffect(() => {
    if (!dirty) setModels(modelsOf(loadout));
  }, [loadout, dirty]);
  // saved half a second after the last change, through the same path as the
  // other tabs (the service first, then cosmetics.json)
  useEffect(() => {
    if (!dirty) return;
    const mine = seq.current;
    const t = window.setTimeout(() => {
      api.setLoadout({ ...(loadoutRef.current ?? {}), models }).then(
        (saved) => {
          onSaved(saved);
          if (seq.current === mine) setDirty(false);
        },
        (e) => {
          if (seq.current !== mine) return;
          setNote(String(e));
          setDirty(false);
          setModels(modelsOf(loadoutRef.current));
        },
      );
    }, 500);
    return () => window.clearTimeout(t);
  }, [models, dirty, onSaved]);

  const items = catalog?.items ?? [];
  /** worn catalog items with the look each wears (null: the item's only texture) */
  const worn = useMemo(
    () =>
      items.flatMap((it) => {
        const k = keyIn(models, it.slot);
        if (!k || String(models[k]).toUpperCase() !== it.key.toUpperCase()) return [];
        const lk = keyIn(models, `variant:${it.key}`);
        const label = lk ? String(models[lk]) : null;
        const variant = it.variants.find((v) => lookLabel(v) === label) ?? it.variants[0] ?? null;
        return [{ item: it, variant }];
      }),
    [items, models],
  );
  const wornLook = (it: CatalogItem) => worn.find((w) => w.item === it);

  const commit = (next: Models) => {
    // saving without the rest of the loadout would wipe the cape and accessories
    if (!loadout) return setNote('Your loadout hasn’t loaded, so nothing can be saved yet.');
    setNote(null);
    seq.current++;
    setModels(next);
    setDirty(true);
  };
  const wear = (it: CatalogItem, variant: string | null) => {
    const next = { ...models };
    const slotKey = it.slot.toUpperCase();
    dropSlot(next, slotKey);
    // what can't be worn together comes off, either way round
    it.exclusive.forEach((s) => dropSlot(next, s));
    worn.forEach((w) => w.item.exclusive.some((s) => s.toUpperCase() === slotKey) && dropSlot(next, w.item.slot));
    next[slotKey] = it.key.toUpperCase();
    if (variant) next[`variant:${it.key.toUpperCase()}`] = lookLabel(variant);
    commit(next);
  };
  const takeOff = (it: CatalogItem) => {
    const next = { ...models };
    dropSlot(next, it.slot);
    commit(next);
  };
  const click = (it: CatalogItem) => {
    setSelected(it);
    if (wornLook(it)) takeOff(it);
    else wear(it, it.variants[0] ?? null);
  };

  // the viewer: everything worn, with the hovered item tried on in its slot
  const trying = hover && !wornLook(hover) ? { item: hover, variant: hover.variants[0] ?? null } : null;
  const shown = (trying ? [...worn.filter((w) => w.item.slot !== trying.item.slot), trying] : worn).filter(
    (w) => w.item.slot !== 'effect', // particles only: a tile, no model
  );
  const viewKey = (it: CatalogItem, v: string | null) => `${it.slot}/${it.key}/${v ?? ''}/${slim && it.alex}`;
  useEffect(() => {
    for (const { item, variant } of shown) {
      const k = viewKey(item, variant);
      if (loading.current.has(k)) continue;
      loading.current.add(k);
      Promise.all([
        api.readCatalogGeometry(item.slot, item.key, slim && item.alex),
        api.readCatalogTexture(item.slot, item.key, variant),
      ]).then(
        ([geometry, texture]) => setViews((cur) => ({ ...cur, [k]: { key: item.key, geometry, texture } })),
        (e) => console.error('catalog item read failed', e),
      );
    }
  });
  const catalogViews = useMemo(
    () => shown.flatMap((w) => views[viewKey(w.item, w.variant)] ?? []),
    // eslint-disable-next-line react-hooks/exhaustive-deps
    [shown.map((w) => viewKey(w.item, w.variant)).join('|'), views],
  );

  const counts = useMemo(() => {
    const c: Record<string, number> = {};
    items.forEach((it) => (c[it.slot] = (c[it.slot] ?? 0) + 1));
    return c;
  }, [items]);
  // the in-game rail: Head, Body, Back and extras, then anything the catalog adds
  const groups = useMemo(() => {
    const known = new Set(RAIL.flatMap((g) => g.slots.map(([s]) => s)));
    const extra = Object.keys(counts).filter((s) => !known.has(s) && s !== 'icon');
    return [...RAIL, { title: 'Other', slots: extra.map((s) => [s, slotName(s)] as [string, string]) }]
      .map((g) => ({ ...g, slots: g.slots.filter(([s]) => counts[s]) }))
      .filter((g) => g.slots.length);
  }, [counts]);
  const labels = useMemo(() => Object.fromEntries(groups.flatMap((g) => g.slots)), [groups]);
  const open = slot && counts[slot] ? slot : groups[0]?.slots[0]?.[0] ?? null;
  const wornIn = (s: string) => worn.find((w) => w.item.slot === s);
  const openWorn = open ? wornIn(open) : undefined;
  const openLabel = open ? labels[open] ?? slotName(open) : '';
  const q = query.trim().toLowerCase();
  const visible = items.filter(
    (it) =>
      it.slot === open &&
      (!onlyWorn || wornLook(it)) &&
      (!q || it.name.toLowerCase().includes(q) || it.key.includes(q)),
  );
  const selLook = selected ? wornLook(selected) : undefined;

  return (
    <div className="cw">
      {/* left: what is equipped, slot by slot, as the in-game rail */}
      <PxBox family="panel" className="cw__rail">
        <div className="cw__rail-head">
          <TT size={20}>Equipped</TT>
        </div>
        <div className="cw__rail-list scroll">
          {groups.map((g) => (
            <div key={g.title} className="cw__group">
              <span className="cw__group-title">{g.title}</span>
              {g.slots.map(([s, label]) => {
                const w = wornIn(s);
                return (
                  <button
                    key={s}
                    className={`cw__slot${open === s ? ' is-active' : ''}`}
                    onClick={() => {
                      setSlot(s);
                      setQuery('');
                    }}
                  >
                    <span className="cw__slot-art">
                      {w ? <ItemThumb item={w.item} variant={w.variant} /> : <span className="cw__plus">+</span>}
                    </span>
                    <span className="cw__slot-text">
                      <span className="cw__slot-name">{label}</span>
                      <span className={`cw__slot-worn${w ? ' is-on' : ''}`}>{w ? w.item.name : 'Empty'}</span>
                    </span>
                  </button>
                );
              })}
            </div>
          ))}
          {catalog && items.length === 0 && (
            <span className="meta">
              No instance has the catalog yet. Start an instance with Dusk+ once and it is downloaded there.
            </span>
          )}
        </div>
      </PxBox>

      {/* centre: you, wearing it all */}
      <div className="cw__stage">
        <PlayerRender
          skin={skin}
          model={model ?? 'auto'}
          catalog={catalogViews}
          pose={pose}
          zoom={0.72}
          interactive
          className="viewer__canvas"
        />
      </div>

      {/* right: the open slot's drawer */}
      {open && (
        <PxBox family="panel" className="cw__drawer">
          <div className="cw__drawer-head">
            <TT size={20} keep>
              {openLabel}
            </TT>
            <div className="cw__drawer-worn">
              <span className="meta">{openWorn ? openWorn.item.name : 'Nothing equipped'}</span>
              {openWorn && (
                <button className="browse__chip catalog__chip" onClick={() => takeOff(openWorn.item)}>
                  Take off
                </button>
              )}
            </div>
          </div>
          <PxBox family="panel" height="md" className="search cw__search">
            <PixelGlyph glyph="search" size={22} color="var(--text-3)" />
            <input
              className="input"
              placeholder={`Search ${openLabel.toLowerCase()}`}
              value={query}
              onChange={(e) => setQuery(e.target.value)}
            />
          </PxBox>
          <div className="cw__seg" role="tablist">
            {(['All', 'Equipped'] as const).map((f) => (
              <button
                key={f}
                role="tab"
                aria-selected={onlyWorn === (f === 'Equipped')}
                className={`cw__seg-btn${onlyWorn === (f === 'Equipped') ? ' is-active' : ''}`}
                onClick={() => setOnlyWorn(f === 'Equipped')}
              >
                {f}
              </button>
            ))}
          </div>

          <div className="cw__grid scroll">
            {visible.map((it) => {
              const look = wornLook(it);
              return (
                <button
                  key={`${it.slot}/${it.key}`}
                  className={`cw__tile${look ? ' is-on' : ''}${selected === it ? ' is-sel' : ''}`}
                  aria-pressed={!!look}
                  title={`${it.name} · ${it.tier.toLowerCase()}${look ? ' · click to take off' : ''}`}
                  onClick={() => click(it)}
                  onMouseEnter={() => setHover(it)}
                  onMouseLeave={() => setHover((h) => (h === it ? null : h))}
                >
                  <span className="cw__tile-art">
                    <ItemThumb item={it} variant={look?.variant ?? it.variants[0] ?? null} />
                  </span>
                  <span className="cw__tile-name">{it.name}</span>
                </button>
              );
            })}
            {visible.length === 0 && (
              <span className="meta cw__empty">{onlyWorn ? 'Nothing equipped here.' : 'No matches.'}</span>
            )}
          </div>

          {selected && selected.slot === open && selected.variants.length > 1 && (
            <div className="catalog__chips catalog__looks">
              <span className="meta">{selected.name}:</span>
              {selected.variants.map((v) => (
                <button
                  key={v}
                  className={`browse__chip catalog__chip${selLook?.variant === v ? ' is-active' : ''}`}
                  onClick={() => wear(selected, v)}
                >
                  {lookLabel(v)}
                </button>
              ))}
            </div>
          )}
          {(note ?? (loadout ? null : loadoutNote)) && <span className="meta">{note ?? loadoutNote}</span>}
        </PxBox>
      )}
    </div>
  );
}

/* the in-game rail's groups (RackSlot), by catalog folder */
const RAIL: { title: string; slots: [string, string][] }[] = [
  { title: 'Head', slots: [['hat', 'Hats'], ['head', 'Hair and heads'], ['ears', 'Ears and horns'], ['face', 'Face']] },
  {
    title: 'Body',
    slots: [['accessory', 'Accessories'], ['top', 'Tops'], ['arms', 'Arms'], ['pants', 'Legs'], ['shoes', 'Shoes'], ['full_body', 'Full body']],
  },
  {
    title: 'Back and extras',
    slots: [['back', 'Back'], ['shoulders', 'Shoulders'], ['wings', 'Wings'], ['cape', 'Capes'], ['pet', 'Pets'], ['effect', 'Effects']],
  },
];

/** a catalog item drawn on its own (the in-game tile art); initials until it lands or if it can't be drawn */
function ItemThumb({ item, variant }: { item: CatalogItem; variant: string | null }) {
  const [png, setPng] = useState<string | null>(null);
  useEffect(() => {
    let cancelled = false;
    setPng(null);
    Promise.all([api.readCatalogGeometry(item.slot, item.key, false), api.readCatalogTexture(item.slot, item.key, variant)])
      .then(([geometry, texture]) => snapshotItem(item.slot, { key: item.key, geometry, texture }))
      .then((url) => !cancelled && setPng(url))
      .catch((e) => console.warn('item still failed', item.key, e));
    return () => {
      cancelled = true;
    };
  }, [item.slot, item.key, variant]);
  if (png) return <img className="cw__thumb" src={png} alt="" draggable={false} />;
  return (
    <span className="cw__glyph">
      {item.name
        .split(/\s+/)
        .slice(0, 2)
        .map((w) => w.charAt(0))
        .join('')}
    </span>
  );
}
