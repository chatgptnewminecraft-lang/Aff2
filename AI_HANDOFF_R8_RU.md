# TerraMine V2 R8 — передача проекта

Работать только в ветке terramine-v2-r8-development. Не отправлять изменения в main.
Целевая среда: Minecraft Java 1.20.1 / Paper 1.20.1 / Java 21.
Версия плагина: 0.5.5-R8.

## Решения владельца
- Network hub и 7 тематических шахт в общем мире.
- Spawn: 162 77 132; старое значение R7 162 135 122 не использовать.
- Одна валюта TM; склад — 10 уровней; уровень игрока между шахтами не сбрасывается.
- Игроки не крафтят; прогрессия через /menu.
- Земной инструмент не должен иметь Unbreaking III или Silk Touch.
- Персональные инструменты защищены от выбрасывания/передачи. Точный текст: «Невозможно выбросить/передать данный предмет.»
- Блок-листы каждой шахты и улов должны строго совпадать с последними TXT владельца. Текущие TXT не включены в R7 update ZIP, поэтому точная сверка остаётся отдельной задачей.
- Кастомные улучшения покупаются через /menu, не через стол зачарований.
- Следующая закрытая шахта показывается как barrier-вопрос ???; её имя/цена/уровень не раскрываются до открытия предыдущей.
- `/ah` — личный FunTime-подобный список собственных потерянных предметов с выкупом; это не общий рынок между игроками. Первый предмет стоит 2× базу; следующие получают прогрессивную наценку из `ah.bulk-premium-percent-per-extra-item` (по умолчанию +1% базы за следующий предмет).
- D.Mine управляет сервером и публикует сайты; панель остаётся на localhost.
- Не придумывать цены или выплаты. Неутверждённые значения остаются выключенными/нулевыми.

## R8 уже собрано
Успешная сборка: GitHub Actions run 50772089781.
Ветка: terramine-v2-r8-development.
Plugin JAR: TerraMineCore-0.5.5-R8.jar.
SHA-256 JAR: 09d67a8937bbeda1ac61e86240ab66dca3c03d875e5979ef540fff6280ed388c.
Resource pack: TerraMine-ResourcePack-R8.zip.
SHA-1 для server.properties: bb1993f0d81fa2f87e664e75fc3d12be1202cd48.
SHA-256 ресурспака: 8ff7df64626d452501d1f7af850d983f38d96d95919a87f9cfc4686898745048.

R8 code already contains:
- One-time pass reset migration. XP, TM, tools and inventory are retained; test this migration only on a backed-up test server.
- Earth tool enchantment fix, personal-tool transfer protection, warehouse pickup and single block counter.
- /tmfishroad personalized rod issue flow; fishing is limited to the designated area and the fishing-material allowlist, but exact list parity with the owner's current TXT remains unverified.
- Portal Wand area selection, destination binding, paired return region and pass check.
- /tmgrant admin progression/balance grant.
- Spawn coordinates 162 77 132.
- Hidden-next-mine ??? menu and one-current-tool display.
- Resource-pack CMD mapping and new unknown-mine barrier icon; actual tool materials now match wooden shovel, wooden axe and netherite hoe.

D.Mine source already has resource-pack upload/apply/status routes, HTTPS validation, SHA-1 checks and server.properties updates. The new pack has been built and validated, but it has NOT been uploaded/applied to the owner's local D.Mine.

## Mandatory next step
1. Make a D.Mine backup and stop Paper through D.Mine.
2. Upload TerraMine-ResourcePack-R8.zip in the D.Mine resource-pack section, create/check HTTPS link, Apply it with acceptance required, and verify exact SHA-1 bb1993f0d81fa2f87e664e75fc3d12be1202cd48.
3. Install TerraMineCore-0.5.5-R8.jar only in a separate test copy of Paper 1.20.1. Do not copy it directly into the live server until startup and migration tests pass.
4. Test login, pass reset, portal regions and return, personal-tool transfer protection, mine block breaking/regeneration, warehouse auto-pickup/full fallback, fishing and rollback.
5. Get the missing latest TXT lists from the owner and compare every mine/fishing allowlist before activating final balancing.
6. Only then plan /ah, overflow, quests, rewards, leaderboard, donations/payments and remaining upgrades.

## Explicit limitations
- CI success means compilation and pack build succeeded; it is not proof of Paper runtime stability.
- Do not use the one-time pass migration on the live world before taking a recoverable backup.
- The resource pack is not live until D.Mine upload/apply succeeds and the public URL/hash are verified.
- Website payment pages in the R7 project are demos. Do not claim real payments or auto-rank delivery until a provider is configured and sandbox transactions are tested.

