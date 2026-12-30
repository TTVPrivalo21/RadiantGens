<p align="center">
  <img src="radiantgens.png" width="320" alt="radiantgens logo">
</p>

# RadiantGens

A modern tycoon generator core with upgradable harvester hoes for **Paper 1.21.4 – 26.x** (Java 21).
It needs no resource pack: everything is built from MiniMessage in a gold / amber / emerald palette
(`#FFD45E` / `#FFB020` / `#2ECC71` / `#1ABC9C`), plus boss bars, action bars and native sounds and particles.

| Module | File | Summary |
|---|---|---|
| Generator engine | `gens.yml` (+ `generators/*.yml`) | 28 progressive tiers ready to use, weighted multi-drops (normal / enhanced / rare), command drops, sell values per drop, upgrade and repair costs |
| Delivery & performance | `config.yml` → `generators` | Budgeted ticking of active chunks only, auto-sell, adjacent containers, a single stacked item entity per generator, virtual buffer, per-generator delivery mode and internal levels |
| Generator menu | `gui.yml` → `generator` | Right-click a placed generator: tier, level, owner, coordinates, state, production, full drop table and every action |
| Corrupted generators | `config.yml` → `corruption` | Configurable chance per cycle, production stops, smoke particles, alerts, paid repair (click, GUI or repair-all) |
| Dynamic events | `config.yml` → `events` | `SELL_MULTIPLIER`, `GENERATOR_UPGRADE`, `GENERATOR_SPEED`, `DROP_MULTIPLIER`, `MIXED_UP`; manual or automatic, boss bar, survive restarts |
| Economy | `config.yml`, `worth.yml` | `/sell`, worth table, ShopGUIPlus / EssentialsX fallback prices, permission / personal / prestige multipliers, auto-sell |
| Sellwands | `sellwands.yml` | Blaze rods (`BLAZE_ROD`) that sell chests, double chests, barrels and shulkers (or your inventory / nearby drops) with their own multiplier |
| Harvester hoes | `hoes.yml` | PDC progression (owner, level, XP, crops, tokens, prestige, enchants), smart replanting, 7 upgradable enchants, prestige, token shop |
| GUIs | `gui.yml` | Main menu with info panels, generator menu, shop, quick upgrade, my generators (filters), sellwand shop, settings, hoe menu, token shop, paged top, confirmations, full admin panel |

## Installation
1. Build it (see below) or take `target/RadiantGens-1.0.0.jar`.
2. Drop it into `plugins/` and start the server. It creates `config.yml`, `gens.yml`, `hoes.yml`, `worth.yml`,
   `gui.yml` and the `generators/` folder. On updates, keys added in the new version are written into your existing
   files automatically; your values, comments and your own tiers, crops, worth entries, shop items and sellwands are kept.
3. Optional plugins: **Vault** + an economy plugin (required for buying, upgrading, repairing and selling),
   **PlaceholderAPI**, **WorldGuard**, **RadiantClaims**, **ShopGUIPlus** / **EssentialsX** (fallback sell prices).

## Commands

| Command | Permission | Description |
|---|---|---|
| `/gens` | `radiantgens.use` | Main menu |
| `/gens shop` | `radiantgens.use` | Generator shop (left ×1, right ×16, shift ×64) |
| `/gens upgrade` | `radiantgens.use` | Quick upgrade by tier (click one, shift-click all) |
| `/gens list` | `radiantgens.use` | My generators: state, drops, stored items, collect / repair / upgrade |
| `/gens tokens` | `radiantgens.use` | Token balance + token shop |
| `/gens settings` | `radiantgens.use` | Personal settings |
| `/gens top` | `radiantgens.use` | Top generator owners |
| `/gens hoe`, `/hoe` | `radiantgens.hoe` | Upgrade menu of the held harvester hoe (also shift + right-click with it) |
| `/sell [all\|hand]` | `radiantgens.sell` | Sell generator drops and worth items |
| `/gens admin [gui]` | `radiantgens.admin` | Admin panel |
| `/gens admin givegen <player> <tier> [amount]` | `radiantgens.admin` | Tier by id (`diamond`) or number (`16`) |
| `/gens admin givehoe <player> [level]` | `radiantgens.admin` | New harvester hoe |
| `/gens admin givesellwand <player> <tier> [uses]` | `radiantgens.admin` | `-1` = infinite, omitted = configured uses |
| `/gens admin tokens <give\|set\|take> <player> <amount> [-s]` | `radiantgens.admin` | Online or offline players (`-s` = silent, used by command drops) |
| `/gens admin slots <add\|set> <player> <amount>` | `radiantgens.admin` | Extra generator slots |
| `/gens admin event <start\|stop> [type] [seconds]` | `radiantgens.admin` | Start / stop a dynamic event |
| `/gens admin reload` | `radiantgens.admin` | Reload every file |

