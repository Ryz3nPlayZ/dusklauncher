# OneClient parity: goal, progress, and the 1.8.9 phase

Written 2026-11-26 as a handoff, so a fresh session can pick this up without the conversation it came from. `docs/DUSK-PLUS-PLAN.md` has the full phase plan and per-item notes. This doc is the overview and the brief for the next phase.

## The goal

Dusk should match Polyfrost's **OneClient** feature for feature: its menus, lobby, social screens, settings UI and its performance, all on Dusk's own stack.

Rules that hold throughout:

- **No Polyfrost servers.** Every server-backed feature runs on Dusk's server (`server/`, Rust axum + rusqlite, live at `https://dusk.129-213-43-152.sslip.io`, deployed with `bash server/deploy.sh`), or stays off.
- **No global chat and no Discord account linking.**
- **World hosting goes through e4mc**, which the launcher adds to Dusk+ launches.
- **Licences:**
  - We fork only what allows it: PolyPlus is GPL-3.0, OneConfig is LGPL-3.0. Credit anything ported in `duskplus/NOTICE` or the module's NOTICE.
  - Mods whose licence bars forking or bundling are fetched unchanged from Modrinth at launch, never shipped in our jars. That covers Polydium (PolyForm Shield) and Argentum (all rights reserved).
- **Never use Polyfrost's Epic credentials.** Epic voice was removed.
- **The cosmetics, emotes and capes rework belongs to the user.** Stay out of it.
- **The user does the in-game testing.** Don't run `runClientGameTest` or launch the game unless asked.
- **Standing instruction:** "dont ask me for permission. just code, test fix test ship. until we have someting polished and with basically feature parity".
- **"Ship" means the whole release:** tag, wait for CI, then `bash launcher/scripts/publish.sh vX`. The full flow is in [Release flow](#release-flow).

## How it's built

- **DuskClient** (`client-mod/`): Dusk's own Fabric mod, with HUD, modules, replays and chat, built for 1.21.x and 26.x.
- **Dusk+** (`duskplus/`): our GPL-3.0 fork of PolyPlus, which is OneClient's UI layer. It provides the title screen and lobby, the pause menu, the social screens, the OneConfig settings screen and the chat UI.
  - It depends on OneConfig, polycompose and Fabric Language Kotlin, all fetched from Modrinth.
  - `client/dusk/DuskBridge` routes its sign-in, friends, messages, blocks, privacy, parties and groups to Dusk's account system and server.
- **The launcher** (`launcher/src-tauri/src/duskplus.rs`) adds DuskClient, Dusk+, its libraries, e4mc and Polydium to every Fabric launch through `-Dfabric.addMods`.
  - The instance's `mods/` folder is never touched, so existing instances pick up new builds on the next launch.
  - Release CI builds `duskplus-<target>.jar` for 1.21.1, 1.21.4, 1.21.5, 1.21.8, 1.21.10, 1.21.11, 26.1, 26.2 and 26.3, and attaches them to the release. 1.21.3 has no OneConfig build, so it runs Dusk only.
- **Settings sync** (`launcher/src-tauri/src/client_settings.rs`): the HUD layout, module options and menu preferences in `config/duskclient*.json` follow the account across instances, versions and machines through `/v1/me/settings`.
  - It runs on Fabric launches only.
  - Each instance keeps its own `options.txt` and its own Dusk+/OneConfig settings. `carry.rs` copies `options.txt` between instances once, on request.

## Done so far (through v0.7.33)

| Release | What landed |
|---|---|
| v0.7.27 | The Dusk+ fork: Dusk's menus, lobby, settings and chat UI. The launcher delivers it (Phase 4). |
| v0.7.28 | One settings menu: DuskClient's modules are a "Dusk Client" page in the OneConfig screen (`DuskModules.kt`). The pause menu works with Dusk's leave confirm and replays. |
| v0.7.29 | Dusk Dark and Dusk Light themes (`DuskTheme.kt`) with the launcher's colours and font, plus graphite menu backgrounds. Polyfrost branding replaced. |
| v0.7.30 | Upstream PolyPlus 2.4.1 merged, minus its cosmetics and build-script hunks. Key bindings and toggle keys on the Dusk Client page, and a crosshair pixel-grid painter. |
| v0.7.31 | Linux: blur dropped, because WebKitGTK paints it on the CPU. |
| v0.7.32 | e4mc goes into Dusk+ launches, so a hosted world gets an address. Polydium is fetched from Modrinth when it fits: no other renderer, and Sodium at least 0.8.12. The UI style preview was fixed. |
| v0.7.33 | **Parties:** invites, the party room, the locator with Join and "Bring party here", and Play together on `/v1/party`, plus the launcher's Party tab (commit fe49996). **Group chats:** friends-only groups on `/v1/groups` and the Dusk+ Groups tab (commit 6247554, `server/src/groups.rs`, `duskplus/.../dusk/DuskGroups.kt`). |

**v0.7.33 status:** published 2026-11-26. The server side of parties and groups is deployed.

### Known open items on the modern versions

- **Nothing in parties or groups has been tried in game.** The user tests.
- **Party voice** is off (`Parties.VOICE = false`). Dusk has its own `/v1/voice`. Decide whether to wire it in or drop it.
- **Group chats v1 limit:** another member's edits and deletes reach a client only when it reloads the chat, because polling reads only newer ids.
- **`DuskSettingsScreen`** could be retired, with right shift pointed at the Dusk Client page. That change is in `DuskClient.java`, which has other sessions' uncommitted edits.
- **Phase 0 leftovers** in `DUSK-PLUS-PLAN.md`:
  - 0.3: the black square
  - 0.4: Slipstream on macOS
  - 0.5: duplicate chat-heads and held-item-info mods
  - 0.6: `dusk-essentials.mrpack` out of sync with the code
  - 0.10: confirm every instance launches
- **The player head render** in Dusk+ was reported broken and is not fixed.
- **Lobby clash:** another session is building `DuskLobbyScreen` (`client/lobby/`), which competes with the fork's lobby. Choose one before it lands.
- **Discord rich presence** is built but stays off until a Discord app ID exists.

## This phase: 1.8.9, new and fast, to match OneClient

### Why

OneClient's 1.8.9 reaches around 2000 FPS on the user's M5 Air. It doesn't run on Forge. It runs on **Ornithe**, which is Fabric for old versions, on Java 25, with a speed stack:

| Mod | Role | Licence | How we use it |
|---|---|---|---|
| Argentum (+ extras, Cera) | Rendering rewrite that bundles **Celeritas**, a Sodium-style renderer. Probably most of the gain. | All rights reserved | Fetch from Modrinth only |
| Polydium | Client optimizations | PolyForm Shield | Fetch from Modrinth only, never fork |
| Starlight (legacy) | Light engine rewrite | GPL-3.0 | Fetch, or fork if needed |
| Sarcio | Memory and bug fixes | LGPL-3.0 | Fetch, or fork if needed |
| Slipstream | Presents frames without the OpenGL swap | MIT | Fetch |

The user's OneClient install is at `~/Library/Application Support/Polyfrost/OneClient/clusters/1.8.9 Fabric`. Its `mods/` folder and logs are the reference setup. Its log shows the Apple GL-over-Metal driver ("2.1 Metal").

Dusk's 1.8.9 today is **Forge** (`client-mod-189/`):
- About 178 files on Forge 11.15.1.2318, built with essential loom 0.10, Java 8 and Jabel.
- About 53 of DuskClient's 121 modules ported so far.
- The launcher creates it in `launcher/src-tauri/src/hypixel.rs`, with OptiFine M5 downloaded against a pinned sha1.

None of the Ornithe speed mods, OneConfig 1.8.9 or Dusk+ 1.8.9 can load on Forge. So the Forge build is capped below OneClient, and it has no OneClient UI.

### Decision taken

Move Dusk 1.8.9 to Ornithe. This is Option A in `DUSK-PLUS-PLAN.md`. The aim is full 1.8.9 support, with feature parity with the modern DuskClient where it makes sense and OneClient-level FPS. The game version a server runs has no bearing on this.

### Work, in order

1. **Launcher Ornithe loader** (do this first, everything depends on it).
   - The launcher has no Ornithe support today. Add Ornithe as a loader for 1.8.9: Ornithe's Fabric-loader-style meta, its intermediary/calamus mappings and its libraries.
   - Java 25 on arm64, with LWJGL natives that work on Apple Silicon. Check what OneClient's cluster uses.
   - Ornithe instances should get the same `-Dfabric.addMods` delivery and Fabric settings sync as modern instances. Today `client_settings` only runs when `profile.loader == Loader::Fabric`.
   - Decide what happens to existing Forge 1.8.9 instances. Simplest is a new Ornithe instance type, with the old Forge one left alone or migrated by copying `options.txt` and `config/duskclient.json` (`carry::copy_options_to_1_8_9` and `copy_dusk_config` already exist).
   - **Current bug:** the Forge path copies `duskclient-1.8.9.jar` into `mods/` once, at creation, and never updates it. The Ornithe path should deliver the jar at launch instead, like the modern versions do.
2. **DuskClient on Ornithe.**
   - Port `client-mod-189` from Forge events to Ornithe and mixins, as a new module or a new loader target.
   - Reuse the modern `client-mod` code where 1.8.9's classes allow. `client-mod-189` already has `dev.dusk.client.compat` shims (Component, InputConstants, Binds and others) that keep the ported screen code close to 1.21.11.
   - Finish the module port in phases, essentials first. Leave out modules that can't work on 1.8.9 or are pointless for minigames and PvP: totems, shields, Legacy Combat, shulker previews, and survival tools like EnchantOracle, GameModeSwitcher and BoatMap.
   - Wanted on 1.8.9: Toggle Sprint/Sneak, and Dusk's own velocity-based motion blur (the same one 1.21.11 uses).
   - **Known break:** commit `1dca9ac` reportedly breaks the client-mod 1.8.9 compile in `DuskModules.kt`. Check it before starting.
3. **Dusk+ on 1.8.9.**
   - The fork's `1.8.9-ornithe` target exists. Build it with `JAVA_HOME=/opt/homebrew/opt/openjdk@25/libexec/openjdk.jdk/Contents/Home ./gradlew :1.8.9-ornithe:build -x test -x detektMain -x detekt --offline -q` from `duskplus/`. The build exits 0, and its key rows are left out (commit b288e13).
   - Add it to release CI, and to `duskplus::target_for` (which returns `None` for 1.8.9 today). Fetch OneConfig 1.8.9 and its other libraries from Modrinth.
4. **Speed stack.** Fetch Argentum, Polydium, Starlight, Sarcio and Slipstream from Modrinth at launch, like Polydium on modern versions, with clash checks. Match the versions in the OneClient cluster.
5. **Measure.**
   - Compare against OneClient on the same machine at a 120 FPS cap, running the setups in rotation with the screen kept awake. Uncapped FPS varied about 3x between identical setups.
   - Ask the user before any long benchmark. The user runs the game.

### Things to check first

- Whether 1.8.9's version of the Dusk+ social, party and group features works through DuskBridge, which talks to the same server routes.
- Which Ornithe loader and mappings OneClient's cluster uses (from its `instance` or launch files).
- That Forge-only bits of `client-mod-189` (OptiFine M5, Forge events, the minimap and emotes from v0.7.26) have an Ornithe path, or are dropped on purpose.

## Working rules for this repo

- **Shared worktree:** other sessions edit the same tree. Never `git checkout`, `git restore` or `stash` a path. Commit only your own files and hunks (`git apply --cached` with a filtered diff). Don't commit other sessions' work without the user's OK.
- **Build tools:** Gradle isn't on PATH, so use each project's wrapper. JDKs come from Homebrew: openjdk@21 for client-mod, openjdk@25 for duskplus.
- **Modern Dusk+ build:** `./gradlew :<v>-fabric:build -x test -x detektMain -x detekt --offline -q` for each of the 10 targets. Check each exit code.
- **Server:** run `cargo test -q` in `server/`, then deploy with `bash server/deploy.sh`, which uses the SSH key in `~/Downloads/Documents`.
- **Release flow:**
  1. Bump `launcher/Cargo.toml`.
  2. Run `cargo update -w --offline -q`.
  3. Run `npm version X --no-git-tag-version --allow-same-version`.
  4. Commit "Release vX".
  5. Create the tag with `git tag -a vX -m "DuskLauncher vX"`.
  6. Run `git push origin main vX`.
  7. Run `gh release create vX --repo ryz3nplayz/dusklauncher --draft --verify-tag`.
  8. Watch CI in the background.
  9. When green, run `publish.sh`.
- **Jars in instances:** check the game is closed before copying a jar into one.