## Продолжение работы — 21.12.2026 (после первого R8 пакета)
- Protected legacy tools: isSpecialTool now recognizes the persistent TerraMine PDC marker and old TerraMine item names/lore. This prevents old server-issued shovels from being dropped/transferred even when they predate the PDC marker.
- Added accumulated playtime tracking after authentication; flush on quit and plugin shutdown. Core.onDisable calls gameService.shutdown().
- Added /menu leaderboard with three rankings: playtime, TM balance, blocks mined. First place has a crown. It uses existing UUID player profiles and core balances.
- Next mine placeholder is now BEDROCK custom model data 20261268. Resource pack generator now adds bedrock.json override to the existing unknown-mine icon texture.
- Successful latest CI: run 50773008399, commit 7b36c817033665da8c0cc31902274e7f4e2319b8. Both plugin and pack artifacts produced.
- Plugin JAR SHA-256: 6cddd4619fb88eea578b3f20afb9f74a5cf259983391f0487525ab791e8ab5da.
- Resource pack SHA-1: bcd38536af5c1559d6858cb564ccb88e5c227b34; SHA-256: cbf24a32cf2e64a4524f716761d2109b4a1376a12704b4f10100c5683d12c544.
- Pack verified locally: 128 entries, ZIP CRC OK, pack_format 15, bedrock model + unknown icon texture exist.
- The R8 pass reset, /tmgrant, portal wand selection/bind/automatic return, registration/login, starter tool issuance, warehouse, current-tool-only display, stats-on-click, price/level display, and next-mine unknown card were already present in source. Do not duplicate or overwrite them blindly.
- Still incomplete: Paper runtime/crash tests of the private `/ah` flow; quests/rewards; approved economy prices; custom upgrade effects (BUR, absolute power, miner luck); D.Mine Windows visual preview, public website/payment-site integration; donation checkout and automatic rank grants; real portal coordinates; spawn attractions; IP setup; and final install ZIP with in-game screenshots.
- Do not claim runtime tested: only GitHub Actions compilation and local ZIP structure/CRC/model checks have been done. No Paper 1.20.1 server was launched in this session.
- Continue only on terramine-v2-r8-development. Never edit main. Do not deploy to the user's live server without backup and explicit approval.

## D.Mine website preview work — 21.12.2026
- Fixed TerraMine Network page references to actual CSS/JS/favicon assets and added a dedicated responsive `network.css`.
- Added `websites/terramine-network/` preview payload and `websites/terramine-store/` TerraMine Support payload. D.Mine website manager discovers these folders via `WEBSITES_ROOT`.
- Network and Support preview HTML now reference local relative files that exist in their site folder. Support page now loads app.min.js, not D.Mine dashboard app.js.
- D.Mine `loadWebsites()` automatically loads selected preview in iframe. Preview column widened.
- Added D.Mine local website enable/disable: `/api/sites/toggle`, `/site-live/<slug>/`, button `toggleWebsiteSite`. Disabled local sites return 404. This only toggles D.Mine's local route; it does NOT disable a remote Netlify deployment and no public tunnel for `/site-live/` has been configured.
- CI `Check D.Mine and TerraMine websites` run 50774162826 passed on commit 54c018f26c90aee8c296100fa2ca7dddb5399261. It checks Python syntax, app.js/app.min.js syntax, and required files for both website preview folders.
- The site config still has empty resourcePackUrl and paymentEnabled=false. Do not claim pack download or real checkout works on the website. Payment provider, automatic rank grants, public hosting/tunnel, and visual test in the owner's Windows browser remain outstanding.
- The previous CI failure 50774005981 was caused by a malformed heredoc terminator in the workflow; it was fixed and the later run 50774162826 passed. Don't revert that newline.


## /donate interface
- Added `/donate` command in plugin.yml and executor registration.
- Added eight-rank menu (Медный, Железный, Золотой, Алмазный, Обсидиан, Кристалл, Титан, Терра), separate confirmation GUI, and clickable Adventure URL only after the player confirms.
- URL is configured via `donate.url` in config.yml and defaults to empty. Empty URL blocks external navigation and explicitly says donation site is not configured. No checkout or rank grant is implemented.
- CI run 50774397149 build job passed for commit 588c4082fdfaaa25bd36ba043875dd94aced0915.


