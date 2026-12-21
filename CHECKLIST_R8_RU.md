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

## R8 — план и проверки
- [ ] Maven compile (GitHub Actions).
- [ ] Runtime test на Paper 1.20.1.
- [ ] Сброс старых passes one-time, без очистки XP/инвентаря.
- [ ] Исправление инструмента Земли, запрета drop/transfer и текста сообщения.
- [ ] Исправление рыбалки: junk = только TM reward, allowlist из TXT.
- [ ] Полная система /ah и overflow warehouse -> inventory -> AH.
- [ ] Скрытие следующих шахт/инструментов под неизвестной иконкой.
- [ ] Portal wand + 2 точки + обратный портал + pass check.
- [ ] Custom enchantments через upgrades; не через enchant table.
- [ ] New RP (unknown barrier icon, admin panel, full item models) and D.Mine upload/apply.
- [ ] Spawn metadata + installer set 162 77 132.
- [ ] Working /adminpanel, /donate, D.Mine site preview/start-stop/publish.
- [ ] Leaderboard, full quests/rewards, full economy values after owner approves prices.
- [ ] Live anti-dupe tests and rollback verification.
- [ ] Split full replacement archive into parts <=100 MB with join BAT if the whole project is replaced.

Цены и trash compensation остаются нулевыми до согласования владельцем. Не тестировать оплату на реальных деньгах без провайдера и sandbox.
