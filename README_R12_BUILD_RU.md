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