## /ah overflow queue and UI
- Redesigned existing personal lost-item queue as `/ah` buyback page: COMPASS rules header (base price x2), item cards on the left with name and price, selected item detail, one visible price per card, no repeated 'Цена восстановления' / 'Восстановление' labels.
- On pickup: resources first go to Warehouse. If Warehouse full, the plugin simulates inventory capacity using cloned storage ItemStacks. If the stack does not fit, only mine resources with rarity VERY_RARE or above are eligible for private `/ah`; fishing materials and common/rare blocks are not listed. Base sale price must be > 0, otherwise item stays on ground (never create zero-price/free listing).
- Core method `addOverflowToAh(Player, Item, long)` writes a pending journal atomically with source entity UUID/world/chunk, removes the entity, then finalizes. On startup, `reconcilePendingAhItems()` loads the source chunk and removes a still-existing entity before finalizing a pending listing. This closes the crash window that could duplicate an item.
- `/ah` is deliberately private per-player buyback, not a shared market. Each player sees only their own lost items. First item costs 2× the unit base. Every following item adds `ah.bulk-premium-percent-per-extra-item` percent of the unit base to its buyback price (default 1.0%). For base 50,000 TM, a 64-stack costs 7,408,000 TM, more than 64×100,000. BigDecimal ceiling and range checks prevent overflow. Before payment, the complete stack must fit and the player must have at least two empty slots either in Warehouse or inventory; Warehouse is preferred, inventory is fallback. Otherwise show: `Инвентарь/склад забиты или заняты. Освободи 2 слота и попробуй снова.`
- Purchase now writes a PREPARED/PAID/DELIVERED journal. TM debit uses atomic `setTMBalance`. Warehouse delivery records the transaction ID in the same atomic players.yml write, making retries idempotent. Inventory delivery puts a PDC claim token on the stack, checks for that token during recovery, and calls `saveData()` before finalizing. Runtime crash tests are still required.
- Latest build after journal + Item import: Actions run 50774942274 success, commit 37c0331cdfb3e898294b8d8b603cd757d904048e.
- Do not activate overflow buyback until positive sell prices are configured and runtime/crash tests are performed.

## Latest R8 package hashes
- Latest successful build run 50775294782 (commit 9a50de145eab04abdd4471f68a57705384e8f4bd).
- JAR SHA-256: b7140b8255bdee5435731efa50a8af939570094041b023b87c32ad0941f9a8b7.
- Pack SHA-1: 745e522948577c0c44fc4e3e97b6e9621d90c23f; SHA-256: d5b9c8c84a744e1b5d466a5e4d36f3a96e4a4531202c4492aa8f3a317c6bff06.
- Artifacts: plugin 17426702749, pack 17426975826. Pack CRC clean, 128 entries, pack_format 15.

- Efficiency menu description is mine-aware: on Earth it says it unlocks after Stone; on Stone it describes the current Stone pickaxe. Red warning added: `Эффективность сбрасывается после покупки нового инструмента!`. Build run 50775216842 passed.
- Pending `/ah` journal reconciliation now leaves records pending if source world is not loaded or entity UUID is invalid, rather than prematurely exposing a potentially duplicated lot. Build job on run 50775294782 passed; verify final run conclusion before packaging.

## Owner's final 34-point source audit — 21.12.2026
Read the latest code in TerraMineCore and TerraMineGameService before continuing; the latest checklist has a numbered status for all 34 original requests.

The direct `onMineBreak` path was updated: when Warehouse has no room, it tries the player's inventory; if that also cannot fit, only Very Rare+ mine resources with a positive base price are added directly to the owner's private `/ah` journal. Common blocks are never put on `/ah`; if there is nowhere safe to store them, the block is restored. The entity-pickup path retains the same rare-only overflow rule. Paper runtime/crash tests are still mandatory.

Other limits:
- game.yml prices default to 0; mine/pass/tool/upgrades/warehouse/block-sale economy is not approved/configured. UI may show “не утверждена”; don't enable free purchases or invent costs.
- Upgrade cards show next price and current level; next level requirement is checked in buyUpgrade but not shown on every card.
- Custom upgrade PDC/lore/effects are partial: magnet, XP flow, finder, speed and stone-only efficiency exist; BUR and power are blocked; miner luck needs a configured chance.
- Fishing allowlist exists in source, but it has not been compared against the latest owner TXT.
- Core config defaults resource-pack.enabled=false with empty URL/hash. Latest pack is built but not installed in the owner's D.Mine/live server.
- D.Mine website preview folders and local toggle exist in branch, but Windows visual runtime test not performed. Toggle only controls the local D.Mine route; it does not unpublish a remote Netlify deploy.
- /donate opens a confirmation GUI and clickable external link only when donate.url is configured. Current URL empty; no payments or auto-rank grant.
- Admin interaction command is wired and block break/place honor adminInteractEnabled; runtime test remains required.
- The checklist ZIP contains PDF/TXT, install notes, JAR and pack but no actual in-game photos; SCREENSHOTS_PENDING.txt is explicit.
- No complete 30-pass audit, no Paper runtime anti-dupe/crash-recovery test, no live IP configuration, and no spawn attraction build.
- Latest source CI build: 29 JUnit tests passed (14 AhPricing + 4 AhPurchaseRecovery + 5 BÜR geometry + 6 progression; 0 failures/errors), resource-pack reproducibility and Paper API 1.20.1 compilation succeeded. The exact build run ID/commit, JAR hash for that build, and the plugin-only package checksum results are generated in BUILD_VERIFICATION_R8.txt and SHA256SUMS.txt inside the package.


