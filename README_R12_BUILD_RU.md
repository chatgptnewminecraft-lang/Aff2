# TerraMine V2 R12 — сборка и передача
Plugin: TerraMineCore 0.5.9-R12
Resource pack: TerraMine-ResourcePack-R12.zip
Runtime target: Paper 1.20.1 / Java 21
Development branch: terramine-v2-r12-full-gameplay

В этом релизе общий маршрут доставки ресурсов, привязка Magnet/BUR/Miner Luck к складу, новая сетка /ah, переработанное меню прокачек, скрытые будущие инструменты, metric leaderboard reset, обновлённая /adminpanel и диагностика предпросмотра сайтов D.Mine.

Пакет:
- plugin/TerraMineCore-0.5.9-R12.jar
- resource-pack/TerraMine-ResourcePack-R12.zip
- docs/R12_HANDOFF_CHECKLIST_RU.md
- docs/TERRAMINE_R12_PRICE_AND_LEVEL_APPROVAL_RU.txt
- docs/INSTALL_NOTES_R12_RU.txt
- docs/TERRAMINE_R12_CHECKLIST_RU.pdf
- docs/BUILD_VERIFICATION_R12.txt
- docs/SHA256SUMS.txt

Честные ограничения:
- GitHub CI does not start Paper or verify Bukkit event ordering.
- Screenshots from live Minecraft 1.20.1 are not included until runtime QA is performed.
- Resource-pack URL is still configured by D.Mine; the ZIP is not live/public automatically.
- Payment provider and automatic donate rank delivery remain disabled.
- Prices and progression levels remain owner approval inputs.
- The 2/4/6/8/10% Miner Luck chances are provisional draft values, not approved balance.

Следующий ИИ: сначала читать R12_HANDOFF_CHECKLIST_RU.md. Продолжать в текущей ветке или создать новую от HEAD; не изменять main. После каждого изменения обновлять checklist, сразу выполнять unit/build checks, не отмечать runtime QA до реального теста Paper.


R12 anti-duplicate pickup refinement:
- World item pickups are written to the warehouse together with a global entity-UUID receipt in the same atomic players.yml write.
- Re-processing the same entity after restart or by a different player must not grant the stack a second time.
- Existing credited entities are removed when their chunk loads and when a player authenticates in a loaded world.
- Magnet IV uses the same entity receipt when sending an item to the warehouse. For inventory fallback it leaves the final pickup to Bukkit's native event to avoid a manual inventory-save/entity-remove crash window.
- Personal /ah overflow lookup also reuses the world entity UUID, so a retried entity does not create a second lot.
- Runtime crash/restart tests for these cases remain mandatory.


D.Mine package contents:
- The install ZIP includes `dmine/websites/terramine-network` and `dmine/websites/terramine-store` with their preview assets and site manifests.
- The build validates the copied D.Mine bundle and both bundled site folders from inside the extracted package before checksums and ZIP creation.
- During installation, preserve existing `websites/` content: back it up and merge only missing site folders/files; do not overwrite user changes.
- The CI Flask smoke test may create a temporary `dmine/instance/` database/session key and Python bytecode; the packaging step removes these before checksums and fails if any SQLite/session-key/pyc artifacts remain.
Latest gameplay-code CI verification: #235 (commit `3e997030a31bab753856ff8099c3e55e0afa57d3`), 38 tests passed; the package copy contains both D.Mine preview sites and passes all SHA256SUMS checks. Fishing cast/catch is restricted to the fishing mine area, player hooking is cancelled, and the `fishing` portal routes to a validated dry landing with an OP `/tmfishroad setspawn` override.ntains both preview sites and passes all SHA256SUMS checks. Fishing cast/catch is restricted to the fishing mine area and hooking another player is cancelled. The build removes Flask-generated `instance/`, `runtime/`, `session.key` and Python bytecode before zipping.

R12.3 fishing guard: cast/catch require both the player and fishing hook to remain inside the fishing region; `CAUGHT_ENTITY` hooking a player is cancelled. Pure policy unit tests cover zone, tool/mode and operator rules. Paper multiplayer runtime testing remains required.


Fishing entry point (R12.4): entering the portal with ID `fishing` routes directly to the configured safe pad in the fishing mine, not to the generic portal target. The default `world` landing is `289.5 110 6.5` (facing west), verified against the supplied map snapshot: solid stone-brick floor with two air blocks above and adjacent to the pond. OP can stand at another safe spot inside the fishing mine and run `/tmfishroad setspawn` to update the target. Set `fishing.entry.auto-teleport: false` to use the normal portal destination.

The final documentation and install archive are rebuilt by the same CI workflow after README/handoff updates; the exact package run, source commit, unit-test count and JAR hash are recorded in the root `BUILD_VERIFICATION_R12.txt` inside the ZIP.

The paired return portal (ID `fishing_return`) now tracks the currently configured `fishing.entry` landing pad dynamically. Changing the pad with `/tmfishroad setspawn` therefore moves the return trigger with it; no stale source coordinates need manual re-binding. This remains subject to Paper runtime QA.
