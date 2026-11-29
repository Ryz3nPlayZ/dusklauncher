# Optimization research — November 2026

Research only; nothing here is shipped yet. It compares Dusk Essentials
(`DUSK_ESSENTIALS` in `launcher/src-tauri/src/mods.rs`) with Fabulously
Optimized 15.0.0-beta.4 for 26.3 (2026-11-14) and the top Modrinth
optimization mods, newest versions first.

## Already level with Fabulously Optimized

Both ship Sodium (0.9.2 on 26.3), Sodium Extra, Reese's Sodium Options, Iris,
Lithium, FerriteCore, ImmediatelyFast, EntityCulling, MoreCulling, ModernFix
and Language Reload. Dusk also has BadOptimizations, Krypton, Particle Core,
OBE, ScalableLux, Quick Pack, Async Logger and Fast Server Pings, which FO
doesn't. Dynamic FPS is FO's, but DuskClient has its own module, so it stays out.

## Worth adding

All four are client-only, small and don't touch rendering.

| Mod | Licence | Versions | What it does |
| --- | --- | --- | --- |
| RRLS | OSL-3.0 | all 9 modern | Loads resource packs in the background instead of a blocking screen. In FO. |
| FastQuit | MIT | all 9 modern | Returns to the title screen while the world saves in the background. In FO. |
| Debugify | LGPL-3.0 | all but 26.1 | Fixes vanilla bugs (some cost frames or cause stutters). In FO. |
| Better Block Entities | LGPL-3.0 | not 1.21.4 / 1.21.5 | Draws chests, signs and beds as baked models. In FO. Overlaps OBE, so ship one, not both, after a frame-time check. |

## Not worth adding

- **C2ME**: only helps worlds you host or new chunks. Leave it as the
  optional Store tier MODPACK.md already describes.
- **Async Particles**: Particle Core already covers particles.
- **Cull Leaves**: MoreCulling already culls leaves.
- **Nvidium**: NVIDIA only, so no Macs.
- **Distant Horizons**: a feature, not an optimization.
- **gputape**: GPL, and new.

## The black box (reported 2026-11-24)

Polydium, Gnetum and Ixeris were dropped while chasing it, and we still
don't know which one caused it. Notes for bringing them back one at a time:

- **Ixeris**: FO 15 ships it on 26.3, so it isn't broken there by itself. Its
  open tab-out crash on hybrid-GPU laptops is
  [Sodium #3226](https://github.com/CaffeineMC/sodium/issues/3226). It also
  replaces the frame limiter, so it needs checking with Low Input Lag's GL fence.
- **Polydium**: a VulkanMod backport that needs Sodium ≥ 0.8.12 on 1.21.11
  ([v1.4.6](https://modrinth.com/mod/polydium/version/v1.4.6)). It's the most
  invasive of the three, so it's the first suspect.
- **Gnetum**: caches the HUD into a framebuffer and caches DuskClient's HUD
  element too. If it draws a stale frame, a black HUD area would match the report.
- **Sodium alone** can black-screen on 26.2
  ([Sodium #3967](https://github.com/CaffeineMC/sodium/issues/3967)). The
  reported workaround is `mixin.workarounds=false` in
  `sodium-mixin.properties`. Rule this out before blaming the three above.

Suggested order, tested in game by the user: Essentials + DuskClient on 26.3,
then add Ixeris, then Gnetum, then Polydium, one per run.

## Doc drift

The uncommitted paragraph in `docs/PERFORMANCE.md` ("Since November 2026…")
still says Polydium, Gnetum, Ixeris and Slipstream are shipped. `mods.rs`
keeps the first three off, and `DUSK_ESSENTIALS_MAC` is empty, so Slipstream
is off too. Its "Worth considering next" also lists ModernFix, which already
ships. Whoever owns that edit should fix it. I didn't touch it because it
isn't my change.

Sources: [FO 15.0.0-beta.4](https://modrinth.com/modpack/fabulously-optimized),
[Modrinth optimization mods](https://modrinth.com/mods?f=categories%3Aoptimization),
the Modrinth API for licences and versions,
[Sodium #3754](https://github.com/CaffeineMC/sodium/issues/3754),
[Prism #5727](https://github.com/PrismLauncher/PrismLauncher/issues/5727).
