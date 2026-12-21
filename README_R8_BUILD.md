# TerraMine V2 R8

This branch is the development branch for Paper 1.20.1. The source branch `main` is unchanged.

## Build artifacts
The GitHub Actions workflow produces:
- `TerraMineCore-0.5.5-R8` — compiled plugin JAR.
- `TerraMine-ResourcePack-R8` — verified Minecraft Java 1.20.1 resource-pack ZIP.

The resource-pack builder starts from `TerraMine-ResourcePack.zip` and adds the missing models for the actual server tool materials: wooden shovel, wooden axe and netherite hoe. It also adds the question-mark icon for the next locked mine. The script verifies ZIP CRCs, `pack.mcmeta` format 15 and the item-model JSON files.

## Apply with D.Mine
1. Stop Paper from D.Mine.
2. Open the Resource Pack section and upload `TerraMine-ResourcePack-R8.zip`.
3. Create/check the HTTPS download link.
4. Apply the pack with acceptance required.
5. Start Paper from D.Mine and verify that the uploaded ZIP, SHA-1 and server.properties match.

Do not run two Paper instances at once. Do not copy the plugin into the live server until a current D.Mine backup is confirmed.

## Runtime caveat
A successful GitHub Actions build checks compilation only. Portal regions, menu interactions, warehouse transfer, fishing, pass migration and anti-duplication still require live Paper 1.20.1 tests before replacing the current plugin.


## Current final build (2026-12-21)
- GitHub Actions run `50785822288`: source build SUCCESS; 29 unit tests (14 AhPricing, 4 AhPurchaseRecovery, 5 BurGeometry, 6 ProgressionMath); 0 failures/errors.
- Paper API 1.20.1 plugin compilation succeeded; resource-pack rebuilt twice and byte-for-byte comparison (`cmp`) succeeded.
- Exact plugin JAR SHA-256 is generated per build in BUILD_VERIFICATION_R8.txt and SHA256SUMS.txt.
- Resource-pack SHA-1: `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`; SHA-256: `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- Personal /ah buyback is private to each player. First item is 2× base; each subsequent item adds the configured progressive premium (default +1% of base per quantity step). Base 50,000 TM: 64 items cost 7,408,000 TM.
- BÜR menu/control is implemented (2×2 / 3×3 / 5×5); 5×5 remains gated until mine 9 exists, and BÜR purchases remain gated until owner-set costs and required player levels are configured.
- Magnet IV uses Warehouse → inventory → personal /ah (Very Rare+ only); EXP counters saturate safely; ambiguous AH/warehouse I/O writes are reconciled from persisted YAML before retry/rollback.
- New mob spawning disabled by default (`mobs.enabled: false`); existing mobs are preserved.
- CI tests do not replace runtime Paper QA. Test on a copied, backed-up Paper server; do not use the older R7 world-replacement installer as a plugin-only update.


## Verified plugin-only package
- The current package report contains the exact CI run ID and source commit; it records 29 unit tests (AhPricing 14, AhPurchaseRecovery 4, BurGeometry 5, ProgressionMath 6).
- Paper API 1.20.1 compilation and byte-for-byte resource pack reproducibility passed.
- Plugin-only package artifact includes JAR/resource pack/docs/checksums; it excludes R7 installers that replace the world.
- Exact JAR SHA-256 is generated per build in BUILD_VERIFICATION_R8.txt and SHA256SUMS.txt.
- Runtime Paper QA still required.


The exact package run ID, source commit, JAR SHA-256 and unit-test counts are generated in BUILD_VERIFICATION_R8.txt inside each package. Use that report and the matching SHA256SUMS.txt; do not copy old JAR hashes from earlier build logs.


The plugin-only package is rebuilt whenever code or docs change. Its exact CI run/commit and test counts are generated in BUILD_VERIFICATION_R8.txt; verify every packaged file with SHA256SUMS.txt.

## TerraMine V2 R10
- Branch: terramine-v2-r10-menu-enchantments
- Plugin version: 0.5.7-R10
- Resource pack: TerraMine-ResourcePack-R10.zip
- Installer: TerraMine-R10-Install-Package.zip
- R10 adds the owner-approved iron earth shovel migration, full tool catalogue, redesigned upgrades/AH, crown leaderboard icon, drill custom model, custom enchantment PDC effects, persistent safe spawn, and minimum VOID threshold Y=74.
- Price and progression approval sheet: TERRAMINE_R10_ЦЕНЫ_И_УРОВНИ_НА_УТВЕРЖДЕНИЕ.txt
- Runtime Paper QA is still required even after the GitHub Actions workflow succeeds.