## /ah follow-up — owner clarification and R8 implementation update (21.12.2026)
- The owner clarified that `/ah` must NOT be a public player-to-player market. It is an individual recovery/buyback menu: the owner sees only their own lost items and decides which to buy back.
- Price rule: first item = `2 × basePrice`. Each following item adds the configured `ah.bulk-premium-percent-per-extra-item` percent of base (default 1.0% per step). Base 50,000 TM: 1 item = 100,000 TM; 64 items = 7,408,000 TM; 65 = 7,540,000 TM. BigDecimal ceiling and range checks reject overflow.
- Purchase capacity rule: minimum 2 empty slots in either Warehouse or the player's inventory, and the complete stack must fit. Warehouse first, inventory fallback. Otherwise the player sees the two-slot warning and no TM is charged.
- Purchase journal stages: PREPARED → PAID → DELIVERED. Debit uses atomic balance save. Warehouse writes the transaction marker and item quantity atomically in `players.yml`; inventory delivery uses an item PDC claim token and checks for an existing token before retrying.
- Direct mine-break overflow now mirrors the required flow: Warehouse → inventory → personal `/ah` for Very Rare+ only. Common resources never enter `/ah`; if there is nowhere safe to store them, the broken block is restored.
- Do not claim runtime safety based on source/build alone. Must test 1 / 64 / 65 quantity prices, two-slot threshold in both storage types, full storage, 0-price resource, long overflow, repeated clicks, restart during PREPARED and PAID states, and no duplicates on Paper 1.20.1. Test only with a backup; do not install to live server until explicitly approved.


## Latest continuation and verification — 21.12.2026
- Personal AH clarified by owner: no player-to-player public marketplace. Each UUID sees only their own lost/overflow lots.
- `/ah` buyback is private per-player. First unit costs 2× base, each following unit receives a configurable progressive surcharge (`ah.bulk-premium-percent-per-extra-item`, default 1.0% of base per step); 64 units of 50,000 base price cost 7,408,000 TM. BigDecimal exact-range calculation rejects overflow. Purchase requires two empty slots in Warehouse or inventory and full-stack fit; Warehouse is preferred, inventory fallback. If neither is available, no debit occurs.
- The direct mine-break path now routes accepted mined resources to Warehouse, then inventory, then owner-only AH for Very Rare+ only. Common resources never enter AH; if they cannot be stored, the block is restored.
- Purchase state is journaled as PREPARED/PAID/DELIVERED; Warehouse delivery is idempotent by transaction marker; inventory delivery uses an item PDC claim key. Runtime crash/no-dupe testing remains required.
- `AhPricing` is used directly by the live Core code. Seven JUnit tests cover quantity 1/64/65, invalid prices/amounts, per-unit overflow, total overflow and the maximum representable valid result. Run 50778830065 passed all 7.
- Upgrade cards now show required player level for next upgrade. Warehouse sale preview totals are guarded by exact multiplication.
- Latest plugin+pack build: run 50779055727, success, head `9fc096b8a55672ed8979c3340547868862308774`. Artifact IDs: JAR `17427719863`, resource pack `17428571565`.
- Do not install on live server yet. Prices under `game.yml` default to 0; overflow lots will not be generated until the owner configures positive block prices. Do not invent prices. No runtime Paper server tests were run in this session.


