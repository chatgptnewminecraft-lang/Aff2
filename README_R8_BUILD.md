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
- Actions run `50784685807`: success; 25 JUnit tests; Paper API 1.20.1 compile and resource-pack `cmp` reproducibility pass.
- JAR SHA-256 `ee1b78f6c2113d8ed07f6113bfddd151dd99a7b054fec192e5a60824572565f4`.
- Pack SHA-1 `86dd6a41bf44c97c7fee613b1c9963d07b8bb38a`; SHA-256 `1fe553ad2c5434a87e14aac4a45108a68c3bd6047d14dbe8909cf2ac6f625cd7`.
- Personal AH merges matching overflow blocks up to 64 items; first item = 2× base, later items carry progressive surcharge.
- New mob spawning disabled by default (`mobs.enabled: false`).
- Test on a backed-up Paper copy; do not use the older R7 world-replacement installer as a plugin-only update.


## Latest verified package — run 50785822288
- 29 unit tests passed (AhPricing 14, AhPurchaseRecovery 4, BurGeometry 5, ProgressionMath 6).
- Paper API 1.20.1 compilation and byte-for-byte resource pack reproducibility passed.
- Plugin-only package artifact includes JAR/resource pack/docs/checksums; it excludes R7 installers that replace the world.
- JAR SHA-256: `fe4f424d59951a9f7d7d75ecdf6ea2dc46d115fb93f1a75bcca95a051a44d3a4`.
- Runtime Paper QA still required.
