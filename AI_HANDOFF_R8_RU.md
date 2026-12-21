# TerraMine V2 R8 — handoff

Work only on branch `terramine-v2-r8-development`; do not push directly to `main`.
Target: Paper 1.20.1; Java 21 runtime; Maven release 17.

Owner decisions:
- Network hub + 7 mines in one world.
- New spawn coordinates: 162 77 132 (not old R7 162 135 122).
- TM economy, 10 warehouse levels, progression retained.
- Earth shovel must not have Unbreaking III or Silk Touch.
- Personal tools/resources protected from drop/transfer; exact message: `Невозможно выбросить/передать данный предмет.`
- Mine blocks/tools only according to owner TXT lists. The TXT lists are not inside this R7 update ZIP.
- `/tmfishroad` should issue the personalized fishing rod; fishing catches only approved TXT items; junk only gives TM compensation.
- Custom enchantments purchased in upgrades, with server-side effects and PDC/lore; no vanilla enchanting table.
- Unknown next mine: question-mark barrier, hide its price/level until previous mine opens.
- `/ah` should be FunTime-like, not lost-item recovery.
- D.Mine manages server and public donation site; keep panel localhost-only.
- New resource pack must be uploaded/applied in D.Mine.
- Do not invent prices or junk reward. Keep economy transactions disabled until owner approves numbers.

R7 errors to avoid:
1. `/ah` opens lost-item recovery.
2. `/tmfishroad` only toggled mode.
3. Earth shovel got Unbreaking III + Silk Touch.
4. OP bypassed personal-tool drop protection.
5. Pickup event cancelled resource pickups, no warehouse transfer.
6. `blocks-mined` double increment.
7. Junk fish could grant random loot and TM.
8. Stats visible in main menu lore.
9. Admin spawn interact toggle did not allow break/place.
10. Portal had no pass gate.
11. GameService menu helper omitted CustomModelData.
12. AdminPanel button commands are missing.
13. R7 install uses old spawn coords.
14. Donate site is a demo; payments/rank granting are not active.
15. Price values in game.yml are all 0.

R8 source project is under `TerraMineCore-R8/`. This first stage is a source copy + build pipeline only. No plugin modifications are claimed until the next R8 commit is compiled and tested.
