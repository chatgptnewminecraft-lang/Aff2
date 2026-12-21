$ErrorActionPreference="Stop"
$Target=Read-Host "Путь к TerraMine-Test"
$Target=[Environment]::ExpandEnvironmentVariables($Target.Trim('"'))
$Target=[IO.Path]::GetFullPath($Target)
$Last=Join-Path $Target "backups\LAST_TERRAMINE_R7_BACKUP.txt"
if (-not (Test-Path $Last)) { throw "Не найден LAST_TERRAMINE_R7_BACKUP.txt" }
$Backup=(Get-Content $Last -Raw).Trim()
if (-not (Test-Path $Backup)) { throw "Резервная папка не найдена: $Backup" }
$Paper=Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object {
    $_.Name -match '^java(w)?\.exe$' -and ($_.CommandLine -match '(?i)paper\.jar' -or $_.CommandLine -match 'org\.bukkit\.craftbukkit\.Main' -or $_.CommandLine -match 'io\.papermc\.paper\.Paper')
}
if ($Paper) { throw "Сначала штатно останови Paper через D.Mine." }
$DmineProc=Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object {
    $_.Name -match '^python(w)?\.exe$' -and $_.CommandLine -match '(?i)D\.Mine.*app\.py'
}
if ($DmineProc) { throw "Закрой D.Mine перед откатом." }
$Confirm=Read-Host "Откатить установку R7 по резервной копии $Backup ? Напиши ROLLBACK"
if ($Confirm -cne "ROLLBACK") { Write-Host "Отменено."; exit 0 }
$World=Join-Path $Target "world"
$WorldBackup=Join-Path $Backup "world"
if (Test-Path $World) {
    $Current=Join-Path $Target ("backups\world-after-R7-rollback-"+(Get-Date -Format "yyyyMMdd-HHmmss"))
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $Current) | Out-Null
    Move-Item -LiteralPath $World -Destination $Current
}
if (Test-Path $WorldBackup) { Move-Item -LiteralPath $WorldBackup -Destination $World }
$Plugins=Join-Path $Target "plugins"
foreach ($pattern in @("TerraMineCore*.jar","TerraMineWorldLoader*.jar","TerraMineEnhancements*.jar")) {
    Get-ChildItem $Plugins -File -Filter $pattern -ErrorAction SilentlyContinue | Remove-Item -Force
}
$OldJars=Join-Path $Backup "plugins"
if (Test-Path $OldJars) {
    Get-ChildItem $OldJars -File -Filter "*.jar" | ForEach-Object { Copy-Item $_.FullName $Plugins -Force }
}
$RestoreList=@(
"plugins\TerraMineCore\config.yml","plugins\TerraMineCore\game.yml",
"plugins\TerraMineCore\players.yml","plugins\TerraMineCore\transactions.yml",
"plugins\TerraMineCore\balances.yml","plugins\TerraMineCore\history.yml",
"plugins\TerraMineWorldLoader\config.yml","plugins\TerraMineWorldLoader\zones.yml",
"server.properties","D.Mine\app.py","D.Mine\templates\app.html",
"D.Mine\static\js\app.js","D.Mine\static\css\app.css","D.Mine\README_TERRAMINE_PANEL_RU.txt"
)
foreach ($rel in $RestoreList) {
    $src=Join-Path $Backup $rel
    if (Test-Path $src) {
        $dst=Join-Path $Target $rel
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
        Copy-Item $src $dst -Force
    } elseif (Test-Path $dst) {
        Remove-Item $dst -Force
    }
}
foreach ($slug in @("terramine-network","terramine-store")) {
    $src=Join-Path $Backup ("D.Mine\websites\"+$slug)
    $dst=Join-Path $Target ("D.Mine\websites\"+$slug)
    if (Test-Path $src) {
        if (Test-Path $dst) { Remove-Item $dst -Recurse -Force }
        Copy-Item $src $dst -Recurse -Force
    } elseif (Test-Path $dst) {
        Remove-Item $dst -Recurse -Force
    }
}
$legacySourceBackup=Join-Path $Backup "legacy\source\TerraMineCore-R6"
$legacySourceTarget=Join-Path $Target "source\TerraMineCore-R6"
if (Test-Path $legacySourceBackup) {
    if (Test-Path $legacySourceTarget) { Remove-Item $legacySourceTarget -Recurse -Force }
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $legacySourceTarget) | Out-Null
    Copy-Item $legacySourceBackup $legacySourceTarget -Recurse -Force
}
$sourceBackup=Join-Path $Backup "source\TerraMineCore-R7"
$sourceTarget=Join-Path $Target "source\TerraMineCore-R7"
if (Test-Path $sourceBackup) {
    if (Test-Path $sourceTarget) { Remove-Item $sourceTarget -Recurse -Force }
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $sourceTarget) | Out-Null
    Copy-Item $sourceBackup $sourceTarget -Recurse -Force
} elseif (Test-Path $sourceTarget) {
    Remove-Item $sourceTarget -Recurse -Force
}
Write-Host "Откат выполнен. Старый мир и сохранённые файлы восстановлены." -ForegroundColor Green
Write-Host "Текущий мир R7 оставлен в backups\world-after-R7-rollback-*."