## Final state of R8 Personal AH Fix — 21.12.2026
- Branch head at final build: `566be3e6a29dc4d3d33fd4afe816a4f0d28eb5e4`.
- `MenuItemModels` centralizes the existing R8 custom-model IDs. GameService and Core both use it; the Admin panel and Donate/Personal AH menus receive custom models wherever the resource pack already defines a matching item model. This does not claim that every inventory icon has a unique custom texture.
- Reproducible pack builder uses fixed ZIP metadata. GitHub Actions builds the pack twice, runs `cmp`, prints SHA-1, and only then uploads it. Run `50780246590` passed that step.
- The final pack archive has SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`, SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`, 6,591,158 bytes; CRC and pack_format 15 verified. Config default hash and Network-page displayed hash both match.
- Final JAR SHA-256 `049051c0369857dbb1d5c5d9e972dc0d6103202f84b44b57e1d354b60e3e61a7`; plugin and resource pack downloaded from Actions run 50780246590.
- Final build output: `BUILD SUCCESS`; `AhPricingTest`: 7 tests, 0 failures, 0 errors, 0 skipped.
- Runtime Paper tests were not performed. Before owner-side installation, back up the full server and `plugins/TerraMineCore/players.yml`, `game.yml`, `balances.yml`, `lost.yml`. Keep server stopped while replacing JAR. Do not enable resource-pack hosting until a public HTTPS URL is actually configured.
- `game.yml` block sell prices default to 0; `/ah` overflow is not generated without positive configured base prices. Do not invent prices. No live server data was changed in this session.


## BÜR implementation follow-up — 21.12.2026
- `bur` is now registered in plugin.yml/Core and routed to TerraMineGameService. Bare `/bur` toggles. `/bur on|off` sets state. `/bur menu` opens the selector.
- After buying BÜR I, the `/menu` → Upgrades screen has a dedicated BÜR settings icon. Selection menu only enables owned sizes and persists `players.yml` UUID path `.bur.size`; enabled state persists at `.bur.enabled`.
- Levels map to 2×2, 3×3, and 5×5. Level III checks the ninth configured mine is actually unlocked. Current `buildMines()` list has 7, so this remains locked until mines 8–9 are implemented/unlocked.
- `applyBurToFace` uses a plane perpendicular to the player's horizontal forward direction. It does not tunnel behind the target. Each secondary block must be inside the current MineDef/quarry and be in the mine's allowed block map. The configured perimeter guard defaults to one block on X/Y/Z bounds (`mining.bur-protected-border: 1`).
- Secondary blocks use the warehouse → inventory → owner-only AH fallback for Very Rare+ resources only; any block without safe storage is restored/not broken. Experience and mining stats update per stored block. Note the multiple synchronous YAML writes for large BUR sizes; monitor performance in runtime QA.
- No prices or levels were invented. Defaults: `prices.upgrades.bur.1..3` remain 0; `requirements.upgrades.bur.1..3` default to -1. The buyer must configure positive costs and fixed player-level requirements. BÜR cannot be bought before both are configured. The third level also requires mine 9.
- Added `BurGeometry` pure helper and 5 JUnit tests verifying 2×2/3×3/5×5 coordinate counts, center presence, uniqueness, bounds, and unsupported sizes. Combined with 7 `AhPricingTest`, run `50782022619` passes 12 tests; plugin compile + reproducible pack check both succeed.
- Final artifacts from run 50782022619: JAR artifact `17430065708`, pack artifact `17429346704`. JAR SHA-256 `a7e2f46bfdc808450b2cf7eb59a69b0b975a409ece337cc0ef8f021405dfeaf5`. Pack SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`; pack SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- Runtime QA still mandatory on a backed-up Paper 1.20.1 world: verify visual face orientation for all four cardinal directions, mine borders/spawn side, all three size levels when available, item/XP/stats consistency, full storage fallback, no duplicates, and tick lag. No live server was modified.


## Progressive AH pricing, Magnet IV and EXP overflow fix — 21.12.2026
- Owner clarification: a 64-stack should cost strictly more than `64 × (2 × base unit price)`. Current formula: first item = `2B`; each later item adds `p% × B` to its unit price; stack total = `2*B*n + ceil(B*n*(n-1)*p/200)`, where `p` is percent points (1.0 means 1%).
- Default config is `ah.bulk-premium-percent-per-extra-item: 1.0`. Base=50,000 TM: quantity 1 → 100,000; 64 → 7,408,000; 65 → 7,540,000. Setting 0 restores the plain linear 2x-per-unit behavior. GUI and purchase use exactly the same `AhPricing.totalPrice` implementation; BigDecimal ceiling prevents fractional coins and rejects long overflow.
- `AhPricingTest` covers one item, 64/65, premium 0 / 2%, invalid premium, invalid amounts/prices, per-unit and total overflow, maximum representable amount.
- Magnet IV: collects allowed item entities to Warehouse; if full, inserts into inventory with snapshot rollback; only Very Rare+ with a positive base price may be sent to personal /ah; common resource entities remain on the ground if no space. It calls the same entity journal for AH.
- `ProgressionMath.saturatedAdd` guards current XP, total XP, and earned-XP stats from long overflow. 6 unit tests added.
- Final CI run `50783289306`, commit `6bfdc0512896e019302ee84dabd72768595927ba`: 21 JUnit tests pass (10+5+6), resource-pack reproducibility check and Paper 1.20.1 plugin compilation both passed.
- Current artifact IDs: JAR `17428639140`; resource pack `17428763936`. JAR SHA-256 `0daea8c75fe93e1736062ef9750f4d7af91a7e769cb5463744abacdedca9a884`; resource pack SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`; pack SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- Runtime tests still required: confirm actual fishing/mining drops, Magnet IV with each storage state, stack pricing in GUI and purchase, no duplicate pickup after restart, and lag with many entities. No live server data touched.


