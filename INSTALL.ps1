$ErrorActionPreference = "Stop"
$PackageRoot = Split-Path -Parent $MyInvocation.MyCommand.Path
Write-Host ""
Write-Host "TerraMine V2 R7 — Network + 7 шахт / Paper 1.20.1" -ForegroundColor Cyan
$Target = Read-Host "Путь к TerraMine-Test (пример: C:\Users\I-Denchik\Desktop\TerraMine-Test)"
if ([string]::IsNullOrWhiteSpace($Target)) { throw "Путь не указан." }
$Target = [Environment]::ExpandEnvironmentVariables($Target.Trim('"'))
$Target = [IO.Path]::GetFullPath($Target)
foreach ($required in @("server.properties","plugins","D.Mine")) {
    if (-not (Test-Path (Join-Path $Target $required))) { throw "Не найдена обязательная часть проекта: $required. Ничего не изменено." }
}
$NetworkMap = Join-Path $PackageRoot "payload\NetworkWorld"
foreach ($required in @("level.dat","level.dat_old","icon.png","region\r.0.0.mca")) {
    if (-not (Test-Path (Join-Path $NetworkMap $required))) { throw "В пакете не хватает NetworkWorld\$required." }
}
$Plugins = Join-Path $Target "plugins"
$CoreData = Join-Path $Plugins "TerraMineCore"
$LoaderData = Join-Path $Plugins "TerraMineWorldLoader"
$Dmine = Join-Path $Target "D.Mine"
foreach ($path in @($CoreData,$LoaderData)) {
    if (-not (Test-Path $path)) { New-Item -ItemType Directory -Force -Path $path | Out-Null }
}
# Stop only the actual Paper server process. A Minecraft client javaw.exe is allowed.
$Paper = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object {
    $_.Name -match '^java(w)?\.exe$' -and (
        $_.CommandLine -match '(?i)paper\.jar' -or
        $_.CommandLine -match 'org\.bukkit\.craftbukkit\.Main' -or
        $_.CommandLine -match 'io\.papermc\.paper\.Paper'
    )
}
if ($Paper) {
    $Paper | ForEach-Object { Write-Host ("Paper запущен, PID {0}" -f $_.ProcessId) -ForegroundColor Red }
    throw "Сначала штатно останови Paper через D.Mine. Клиент Minecraft установке не мешает."
}
$DmineProc = Get-CimInstance Win32_Process -ErrorAction SilentlyContinue | Where-Object {
    $_.Name -match '^python(w)?\.exe$' -and $_.CommandLine -match '(?i)D\.Mine.*app\.py'
}
if ($DmineProc) {
    $DmineProc | ForEach-Object { Write-Host ("D.Mine запущен, PID {0}" -f $_.ProcessId) -ForegroundColor Red }
    throw "Закрой панель D.Mine перед обновлением её файлов."
}
$Confirm = Read-Host "Сервер выключен. Будет заменён мир world, текущий уйдёт в резерв. Напиши YES"
if ($Confirm -cne "YES") { Write-Host "Отменено. Ничего не изменено."; exit 0 }

