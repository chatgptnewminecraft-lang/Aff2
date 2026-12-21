$ErrorActionPreference="Stop"
$Target=Read-Host "Путь к TerraMine-Test"
$Target=[Environment]::ExpandEnvironmentVariables($Target.Trim('"'))
$Target=[IO.Path]::GetFullPath($Target)
$checks=[System.Collections.Generic.List[object]]::new()
function Check([string]$Name,[bool]$Ok,[string]$Detail) {
    $checks.Add([pscustomobject]@{Check=$Name;Status=if($Ok){"OK"}else{"FAIL"};Detail=$Detail})
}
$props=Join-Path $Target "server.properties"
$level=""
if (Test-Path $props) {
    $line=Get-Content $props | Where-Object { $_ -match '^level-name=' } | Select-Object -First 1
    if ($line) { $level=$line.Substring("level-name=".Length) }
}
Check "server.properties" (Test-Path $props) $props
Check "level-name=world" ($level -eq "world") ("value="+$level)
$world=Join-Path $Target "world"
Check "Network level.dat" (Test-Path (Join-Path $world "level.dat")) (Join-Path $world "level.dat")
$region=Join-Path $world "region\r.0.0.mca"
Check "Network region" (Test-Path $region) $region
$regionHash=if(Test-Path $region){(Get-FileHash $region -Algorithm SHA256).Hash.ToLowerInvariant()}else{""}
Check "Exact Network map hash" ($regionHash -eq "13281050319106b80d5af0d13a38571d47e1b73f70aa7b654c941c7bcbf51326") $regionHash
$core=Join-Path $Target "plugins\TerraMineCore-0.5.4-R7.jar"
$loader=Join-Path $Target "plugins\TerraMineWorldLoader-2.0.2-Network.jar"
Check "Core 0.5.4-R7" (Test-Path $core) $core
Check "WorldLoader Network" (Test-Path $loader) $loader
$companion=@(Get-ChildItem (Join-Path $Target "plugins") -Filter "TerraMineEnhancements*.jar" -File -ErrorAction SilentlyContinue)
Check "No duplicate menu companion" ($companion.Count -eq 0) "TerraMineEnhancements JARs=$($companion.Count)"
$pluginYml=""
if (Test-Path $core) {
    Add-Type -AssemblyName System.IO.Compression.FileSystem
    $z=[IO.Compression.ZipFile]::OpenRead($core)
    try { $entry=$z.GetEntry("plugin.yml"); if ($entry) { $reader=[IO.StreamReader]::new($entry.Open()); try{$pluginYml=$reader.ReadToEnd()}finally{$reader.Dispose()} } }
    finally {$z.Dispose()}
}
Check "Command /menu" ($pluginYml -match '(?m)^\s+menu:') "plugin.yml"
Check "Command /tmfishroad" ($pluginYml -match '(?m)^\s+tmfishroad:') "plugin.yml"
Check "Command /tmfinder" ($pluginYml -match '(?m)^\s+tmfinder:') "plugin.yml"
$deathSource=Join-Path $Target "source\TerraMineCore-R7\src\main\java\ru\terramine\core\TerraMineGameService.java"
$deathText=if(Test-Path $deathSource){Get-Content $deathSource -Raw}else{""}
Check "Protected items survive death" ($deathText -match 'public void onDeath\(PlayerDeathEvent e\)') $deathSource
Check "Hoe supports Silk Touch when compatible" ($deathText -match 'SILK_TOUCH\.canEnchantItem\(item\)') $deathSource
Check "Earth mine excludes grass block" ($deathText -notmatch 'add\(earth,Rarity\.COMMON,Material\.DIRT,Material\.GRASS_BLOCK') $deathSource
$game=Join-Path $Target "plugins\TerraMineCore\game.yml"
$gameText=if(Test-Path $game){Get-Content $game -Raw}else{""}
Check "Warehouse base 18" ($gameText -match '(?m)^\s*base-slots:\s*18\s*$') $game
$zones=Join-Path $Target "plugins\TerraMineWorldLoader\zones.yml"
$zonesText=if(Test-Path $zones){Get-Content $zones -Raw}else{""}
Check "Seven mine zones" ((@("mine_earth:","mine_stone:","mine_depths:","mine_logging:","mine_wool:","mine_hoe:","mine_fishing:") | Where-Object {$zonesText.Contains($_)}).Count -eq 7) $zones
$panel=Join-Path $Target "D.Mine\app.py"
Check "D.Mine present" (Test-Path $panel) $panel
Check "Network site present" (Test-Path (Join-Path $Target "D.Mine\websites\terramine-network\index.html")) "D.Mine\websites\terramine-network"
Check "Store site present" (Test-Path (Join-Path $Target "D.Mine\websites\terramine-store\index.html")) "D.Mine\websites\terramine-store"
$oldworld=@(Get-ChildItem (Join-Path $Target "backups") -Directory -Filter "TerraMine-R7-*" -ErrorAction SilentlyContinue | Where-Object {Test-Path (Join-Path $_.FullName "world")})
Check "Old world backup exists" ($oldworld.Count -gt 0) "Backups with world=$($oldworld.Count)"
$checks | Format-Table -AutoSize
if (@($checks | Where-Object {$_.Status -eq "FAIL"}).Count -gt 0) { exit 1 }
Write-Host "Структурная проверка завершена. Работу команд и визуальный вид всё равно нужно проверить запуском Paper 1.20.1." -ForegroundColor Green