## AH delivery lock and fishing overflow follow-up — 21.12.2026
- `Core.isPendingAhClaimItem(ItemStack)` parses the item's PDC transaction ID and checks journal status PREPARED/PAID. GameService blocks movement, drag, hopper transfer, drop and use while paid journal not DELIVERED. Once finalized, the item can be used/moved normally.
- Fishing no longer deletes an allowed catch when Warehouse is full. It tries a complete random loot item in the player's storage inventory with snapshot rollback. If both destinations are full, cancels the fish event but preserves the original allowed catch entity on the ground; the player can pick it up after clearing space. The regular EntityPickup flow handles Warehouse/inventory delivery.
- Magnet IV now uses Warehouse → inventory → private AH (Very Rare+ only, positive base price); the entity journal records/removes the source item before finalizing. Common resources stay in world/inventory and are not sold via AH.
- XP, lifetime XP, earned-XP, and caught-fish counters use `ProgressionMath.saturatedAdd` to avoid signed-long wrap.
- Final code build run `50783640049`, source commit `9b7f60155622c73dec9641264e619cfda3ebae64`, compiled successfully and passed 21 tests. Resource-pack reproducibility check passed. Artifacts: plugin `17429258759`, pack `17429054277`.
- Final JAR SHA-256 `c1c9d8cf417e74e47d25169214d785695e3cd58e854f259cf01185ba54d19a48`. Pack SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`; SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- Manual Paper 1.20.1 runtime tests remain mandatory: full AH purchase/restart, claim lock and no duplicates; full fishing storage and item pickup; Magnet IV; BUR face orientation and full-storage; portal zones. Never install to live before full backup and explicit approval.


## Latest deployment-candidate build — 21.12.2026
- Build run `50784272773` success, source commit `2345661e19c7e4ccfea89a730ba23f48d01b2c1d`; plugin artifact `17428764834`, pack artifact `17430526291`.
- JAR SHA-256 `fd5e27034aa9212ba056cd427d519221475b547f3ce24a668273807356ff4596`; resource pack SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`, SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- 21 JUnit tests pass; Paper API 1.20.1 compilation and resource-pack reproducibility comparison pass.
- `mobs.enabled: false` is the default and cancels all new creature spawns globally; existing mobs are preserved.
- No Paper runtime or crash-recovery tests have yet been run. Never install on live without full backups. R8 one-time migration resets passes; test data retention on a copied world/data folder first.


## Same-material /ah merge and mob-spawn state — 21.12.2026
- Overflow records for the same player/material/base unit price are now consolidated into an existing stack up to 64. This applies to one-block-at-a-time mine-break overflow and to entity-pickup overflow. Distinct materials/prices stay separate.
- `AhPricing.maxMergeAmount` chooses the largest safe merge that remains inside the stack limit and whose progressive bulk price fits `long`. If no safe merge exists, incoming amount remains a separate lot.
- For base 50,000 TM and 1% surcharge per extra quantity step, 64 one-by-one identical blocks consolidate to one stack and cost 7,408,000 TM (more than 64 × 100,000 TM).
- Entity overflow remains journal-first. If the source entity is removed but the second save fails, the durable pending journal remains; startup reconciliation checks the source UUID and consolidates only once.
- Default `mobs.enabled: false` cancels new `CreatureSpawnEvent` entities in all worlds. It does not remove existing mobs already present in the world.
- Historical CI `50784685807` passed 25 tests; it is superseded by `50786409716`.
- Current CI `50786409716`: 29 tests; Paper API compile, resource pack `cmp`, manifest check and package ZIP integrity all passed.
- Current JAR SHA-256 is generated per exact build and is recorded in BUILD_VERIFICATION_R8.txt/SHA256SUMS.txt inside the matching install package.
- Runtime tests still required: 64-block merging from mining and pickup, pending-journal restart, no duplicate AH items, BÜR boundaries, storage fallbacks, and fishing. Do not install on live until an independent backup-based Paper test passes.