$Stamp = Get-Date -Format "yyyyMMdd-HHmmss-fff"
$BackupRoot = Join-Path $Target ("backups\TerraMine-R7-" + $Stamp)
New-Item -ItemType Directory -Force -Path $BackupRoot | Out-Null
$Last = Join-Path $Target "backups\LAST_TERRAMINE_R7_BACKUP.txt"
[IO.File]::WriteAllText($Last,$BackupRoot,[Text.UTF8Encoding]::new($false))
function Backup-File([string]$Path,[string]$RelativeName) {
    if (Test-Path -LiteralPath $Path) {
        $dst=Join-Path $BackupRoot $RelativeName
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
        Copy-Item -LiteralPath $Path -Destination $dst -Force
    }
}
function Backup-Directory([string]$Path,[string]$RelativeName) {
    if (Test-Path -LiteralPath $Path) {
        $dst=Join-Path $BackupRoot $RelativeName
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
        Copy-Item -LiteralPath $Path -Destination $dst -Recurse -Force
    }
}
function Write-Utf8NoBom([string]$Path,[string]$Content) {
    [IO.File]::WriteAllText($Path,$Content,[Text.UTF8Encoding]::new($false))
}
function Set-YamlBlock([string]$Text,[string]$Name,[string]$Block) {
    $pattern="(?ms)^"+[regex]::Escape($Name)+":[ \t]*\r?\n(?:[ \t].*(?:\r?\n|$))*"
    if ([regex]::IsMatch($Text,$pattern)) { return [regex]::Replace($Text,$pattern,$Block+"`r`n",1) }
    return $Text.TrimEnd()+"`r`n`r`n"+$Block+"`r`n"
}
$MovedWorld=$false
$FilesModified=$false
$World=Join-Path $Target "world"
$WorldBackup=Join-Path $BackupRoot "world"
$WorldStage=Join-Path $Target (".terramine-world-stage-"+$Stamp)
try {
    # Backup the entire old world by moving it; rollback can restore byte-for-byte.
    if (Test-Path $World) {
        Move-Item -LiteralPath $World -Destination $WorldBackup
        $MovedWorld=$true
    }
    # New stage contains only Network map data plus player/progression data retained from old world.
    New-Item -ItemType Directory -Force -Path $WorldStage | Out-Null
    Copy-Item -Path (Join-Path $NetworkMap "*") -Destination $WorldStage -Recurse -Force
    if ($MovedWorld) {
        foreach ($keep in @("playerdata","stats","advancements","data","datapacks","DIM-1","DIM1")) {
            $src=Join-Path $WorldBackup $keep
            if (Test-Path $src) {
                $dstKeep=Join-Path $WorldStage $keep
                New-Item -ItemType Directory -Force -Path $dstKeep | Out-Null
                $children=@(Get-ChildItem -LiteralPath $src -Force -ErrorAction SilentlyContinue)
                if ($children.Count -gt 0) { Copy-Item -Path (Join-Path $src "*") -Destination $dstKeep -Recurse -Force }
            }
        }
        foreach ($keepFile in @("uid.dat","paper-world.yml")) {
            $src=Join-Path $WorldBackup $keepFile
            if (Test-Path $src) { Copy-Item -LiteralPath $src -Destination (Join-Path $WorldStage $keepFile) -Force }
        }
    }
    Move-Item -LiteralPath $WorldStage -Destination $World

    # Backup current active plugin JARs and all files changed below.
    foreach ($pattern in @("TerraMineCore*.jar","TerraMineWorldLoader*.jar","TerraMineEnhancements*.jar")) {
        Get-ChildItem $Plugins -File -Filter $pattern -ErrorAction SilentlyContinue | ForEach-Object {
            Backup-File $_.FullName ("plugins\"+$_.Name)
        }
    }
    foreach ($rel in @(
        "plugins\TerraMineCore\config.yml","plugins\TerraMineCore\game.yml",
        "plugins\TerraMineCore\players.yml","plugins\TerraMineCore\transactions.yml",
        "plugins\TerraMineCore\balances.yml","plugins\TerraMineCore\history.yml",
        "plugins\TerraMineWorldLoader\config.yml","plugins\TerraMineWorldLoader\zones.yml",
        "server.properties","D.Mine\app.py","D.Mine\templates\app.html",
        "D.Mine\static\js\app.js","D.Mine\static\css\app.css",
        "D.Mine\README_TERRAMINE_PANEL_RU.txt"
    )) { Backup-File (Join-Path $Target $rel) $rel }
    foreach ($slug in @("terramine-network","terramine-store")) {
        Backup-Directory (Join-Path $Dmine ("websites\"+$slug)) ("D.Mine\websites\"+$slug)
    }
    Backup-Directory (Join-Path $Target "source\TerraMineCore-R7") "source\TerraMineCore-R7"
    Backup-Directory (Join-Path $Target "source\TerraMineCore-R6") "legacy\source\TerraMineCore-R6"
    $FilesModified=$true

    # Replace only TerraMine plugin JARs. All unrelated plugins remain untouched.
    foreach ($pattern in @("TerraMineCore*.jar","TerraMineWorldLoader*.jar","TerraMineEnhancements*.jar")) {
        Get-ChildItem $Plugins -File -Filter $pattern -ErrorAction SilentlyContinue | Remove-Item -Force
    }
    Copy-Item (Join-Path $PackageRoot "payload\plugins\TerraMineCore-0.5.4-R7.jar") (Join-Path $Plugins "TerraMineCore-0.5.4-R7.jar") -Force
    Copy-Item (Join-Path $PackageRoot "payload\plugins\TerraMineWorldLoader-2.0.2-Network.jar") (Join-Path $Plugins "TerraMineWorldLoader-2.0.2-Network.jar") -Force

    # Preserve the resource-pack URL/SHA and all unrelated Core settings.
    $CoreCfg=Join-Path $CoreData "config.yml"
    if (-not (Test-Path $CoreCfg)) {
        Copy-Item (Join-Path $PackageRoot "payload\source\TerraMineCore-R7\src\main\resources\config.yml") $CoreCfg -Force
    }
    $CoreText=Get-Content $CoreCfg -Raw
    $CoreText=Set-YamlBlock $CoreText "spawn-protection" "spawn-protection:`r`n  enabled: true`r`n  world: world`r`n  radius: 48`r`n  admin-interact-enabled: true"
    Write-Utf8NoBom $CoreCfg $CoreText

    $LoaderCfg=Join-Path $LoaderData "config.yml"
    if (-not (Test-Path $LoaderCfg)) { New-Item -ItemType File -Force -Path $LoaderCfg | Out-Null }
    $LoaderText=Get-Content $LoaderCfg -Raw -ErrorAction SilentlyContinue
    if ($null -eq $LoaderText) { $LoaderText="" }
    $LoaderText=Set-YamlBlock $LoaderText "map-cleanup" "map-cleanup:`r`n  enabled: false`r`n  completed: true"
    $LoaderText=Set-YamlBlock $LoaderText "world-border" "world-border:`r`n  center-x: 162.0`r`n  center-z: 122.0`r`n  size: 10000.0"
    if ($LoaderText -notmatch '(?m)^admin-interact-enabled:') { $LoaderText+="`r`nadmin-interact-enabled: true`r`n" }
    Write-Utf8NoBom $LoaderCfg $LoaderText
    Copy-Item (Join-Path $PackageRoot "payload\plugins\TerraMineWorldLoader\zones.yml") (Join-Path $LoaderData "zones.yml") -Force

    # Keep existing prices, UUID progress and transactions. Change only the selected base warehouse capacity.
    $GameCfg=Join-Path $CoreData "game.yml"
    if (-not (Test-Path $GameCfg)) { Copy-Item (Join-Path $PackageRoot "payload\plugins\TerraMineCore\game.yml") $GameCfg -Force }
    $GameText=Get-Content $GameCfg -Raw
    if ($GameText -match '(?m)^\s*base-slots\s*:') {
        $GameText=[regex]::Replace($GameText,'(?m)^([ \t]*base-slots[ \t]*:[ \t]*)\d+','${1}18',1)
    } else {
        $GameText=Set-YamlBlock $GameText "warehouse" "warehouse:`r`n  base-slots: 18`r`n  slots-per-level: 9`r`n  max-level: 10`r`n  regen-ticks: 6000"
    }
    Write-Utf8NoBom $GameCfg $GameText

    # Keep server on the exact world folder.
    $PropsFile=Join-Path $Target "server.properties"
    $Props=Get-Content $PropsFile -Raw
    if ($Props -match '(?m)^level-name=') { $Props=[regex]::Replace($Props,'(?m)^level-name=.*$','level-name=world',1) }
    else { $Props+="`r`nlevel-name=world`r`n" }
    Write-Utf8NoBom $PropsFile $Props

    # Update D.Mine UI and its two curated websites. Keep DB, instance, keys and .venv untouched.
    $DMPayload=Join-Path $PackageRoot "payload\D.Mine"
    foreach ($rel in @("app.py","templates\app.html","static\js\app.js","static\css\app.css","README_TERRAMINE_PANEL_RU.txt")) {
        $src=Join-Path $DMPayload $rel; $dst=Join-Path $Dmine $rel
        New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
        Copy-Item $src $dst -Force
    }
    $Websites=Join-Path $Dmine "websites"
    New-Item -ItemType Directory -Force -Path $Websites | Out-Null
    foreach ($slug in @("terramine-network","terramine-store")) {
        $src=Join-Path $DMPayload ("websites\"+$slug); $dst=Join-Path $Websites $slug
        if (Test-Path $dst) { Remove-Item $dst -Recurse -Force }
        Copy-Item $src $dst -Recurse -Force
    }

    $LegacySource=Join-Path $Target "source\TerraMineCore-R6"
    if (Test-Path $LegacySource) { Remove-Item -LiteralPath $LegacySource -Recurse -Force }
    $SourceTarget=Join-Path $Target "source\TerraMineCore-R7"
    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $SourceTarget) | Out-Null
    if (Test-Path $SourceTarget) { Remove-Item $SourceTarget -Recurse -Force }
    Copy-Item (Join-Path $PackageRoot "payload\source\TerraMineCore-R7") $SourceTarget -Recurse -Force

    $Last=Join-Path $Target "backups\LAST_TERRAMINE_R7_BACKUP.txt"
    Write-Utf8NoBom $Last $BackupRoot
    $Report=@"
TerraMine V2 R7 installed.
Backup: $BackupRoot
Active map folder: world
Network spawn: 162 135 122
Expected gold marker below spawn: 162 134 122
Core: TerraMineCore 0.5.4-R7
WorldLoader: TerraMineWorldLoader 2.0.2-Network
Map: exact 1.20.1 Network + 7 Shafts map included in this package
Preserved: complete old world backup; playerdata/stats/advancements/data/datapacks/uid.dat/paper-world.yml; all other plugins; D.Mine instance/database/keys/.venv; resource pack URL/SHA; existing game price values and UUID progression.
Not configured: portal destination coordinates (waiting for owner); economy prices (zero until approved); donation payment/automatic rank delivery.
"@
    Write-Utf8NoBom (Join-Path $BackupRoot "INSTALL_REPORT.txt") $Report
    Write-Host ""
    Write-Host "R7 установлен. Резервная копия: $BackupRoot" -ForegroundColor Green
    Write-Host "Проверь карту: на спавне 162 135 122, блок-маркер под ним 162 134 122."
    Write-Host "Затем D.Mine -> сервер -> /menu. Порталы ещё не назначены."
}
catch {
    Write-Host ("ОШИБКА: "+$_.Exception.Message) -ForegroundColor Red
    # If file deployment had begun, restore every touched plugin, config, D.Mine file,
    # curated website and source directory from the just-created backup.
    if ($FilesModified -and (Test-Path $BackupRoot)) {
        try {
            foreach ($pattern in @("TerraMineCore*.jar","TerraMineWorldLoader*.jar","TerraMineEnhancements*.jar")) {
                Get-ChildItem $Plugins -File -Filter $pattern -ErrorAction SilentlyContinue | Remove-Item -Force
            }
            $oldJars=Join-Path $BackupRoot "plugins"
            if (Test-Path $oldJars) {
                Get-ChildItem $oldJars -File -Filter "*.jar" -ErrorAction SilentlyContinue |
                    ForEach-Object { Copy-Item -LiteralPath $_.FullName -Destination $Plugins -Force }
            }
            $restoreFiles=@(
                "plugins\TerraMineCore\config.yml","plugins\TerraMineCore\game.yml",
                "plugins\TerraMineCore\players.yml","plugins\TerraMineCore\transactions.yml",
                "plugins\TerraMineCore\balances.yml","plugins\TerraMineCore\history.yml",
                "plugins\TerraMineWorldLoader\config.yml","plugins\TerraMineWorldLoader\zones.yml",
                "server.properties","D.Mine\app.py","D.Mine\templates\app.html",
                "D.Mine\static\js\app.js","D.Mine\static\css\app.css",
                "D.Mine\README_TERRAMINE_PANEL_RU.txt"
            )
            foreach ($rel in $restoreFiles) {
                $src=Join-Path $BackupRoot $rel
                $dst=Join-Path $Target $rel
                if (Test-Path -LiteralPath $src) {
                    New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
                    Copy-Item -LiteralPath $src -Destination $dst -Force
                } elseif (Test-Path -LiteralPath $dst) {
                    Remove-Item -LiteralPath $dst -Force
                }
            }
            foreach ($slug in @("terramine-network","terramine-store")) {
                $src=Join-Path $BackupRoot ("D.Mine\websites\"+$slug)
                $dst=Join-Path $Dmine ("websites\"+$slug)
                if (Test-Path -LiteralPath $src) {
                    if (Test-Path -LiteralPath $dst) { Remove-Item -LiteralPath $dst -Recurse -Force }
                    Copy-Item -LiteralPath $src -Destination $dst -Recurse -Force
                } elseif (Test-Path -LiteralPath $dst) {
                    Remove-Item -LiteralPath $dst -Recurse -Force
                }
            }
            $legacySrc=Join-Path $BackupRoot "legacy\source\TerraMineCore-R6"
            $legacyDst=Join-Path $Target "source\TerraMineCore-R6"
            if (Test-Path -LiteralPath $legacySrc) {
                if (Test-Path -LiteralPath $legacyDst) { Remove-Item -LiteralPath $legacyDst -Recurse -Force }
                New-Item -ItemType Directory -Force -Path (Split-Path -Parent $legacyDst) | Out-Null
                Copy-Item -LiteralPath $legacySrc -Destination $legacyDst -Recurse -Force
            }
            $src=Join-Path $BackupRoot "source\TerraMineCore-R7"
            $dst=Join-Path $Target "source\TerraMineCore-R7"
            if (Test-Path -LiteralPath $src) {
                if (Test-Path -LiteralPath $dst) { Remove-Item -LiteralPath $dst -Recurse -Force }
                New-Item -ItemType Directory -Force -Path (Split-Path -Parent $dst) | Out-Null
                Copy-Item -LiteralPath $src -Destination $dst -Recurse -Force
            } elseif (Test-Path -LiteralPath $dst) {
                Remove-Item -LiteralPath $dst -Recurse -Force
            }
            Write-Host "Файлы плагинов, D.Mine и исходники автоматически восстановлены." -ForegroundColor Yellow
        } catch {
            Write-Host ("Автоматический откат файлов не завершён: "+$_.Exception.Message) -ForegroundColor Red
            Write-Host "Используй ROLLBACK.bat и резервную папку, указанную выше." -ForegroundColor Yellow
        }
    }
    if ($MovedWorld -and (Test-Path $WorldBackup)) {
        if (Test-Path $World) {
            $failedWorld=Join-Path $Target (".terramine-world-failed-"+$Stamp)
            Move-Item -LiteralPath $World -Destination $failedWorld
        }
        Move-Item -LiteralPath $WorldBackup -Destination $World
        Write-Host "Старый мир автоматически возвращён; неудачная новая папка сохранена отдельно." -ForegroundColor Yellow
    }
    if (Test-Path $WorldStage) { Remove-Item $WorldStage -Recurse -Force -ErrorAction SilentlyContinue }
    throw
}