Every command has full tab completion (sub-commands, players, tier ids, sellwand tiers, event types and suggested amounts).

### Other permissions

| Permission | Default | Effect |
|---|---|---|
| `radiantgens.sellwand` | everyone | Buy and use sellwands |
| `radiantgens.autosell` | op | Enable generator auto-sell in the settings |
| `radiantgens.slots.<n>` | — | Generator slots (highest wins, plus `slots.default` floor and bought extra slots) |
| `radiantgens.multiplier.<rank>` | — | Sell bonus from `multipliers.permissions.<rank>` (highest wins) |
| `radiantgens.bypass.slots` | op | Ignore the slot limit |
| `radiantgens.bypass.protection` | nobody | Ignore WorldGuard / RadiantClaims checks (and container locks for sellwands) |
| `radiantgens.bypass.cost` | nobody | Upgrade generator levels and repair without paying |

## Generators

### The 28 tiers
`gens.yml` ships 28 tiers, from **Wheat** (tier 1, `HAY_BLOCK`) to **Netherite** (tier 28, `NETHERITE_BLOCK`):
wheat, melon, pumpkin, cobblestone, oak, coal, copper, iron, redstone, lapis, gold, quartz, iron_block, gold_block,
amethyst, diamond, emerald, prismarine, obsidian, glowstone, purpur, magma, slime, honey, diamond_block,
emerald_block, ancient_debris and netherite.

Prices grow ×2.2 per tier, drop values ×1.9, the interval shrinks from 6 s to 3 s and drop amounts grow from `1` to
`1-2` (tier 10+) and `1-3` (tier 20+). `upgrade-cost` is what upgrading a placed generator **to the next tier** costs.
Each tier has three weighted drops: `normal` (92), `enhanced` (7, ×12 value, glowing) and `rare` (1, ×60 value);
tiers 7, 14, 21 and 28 replace the rare drop with a **command drop** that gives tokens.

Add or split tiers freely: any `plugins/RadiantGens/generators/*.yml` file with the same format (`tiers:` section or
tiers at the root) is merged into the registry; the `tier:` number sets the progression order.

### Drops
```yaml
drops:
  normal:   { material: DIAMOND, amount: "1-2", value: 120, weight: 92 }
  enhanced: { material: DIAMOND_BLOCK, value: 1440, weight: 7, glow: true, name: "<#2ECC71>Condensed" }
  bonus:
    weight: 1
    commands: ["crate key give %player% gens 1"]   # %player% %uuid% %x% %y% %z% %world%
    message: "<#FFD45E>You found a key!"
    run-offline: false
```
An entry can be an item, commands, or both. Item drops carry `tierId:dropId` in their PDC, so `/sell`, sellwands and
auto-sell always know their exact value even if renamed lore changes.

### Delivery and performance
* Only generators in **loaded chunks** are ticked; the loop walks them from a rotating cursor with a hard budget
  (`generators.max-per-run`), so tens of thousands of generators never cause a TPS spike.
* Delivery chain: **auto-sell** (owner online, setting on, `radiantgens.autosell`) → **adjacent container**
  (chest, barrel, hopper, shulker box) → **one stacked item entity per generator**, reused while it has room →
  the **virtual buffer** (`virtual-capacity`) when that entity is full or with `mode: VIRTUAL`.
* **Per-generator delivery mode** (from its menu, `generators.delivery.allowed-modes`): `AUTO` (the chain above),
  `STORAGE` (everything into the generator's own storage, collected from its menu) or `GROUND` (always the stacked
  item entity).
* **Internal levels** (`generators.levels`): each level makes a generator `speed-per-level` faster inside its tier.
  The first level costs `price × cost-multiplier`, every next one `× cost-growth`; the level is kept in the item when
  the generator is picked up and restored when it is placed again (`reset-on-tier-upgrade` resets it on tier upgrades).