## PREPARED /ah transaction recovery and plugin-only test package — 21.12.2026
- `AhPurchaseRecovery.inspect` is the pure decision core for PREPARED buyback journal recovery: NOT_DEBITED when persisted balance equals before, DEBITED when equals after, CONFLICT for any other or invalid/nondecreasing journal amounts.
- `reconcileAhPurchases` uses this helper and refuses to retry or expose a conflicted transaction. This is safer than making a refund/restore decision from an IOException alone.
- Four unit tests cover not debited, debit committed, unexpected balance and invalid journal values. Total R8 CI tests now 29 (14 price/merge + 4 recovery + 5 geometry + 6 progression).
- Latest run `50785822288` on head `5364aa4898600de1b64585fb879c4999c6f986d1` passed build, tests, resource pack reproducibility and plugin-only package assembly.
- Package artifact `17429714931` includes `plugin/TerraMineCore-0.5.5-R8.jar`, `resource-pack/TerraMine-ResourcePack-R8.zip`, Russian safe install notes, checklist, handoff, README, generated BUILD_VERIFICATION and SHA256SUMS. No R7 installer/world replacement scripts included.
- Per-build plugin artifact checksum must be read from the matching BUILD_VERIFICATION_R8.txt and SHA256SUMS.txt; do not reuse hashes across separately-created JAR archives.
- Runtime validation, including true process interruption/file-system durability, must be performed on an isolated Paper 1.20.1 copy before live deployment. No live server was modified.


## Ambiguous filesystem-write anti-duplication audit — 21.12.2026
- Warehouse add now reloads `players.yml` after IOException and checks whether the expected post-add count persisted. It returns success only if durable state proves the quantity committed, avoiding restoration of the mined block after ambiguous success.
- Direct mined overflow creates its own journal entry; after initial durable commit it consolidates with same-material, same-base-price lots. If merge persistence fails, the separate durable lot remains available.
- Entity overflow reloads `lost.yml` after pending-journal IOException. If exact entity UUID and pending stack are durable, it removes the source entity and continues finalization.
- Warehouse AH purchase delivery reloads `players.yml` and returns success only if transaction marker is present.
- AH debit/PAID write recovery reloads both `balances.yml` and `lost.yml`; no blind refund or lot reset on IOException. `AhPurchaseRecovery.inspect(before,after,persisted)` returns NOT_DEBITED, DEBITED, or CONFLICT. Conflict holds the transaction for admin review; repeat buy is blocked.
- 4 JUnit tests cover the pure persisted-balance recovery decision. Full CI run `50785822288` passed 29 tests (14 pricing/merge, 4 recovery, 5 BÜR geometry, 6 progression), 0 failures/errors; Paper API 1.20.1 compilation and reproducible resource-pack `cmp` succeeded.
- Current JAR SHA-256 is generated per exact build and is recorded in BUILD_VERIFICATION_R8.txt/SHA256SUMS.txt inside the matching install package.
- Runtime file-I/O fault injection, power-loss simulation and Paper server crash/restart tests remain outstanding. CI unit tests cannot prove filesystem crash durability.


## Package rebuild after documentation synchronization — 21.12.2026
- Documentation/package verification CI `50786409716` assembled the plugin-only ZIP; subsequent package rebuilds are self-identifying through BUILD_VERIFICATION_R8.txt.
- Artifact IDs: plugin `17430858112`, resource pack `17431552547`, plugin-only package `17430883162`.
- Exact JAR SHA-256 is recorded per package in BUILD_VERIFICATION_R8.txt and SHA256SUMS.txt.
- Runtime Paper tests, true process-interruption durability tests and full anti-dupe QA have not been performed. No live server was modified.


Checksum handling note:
- Many earlier audit entries retain historical hashes for historical CI runs. They are not install instructions and must not be copied to the server.
- For any current package, only trust the JAR checksum generated inside that exact ZIP in `docs/`? Use `BUILD_VERIFICATION_R8.txt` and `SHA256SUMS.txt` at package root. The latest package's exact run ID, commit and hash are self-reported there.

## R9 handoff — 21.12.2026

Актуальная ветка разработки: `terramine-v2-r9-visual-admin-fixes`. Не переносить изменения на main и не устанавливать на live без отдельного согласования/runtime QA.

