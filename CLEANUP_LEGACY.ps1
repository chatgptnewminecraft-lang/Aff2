$ErrorActionPreference="Stop"
$Target=Read-Host "Путь к TerraMine-Test"
$Target=[Environment]::ExpandEnvironmentVariables($Target.Trim('"'))
$Target=[IO.Path]::GetFullPath($Target)
$Network=Join-Path $Target "D.Mine\websites\terramine-network\index.html"
$Store=Join-Path $Target "D.Mine\websites\terramine-store\index.html"
if (-not (Test-Path $Network) -or -not (Test-Path $Store)) {
    throw "Сначала установи R7 и проверь обе витрины в D.Mine."
}
Write-Host "Будут перемещены только старые дубли исходных сайтов:" -ForegroundColor Yellow
Write-Host " - TerraMineSite"
Write-Host " - TerraMine_Donate_Site"
Write-Host "Актуальные сайты в D.Mine\websites\ не трогаются."
Write-Host "Миры, плагины, D.Mine instance, .venv, база, ключи и ресурспак не затрагиваются."
$confirm=Read-Host "Введи MOVE для перемещения старых папок в backups"
if ($confirm -cne "MOVE") { Write-Host "Отменено."; exit 0 }
$dest=Join-Path $Target ("backups\TerraMine-LegacySites-"+(Get-Date -Format "yyyyMMdd-HHmmss"))
New-Item -ItemType Directory -Force -Path $dest | Out-Null
foreach ($name in @("TerraMineSite","TerraMine_Donate_Site")) {
    $src=Join-Path $Target $name
    if (Test-Path $src) { Move-Item -LiteralPath $src -Destination (Join-Path $dest $name) }
}
Write-Host "Старые дубли перемещены в: $dest" -ForegroundColor Green