* Break a generator, or use **Recoger generador** in its menu, to pick it up. Pick-up is anti-dupe: the generator must
  still be the one registered at that block, it is unregistered before the block is removed, its stored drops are
  collected first and only then the item (with its level) is given.
* Explosions, pistons, fire, fading and entities cannot touch generator blocks.

### Generator menu (right-click)
Right-clicking a placed generator opens its own 6-row menu:

| Slot | Content |
|---|---|
| Header | Tier (`n/28`), internal level, owner, world and coordinates, state (active / corrupted / missing tier), delivery mode, time since placed, tier description |
| Production | Base and real interval (level and event speed), next drop countdown, estimated value per hour, storage `used/capacity`, active event and time left |
| Drop table | Every drop (normal / enhanced / rare by chance, `generator.enhanced-below` / `rare-below`) with chance, amount, unit value, value per drop, command rewards and how many are stored |
| Buttons | Upgrade tier (cost, next interval), upgrade level (cost, speed now → next), collect stored drops, switch delivery mode, repair (only when corrupted, with cost) and pick up into the inventory (confirmation) |

* Owner and admins manage it; other players get a **read-only** view when `generators.interact.others-can-view`.
* **Sneak + right-click** runs `generators.interact.sneak-action`: `UPGRADE` (default), `LEVEL`, `COLLECT`, `MENU` or `NONE`.
* Corrupted generators show the corrupted state and a repair button; with `corruption.repair-on-interact: true` a
  right-click repairs them directly.
* Expensive actions (≥ `confirmations.money-threshold`) and the pick-up ask for confirmation first.
* Explosions, pistons, fire, fading and entities cannot touch generator blocks.

### Persistence
Generators live in SQLite (`data.db`, default) or YAML (`data/`). **Each chunk also keeps a PDC copy** of its
generators; if a row is ever lost, the generator is restored the next time its chunk loads. All writes go to one I/O
thread, are atomic (SQLite transaction / temp file + atomic move) and are flushed on shutdown. A player's quit save is
always queued before their next login load, and data still cached is reused, so a fast quit/join can never load stale
data or overwrite newer data.

### Corrupted generators
Every generation cycle of a tier ≥ `corruption.min-tier` has `corruption.chance` to corrupt the generator. It stops
producing, emits smoke particles, shows `● Corrupto` in the menus and alerts the owner (setting). Repair it by
the repair button of its menu, from **My generators** or with **Repair all** (or directly on right-click with
`corruption.repair-on-interact`); the cost is the tier's `repair-cost` or
`price × repair-cost-multiplier`. With `allow-pickup: false` it must be repaired before it can be picked up.

### Dynamic events
| Event | Effect (`multiplier`) |
|---|---|
| `SELL_MULTIPLIER` | Every sale × multiplier |
| `GENERATOR_UPGRADE` | Generators drop the items of the tier `multiplier` steps higher |
| `GENERATOR_SPEED` | Intervals ÷ multiplier |
| `DROP_MULTIPLIER` | Item amounts × multiplier |
| `MIXED_UP` | Each generation uses a random tier's drop table |

