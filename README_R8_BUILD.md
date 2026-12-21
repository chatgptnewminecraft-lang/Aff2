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
