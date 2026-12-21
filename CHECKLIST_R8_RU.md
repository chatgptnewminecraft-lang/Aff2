# TerraMine V2 R8 — проверочный чек-лист

Основа: R7 update из Aff2. Цель: Paper 1.20.1 / Java 21.

## Входной пакет
- [x] Прочитан ZIP R7 из Aff2; 50 записей распакованы и CRC32 проверены.
- [x] Прочитаны Java Core/GameService/WorldBuilder, plugin.yml, pom.xml и YAML.
- [x] Проверен D.Mine Python/HTML/CSS/JS и два статических сайта.
- [x] Вложенный ресурспак: pack_format 15, 122 файлов.
- [ ] Отдельные TXT-списки блоков/рыбалки отсутствуют в R7 update; сверить с исходными TXT.

## Дефекты R7, подтверждённые в коде
- [x] /ah — восстановление потерянных вещей, а не аукцион FunTime.
- [x] /tmfishroad переключал режим, а не выдавал удочку.
- [x] Earth shovel создавался с Unbreaking III и Silk Touch.
- [x] OP обходил защиту drop для инструментов.
- [x] Подбор добываемых ресурсов отменялся без помещения на склад.
- [x] blocks-mined удваивался между addWarehouse и onMineBreak.
- [x] Мусорная поклёвка могла давать случайный лут вместе с TM.
- [x] Статистика показывалась в hover lore главного меню.
- [x] admin-interact не разрешал OP ставить/ломать блоки на спавне.
- [x] Порталы не проверяли проходки.
- [x] GameService menuItem не выставлял CMD, хотя pack требует его.
- [x] AdminPanel ссылался на несуществующие команды.
- [x] R7 spawn=162 135 122; владелец указал новую точку 162 77 132.

## R8 — выполненные правки и проверки
- [x] /menu: статистика отдельным пунктом, данные статистики не выводятся в hover главного меню.
- [x] Земля: персональная лопата создаётся без Unbreaking и Silk Touch.
- [x] Drop: персональный инструмент блокируется даже для OP с требуемым сообщением.
- [x] Подбор: добываемые ресурсы автоматически сохраняются на склад; при заполнении склада ванильный pickup оставляет предмет для инвентаря.
- [x] /tmfishroad give выдаёт персональную удочку после открытия шахты Рыбалка; ловля ограничена регионом, включённым режимом и персональной удочкой.
- [x] Spawn: Core задаёт координаты 162 77 132 при загрузке указанного spawn-world.
- [x] Исправлен стартовый лог версии: 0.5.5-R8 вместо устаревшего 0.5.3-R6.
- [x] Исправлены пункты AdminPanel, которые вызывали отсутствующие команды; добавлена регистрация CommandExecutor для /tmworld.
- [x] Maven compile + resource-pack build: GitHub Actions run 50772089781 — success для commit 4f5a4db4149947ffa681112b9bb69d5c1478be0b; Java 21 / Paper API 1.20.1.
- [ ] Проверить, что все команды AdminPanel реально отвечают в Paper 1.20.1.
- [ ] Проверить runtime-поведение на отдельной тестовой копии мира; GitHub compile не заменяет игровой тест.

## R8 — план и проверки
- [ ] Runtime test на Paper 1.20.1.
- [ ] Сброс старых passes one-time, без очистки XP/инвентаря.
- [ ] Исправление инструмента Земли, запрета drop/transfer и текста сообщения.
- [ ] Исправление рыбалки: junk = только TM reward, allowlist из TXT.
- [ ] Полная система /ah и overflow warehouse -> inventory -> AH.
- [ ] Скрытие следующих шахт/инструментов под неизвестной иконкой.
- [ ] Portal wand + 2 точки + обратный портал + pass check.
- [ ] Custom enchantments через upgrades; не через enchant table.
- [x] New RP R8 построен: 128 ZIP entries, CRC OK, pack_format 15, JSON-модели валидны, ссылки custom-model на модели присутствуют.
- [ ] Загрузить новый RP в D.Mine, заменить обслуживаемый ZIP и проверить URL/SHA-1/server.properties.
- [ ] Spawn metadata + installer set 162 77 132.
- [ ] Working /adminpanel, /donate, D.Mine site preview/start-stop/publish.
- [ ] Leaderboard, full quests/rewards, full economy values after owner approves prices.
- [ ] Live anti-dupe tests and rollback verification.
- [ ] Split full replacement archive into parts <=100 MB with join BAT if the whole project is replaced.

Цены и trash compensation остаются нулевыми до согласования владельцем. Не тестировать оплату на реальных деньгах без провайдера и sandbox.

Артефакт компиляции: `TerraMineCore-0.5.5-R8` (Actions artifact ID 17425635877, SHA-256 `e7737c2e9db793d5cbbb079054e5e31a79db78d2139797909c5389dfea463905`). Он собран из commit `135d34ccfb5d68eeb431bdc3e70691b62e2f57eb`; следующий run `50771843868` также успешно собрал commit `a6e6cb2e40070dba30e876783f8ad81707a6243d`.

R8 build outputs (Actions run 50772089781):
- Plugin JAR SHA-256: `09d67a8937bbeda1ac61e86240ab66dca3c03d875e5979ef540fff6280ed388c`.
- Resource pack SHA-1 for `server.properties`: `bb1993f0d81fa2f87e664e75fc3d12be1202cd48`.
- Resource pack SHA-256: `8ff7df64626d452501d1f7af850d983f38d96d95919a87f9cfc4686898745048`.
- Resource pack artifact was extracted and rechecked locally: CRC clean; `pack.mcmeta` pack_format 15; PNG signature valid; all referenced TerraMine item model files exist.
