# Feature Prompt: BedWars Right-Click Interaction Priority

Add an item-agnostic 3-tier right-click interaction priority system to `HyBedWars` (1.8.9 Ornithe + OneConfig) that prevents accidental item usage (fireballs, golden apples, potions, pearls, bridge eggs, sword blocking, or any custom server right-click item) when interacting with chests, ender chests, or BedWars shop NPCs, while preventing decorative containers from stealing right-clicks during combat.

## Priority Order
1. **Priority 1 — Chests, Trapped Chests, Ender Chests, and BedWars Shop NPCs:**
   - Opening a chest, ender chest, or BedWars shop NPC takes priority over any held item's right-click action.
   - Prevent `sendUseItem` fallthrough when right-clicking prioritized containers or shop NPCs.
   - Cancel right-clicks on chests/ender chests completely when holding server-side `RIGHT_CLICK_BLOCK` hazard items (`ItemFireball`, `ItemMonsterPlacer`, `ItemSnowball`, `ItemEgg`, and Compact Pop-up Tower chest items) so Hypixel cannot fire them before chest opening runs.
   - Provide an optional `Auto-Switch Slot for Chests` toggle (default `false`) that, when not sneaking and holding a chest-hazard item, searches the hotbar (`0..8`) for the safest available slot (empty hand → passive items/tools → sword → regular non-hazard blocks, excluding compasses and other active right-click items), switches `inventory.currentItem` before calling `onPlayerRightClick` so the chest opens cleanly, and falls back to blocking the click if no safe hotbar slot exists.
   - When sneaking at a prioritized container while holding a non-block item, cancel the click completely so the held item cannot fire accidentally; sneaking with a placeable block (`ItemBlock`, excluding Compact Pop-up Towers) still allows placing blocks on the container.
   - Detect BedWars shopkeeper NPCs across all cosmetic skins (Villagers, Player NPCs, Skeletons, Chicken Stacks, Blazes, etc.) via Villager checks and nearby BedWars hologram ArmorStands (`RIGHT CLICK`, `ITEM SHOP`, `TEAM UPGRADES`, `SOLO UPGRADES`, `UPGRADES`, `QUICK BUY`), while strictly excluding real players so PvP combat near shops is never disrupted.
2. **Priority 2 — Held Item Right-Click Use:**
   - Normal vanilla right-click behavior on air, regular blocks, and real players.
3. **Priority 3 — Unnecessary / Decorative Containers:**
   - Deprioritize crafting tables, furnaces, anvils, hoppers, dispensers/droppers, enchanting tables, brewing stands, beacons, note blocks, and jukeboxes so held item right-click actions fire instead of opening decorative GUIs.
   - Empty hand or non-sneaking block clicks cancel opening the decorative container GUI; holding Shift with a placeable block still allows placing blocks against them.

## Design & Config Requirements
- Default behavior is purely client-side input gating (no hotbar switching or spoofed packets); hotbar auto-switching for chests is opt-in (default `false`).
- Add an **Interactions -> Right-Click Priority** section in `HyBedWarsConfig` with toggles for:
  - Enable Right-Click Priority (default `true`)
  - Only in BedWars (default `true`, using `LocationPackets.inBedwars && LocationPackets.inGame`, also active in Debug Mode)
  - Block Chests With Throwables (default `true`)
  - Auto-Switch Slot for Chests (default `false`)
  - Prioritize Shop NPCs (default `true`)
  - Deprioritize Other Containers (default `true`)
- Add unit tests covering the priority decision matrix, safe hotbar slot selection, Compact Pop-up Tower recognition, and shop hologram recognition.

---

# Feature Prompt: Height Overlay Fixes, Multi-Mode Support, Auto-Learning & `/hybedwars height`

Fix the 1.8.9 height overlay and keep `HeightLimitRenderer` and `HeightLimitHUD` synchronized across Dream modes, BedWars Duels, Bed Rush Duels, Hypixel BedWars Practice, CompMC, `bedwarspractice.club`, and manual overrides.

- **Renderer fixes:** Reset 1.8.9 OpenGL state around overlay rendering (`disableLighting`, `disableAlpha`, `disableFog`, `enableDepth`, `depthMask(false)`, `color(1f, 1f, 1f, 1f)`, and `GlStateManager` polygon offset), sort newly queued chunks nearest-first and build the player's 3×3 chunks immediately, allow dirty hints on unbuilt chunks, cull against opaque blocks instead of air only, and make `Debug Mode` work without a Hypixel map name.
- **Block filter config:** Add `Blocks` dropdown (`BedWars Blocks` default, `Wool Only`, `All Solid Blocks`) and `Auto-Learn Height Limits` switch (default `true`) under `Restylers -> Height Overlay`.
- **Multi-mode & server detection:** Match `mode?.startsWith("BEDWARS_")` in addition to `serverType == "Bed Wars"`, parse Hypixel Practice sub-modes from the scoreboard, and detect `bedwarspractice.club` (including subdomains/ports) with lobby/mode/map scoreboard parsing.
- **Auto-learning & persistent storage:** Track recent `ItemBlock` placement attempts and detect server height-limit rejection messages across both chat and actionbar packets (excluding player chat and downward limits), saving learned limits locally to `config/hybedwars_height_limits.json` without overwriting explicit manual overrides.
- **Manual override command:** Add `/hybedwars height`, `/hybedwars height <y>`, `/hybedwars height here`, `/hybedwars height clear`, and `/hybedwars height list`.
- **Unit tests:** Cover `ScoreboardLocationParser`, `HeightLimitStore`, and `HeightLimitLearner`.