One event runs at a time. Start them from the admin GUI (duration and multiplier picked from
`events.admin-durations` / `events.admin-multipliers`, or each type's default) or `/gens admin event start <type> [seconds]`, or let
`events.auto` start a random one every `interval` (with `min-players`). A boss bar shows the time left, and the active
event is restored after a restart.

## Economy
* Sell price = value × **base** × event multiplier (× sellwand multiplier), where base =
  1 + best `radiantgens.multiplier.<rank>` bonus + personal multiplier + hoe prestige × `multipliers.prestige-bonus`,
  capped at `multipliers.max-total`. The main menu shows the whole breakdown.
* Values: generator drops use their own `value`; other items use `worth.yml`, then ShopGUIPlus / EssentialsX.
  Generators, hoes and sellwands are never sold.
* **On-join generators** (`on-join-generators`): starter generators (and a hoe) the first time a player joins.
* **Settings**: auto-sell, corruption alerts, event alerts, event boss bar, sounds, harvest action bar, auto-sell summary.

## Sellwands (`sellwands.yml`)
The sellwand is a **blaze rod** (`item.material: BLAZE_ROD`, overridable per tier), separate from the harvester hoe.

* **Right-click a chest** (a double chest sells both halves), trapped chest, barrel or shulker box (`use.containers`)
  to sell every sellable item inside.
* **Right-click the air** sells your own inventory (`use.inventory`); the wand and every RadiantGens item are kept.
* **Sneak + right-click** sells the dropped items within `use.nearby.radius` blocks — never items in protected areas,
  items owned by someone else, nor the drops of another player's generators.
* Multiplier: rank × personal × prestige × event × the wand's own `multiplier`.
* Each tier has its own `name`, `lore`, `glow`, `custom-model-data`, `uses` (`-1` = infinite) and shop `price`
  (`-1` = hidden); uses live in the item's PDC and the lore shows `uses/max` after every sale.
* Feedback (`feedback`): chat summary (money, items sold, uses left) plus an optional multiplier breakdown line,
  action bar, sound and particles (`HAPPY_VILLAGER` by default); the wand breaks with its own sound.
* Protections: WorldGuard, RadiantClaims (MEMBER or higher) and any plugin that denies opening the container
  (LWC, Bolt, …) are respected; `radiantgens.bypass.protection` skips them.

## Harvester hoes
* Everything is in the item's PDC: owner, level, XP, crops harvested, tokens found, prestige and enchant levels; the
  lore is rebuilt after every harvest. With `owner-only: true` only the owner can use it.
* Mature crops are harvested and **replanted** (facing kept, sweet berries back to age 1); sugar cane, bamboo and
  cactus keep their base block; melons and pumpkins keep their stem; immature crops are protected.
* Every crop gives XP, `token-chance` for tokens and optional `money`; drops go to the inventory or are auto-sold.
* Enchants (tokens, `+1` / `+5` / `Max` in the menu): **Harvest Boost**, **Token Finder**, **Key Finder** (commands),
  **Area Harvester** (3×3, 5×5, 7×7 — every extra block is checked against WorldGuard and RadiantClaims),
  **Haste**, **Speed** and **Auto-Sell**.
* **Prestige** at max level resets level and XP (and enchants if configured) for permanent token / XP bonuses.
* **Token shop** (`token-shop.items`): `slots:N`, `multiplier:0.05`, `sellwand:<tier>:<uses>`,
  `generator:<tier>:<amount>`, `money:N`, `command:<cmd>`.

## GUIs
Every menu is its own `InventoryHolder`: clicks and drags are always cancelled (shift, number keys, double click,
hoppers), actions run one tick later behind an anti-spam cooldown, click sounds respect the player's setting, and
borders plus an inner filler mean there are never loose holes.

* `/gens` — summary (slots used/max, total multiplier, active event, Vault balance, tokens, top position), three info
  panels (multiplier breakdown, active event with time left, slots / corrupted / stored drops) and buttons for the
  shop, quick upgrade, my generators, sellwand shop, token shop, hoe menu, settings, collect all, repair all and top.
* **My generators** — 28 per page, filter (all / active / corrupted / with stored drops), left-click opens the
  generator menu, right-click upgrades; collect all and repair all with confirmation.
* **Top** — every ranked player, 28 per page, your own entry highlighted; the header jumps to your page.
* **Confirmations** (`confirmations`): purchases, upgrades and repairs of `money-threshold` or more, token rewards of
  `token-threshold` or more, picking up a generator, collect all, repair all, upgrade all of a tier and hoe prestige.
* `/hoe` — stats, XP bar, the seven enchants, prestige and the token shop.
* `/gens admin`:
  * **Quick delivery** — every tier, the Harvester Hoe and every Blaze sellwand (left ×1, right ×16, shift ×64) to
    yourself or to any online player chosen with the head button.
  * **Generator explorer** — every generator of the server (or of one player), filters, left-click teleports to it,
    right-click opens its menu, shift + right-click teleports to its owner, shift + left-click toggles corruption,
    free mass repair of the listed ones (confirmation).
  * **Corrupted generators** — the explorer pre-filtered on corrupted ones.
  * **Players** — online players plus every generator owner (offline too; "all stored players" loads the whole
    database): generators, extra slots, tokens, personal multiplier (offline changes are saved through the storage
    thread), free repair, delete all generators (confirmation), teleport to the player, quick delivery to them, give hoe.
  * **Events** — status with time left, start any event with the selected duration and multiplier, stop it, reload.

## PlaceholderAPI
`%radiantgens_<key>%`: `placed`, `slots`, `slots_free`, `corrupted`, `multiplier`, `personal_multiplier`, `event`,
`event_raw`, `event_time`, `event_seconds`, `event_multiplier`, `tokens`, `tokens_raw`, `sold`, `hoe_level`,
`hoe_prestige`, `hoe_xp`, `hoe_progress`, `hoe_harvested`, `top_position`.

## Integrations
| Plugin | Use |
|---|---|
| Vault | Money for shop, upgrades, repairs, sales and payouts (reflection, no hard dependency) |
| WorldGuard | Build check when placing generators, using sellwands (containers and nearby drops) and area harvesting |
| RadiantClaims | Same checks: allowed when unclaimed or with role MEMBER or higher |
| PlaceholderAPI | `GensExpansion` |
| ShopGUIPlus / EssentialsX | Fallback sell prices (`worth.yml` → `external-shops`) |
| Others | `hooks.simulate-break-event: true` fires a probe `BlockBreakEvent` per area block (off by default: Jobs/McMMO could reward it) |

## Versioning and updates
On startup the plugin compares its version with `plugins/RadiantGens/.last-version` and logs the first install,
an update (`previous -> new`) or a `DOWNGRADE`; the file is only rewritten when the version changed.
The update checker (`update-checker`) runs asynchronously with a 5 s timeout against GitHub
(`TTVPrivalo21/RadiantGens`) or SpigotMC (`spigot-author-url` / `spigot-resource-id`). Network errors and `404`
(no release yet) are ignored silently, missing or malformed keys fall back to the jar defaults after a reload, a
reload clears any previous notice, and admins are told on join when `notify-admins-on-join` is true.

## Build
```bash
./build-local.sh      # Maven if present, otherwise javac --release 21 against ~/.m2 → target/RadiantGens-1.0.0.jar
./validate-yaml.sh    # offline YAML validation (run after the build)
```
The validator (`tools/validator/ValidateYaml.java`) checks syntax, required keys, durations, enums, materials,
the 28 tiers and their drops, `sellwands.yml`, delivery modes, levels, confirmations, events, hoe enchants, crops,
token shop rewards, gui modes / filters, sounds, MiniMessage in every
text, and that every key literal used in the code exists in the YAML files.

## Testing on a server
1. Paper 1.21.4+ with Vault + an economy plugin (EssentialsX), optionally PlaceholderAPI and WorldGuard / RadiantClaims.
2. Join: you receive 3 wheat + 1 melon generators and a hoe. Place them and watch the drops stack on top.
3. `/gens` → shop, buy a tier 3 generator, `/gens upgrade` to upgrade, `/sell` to sell the drops.
4. Put a chest next to a generator: drops go into it. Set `generators.delivery.mode: VIRTUAL` + reload to test the buffer.
5. `/gens admin event start GENERATOR_SPEED 60` and see the boss bar; try every event from the admin GUI.
6. Set `corruption.chance: 0.05` + reload to see corruption quickly, or shift-left-click a generator in the admin view.
7. Plant wheat, `/gens admin tokens give <you> 5000`, shift + right-click with the hoe, buy Area Harvester and harvest.
8. Restart the server: generators (with level and delivery mode), tokens, hoe progress and the running event are all kept.
9. Right-click one of your generators: check header, production countdown and drop table; upgrade its level, switch
   the delivery mode to `STORAGE`, collect, then pick it up and place it again (the level is kept). Right-click
   someone else's generator: read-only view.
10. Buy a sellwand in `/gens` → sellwand shop (a blaze rod). Fill a double chest with drops and right-click it; right-click
    the air to sell your inventory; sneak + right-click near dropped items. Watch the chat summary, action bar,
    sound, particles and the uses in the lore. Try it on a chest inside a WorldGuard region you cannot build in.
11. `/gens admin` → explorer: teleport to a generator, open its menu, corrupt one and mass-repair; players: edit an
    offline player's tokens; quick delivery to another player; events: pick 30m and x3 and start one.

## License
MIT — see [LICENSE](LICENSE).