В R9 внесены:
- Persistent `/setspawn`; initial default spawn applies only once and migration preserves an existing non-default spawn.
- `/setvoidheight <Y>`; VOID recovery uses the configured Y threshold and saved world spawn. `/tmvoid on` now bypasses automatic recovery; `off` restores it.
- Owner/admin commands: `/tmlevel set|add <player> <level>`, `/tmbalance` aliases `/tmcoin` and `/tmcoins`, `/tmreset <player> <locations|coins|levels>`.
- `/tmreset locations` removes server-issued tools except the starter Earth shovel, clears unlocked mines/passes and restores Earth. It keeps money and level.
- Player tools no longer receive CustomModelData; resource pack removes custom tool texture files and writes vanilla item models. Keep non-tool GUI art from the base pack.
- Warehouse inventory has a dedicated 21-slot grid and contrasted border.
- Upgrade icons/descriptions for Magnet/BUR/Luck/Speed/Efficiency updated.
- Personal AH title and detail page changed into a return-book UI; removed separate «Цена», «Личный список» and «Твой личный список потерь» cards. Transaction and price logic is intentionally unchanged.
- Admin panel has a cleaner frame and controls for spawn/VOID.

Current R9 artifact outputs (built by CI after successful run): `TerraMineCore-0.5.6-R9.jar`, `TerraMine-ResourcePack-R9.zip`, `TerraMine-R9-Install-Package.zip`.

Do not claim gameplay verification from compilation. Required manual Paper 1.20.1 checks: spawn migration/respawn, VOID threshold and bypass, each admin command, inventory reset including offhand/legacy tools, resource-pack tool appearance on an actual client, warehouse pages/frame, each upgrade GUI and /ah book UI, restart persistence and AH anti-dupe.

## R10 — продолжение разработки
Рабочая ветка: terramine-v2-r10-menu-enchantments.
Версия: TerraMineCore 0.5.7-R10.
Не переносить изменения в main без отдельного решения владельца.

В R10 уже изменено:
- VOID: автоматический возврат срабатывает на высотах ниже порога, сам порог не может быть ниже Y=74.
- /setspawn сохраняет exact Location в config.yml, включая world, x/y/z, yaw/pitch. Команда разрешена только администратору/OP в игре; точка должна быть безопасной (твёрдый пол и два свободных блока). PlayerRespawnEvent применяет точку всем игрокам, включая OP. Обработчик падения в пустоту использует тот же Location.
- Для старого World Spawn без spawn-protection.location используется резервная позиция на один блок выше координаты World Spawn.
- Каталог /menu → Инструменты: Earth Iron Shovel (стартовый), Stone Iron Pickaxe, Logging Wooden Axe, Wool Shears, Hoe Netherite Hoe, Fishing Rod. Деревянная лопата TerraMine мигрирует в железную при авторизации. Обычные ванильные деревянные лопаты не затрагиваются.
- Пропуски и цены не утверждены автоматически: стартовая железная лопата бесплатна, Камень требует уровень 20; остальные требования/стоимости должны быть заполнены/подтверждены. Инструменты показываются только из текущего утверждённого набора.
- /menu → Прокачки оформлено в чёрно-золотой теме. У каждого уровня отображаются текущий уровень, следующий уровень, цена и требуемый уровень. Покупка заблокирована, когда цена или требуемый уровень не утверждены.
- БУР: визуальный предмет использует модель piston custom_model_data 20261270; корона таблицы лидеров использует golden_helmet custom_model_data 20261269. PNG-текстуры добавлены в ресурс-пак скрипт и строятся воспроизводимо.
- Кастомные эффекты Магнит, БУР, Поток опыта, Удача шахтёра и Искатель проверяют PDC на персональном активном инструменте. Power не покупается; Miner Luck требует конкретного шанса каждого уровня.
- /leaderboard reset <ник> скрывает профиль из всех трёх рейтингов; restore возвращает. Баланс/уровень/статистика не удаляются.
- /ah — одна страница личных предметов, без книжного оформления. Предметы и стоимость покупки сохраняют существующую логику личного выкупа; общего рынка между игроками нет.
- Файл для владельца: TERRAMINE_R10_ЦЕНЫ_И_УРОВНИ_НА_УТВЕРЖДЕНИЕ.txt. Не придумывать суммы.

Перед установкой:
1. Проверить завершение CI для HEAD R10. CI подтверждает компиляцию/тесты/ресурспак, но не полноценный Paper runtime.
2. Установить плагин в отдельную тестовую копию Paper 1.20.1. Не заменять live JAR, пока не выполнен ручной тест.
3. В тесте проверить OP /setspawn, обычного игрока, падение через Y<74, смену/смерть, миграцию старой лопаты, меню и /ah.
4. Загрузить новый TerraMine-ResourcePack-R10.zip через D.Mine, применить URL и новый SHA-1; не использовать хеш R9.
5. Только после ручного теста подготовить инсталляционный пакет. Не выдавать CI как runtime-проверку.
