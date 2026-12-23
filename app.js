(() => {
  'use strict';

  const $ = (id) => document.getElementById(id);
  const state = { servers: [], websites: [], selectedId: null, currentFilePath: '', editorPath: '', timer: null, lastPackCheck: 0 };
  const csrf = document.querySelector('meta[name="csrf-token"]')?.content || '';

  function toast(message, error = false) {
    const el = $('toast');
    if (!el) return;
    el.textContent = message;
    el.classList.toggle('error', error);
    el.classList.add('show');
    clearTimeout(toast.timer);
    toast.timer = setTimeout(() => el.classList.remove('show'), 3800);
  }

  async function api(url, options = {}) {
    const headers = { 'X-CSRF-Token': csrf, ...(options.headers || {}) };
    if (options.body && !(options.body instanceof FormData) && !headers['Content-Type']) {
      headers['Content-Type'] = 'application/json';
    }
    let response;
    try {
      response = await fetch(url, { ...options, headers, credentials: 'same-origin' });
    } catch (error) {
      throw new Error('Не удалось связаться с D.Mine. Проверь, запущена ли панель.');
    }
    if (response.status === 401) {
      window.location.href = '/login';
      throw new Error('Сессия завершилась. Войди снова.');
    }
    const type = response.headers.get('content-type') || '';
    const data = type.includes('application/json') ? await response.json() : {};
    if (!response.ok) throw new Error(data.error || `Ошибка запроса (${response.status}).`);
    return data;
  }

  function selectedServer() {
    return state.servers.find((server) => server.id === state.selectedId) || state.servers[0] || null;
  }

  function formatBytes(bytes) {
    if (!Number.isFinite(Number(bytes)) || Number(bytes) <= 0) return '0 Б';
    const units = ['Б', 'КБ', 'МБ', 'ГБ', 'ТБ'];
    let value = Number(bytes), index = 0;
    while (value >= 1024 && index < units.length - 1) { value /= 1024; index += 1; }
    return `${value.toFixed(index === 0 ? 0 : 1)} ${units[index]}`;
  }

  function formatUptime(seconds) {
    const h = Math.floor(seconds / 3600), m = Math.floor((seconds % 3600) / 60), s = seconds % 60;
    return h ? `${h} ч ${m} мин` : m ? `${m} мин ${s} сек` : `${s} сек`;
  }

  function setPage(name) {
    document.querySelectorAll('.view').forEach((el) => el.classList.toggle('active', el.id === `view-${name}`));
    document.querySelectorAll('.nav-link').forEach((el) => el.classList.toggle('active', el.dataset.page === name));
    const link = document.querySelector(`.nav-link[data-page="${name}"]`);
    if ($('crumbTitle')) $('crumbTitle').textContent = link ? link.textContent.trim() : 'Обзор';
    document.querySelector('.sidebar')?.classList.remove('open');
    if (name === 'servers') { loadServers().then(() => checkResourcePackStatus()); }
    if (name === 'console') loadConsole();
    if (name === 'files') loadFiles();
    if (name === 'plugins') loadPlugins();
    if (name === 'backups') loadBackups();
    if (name === 'settings') loadSettings();
    if (name === 'websites') loadWebsites();
    if (name === 'players') { updatePlayersCount(); loadLocations(); }
    if (name === 'terramine') loadTerraMineStatus();
  }

  function populateServerSelect() {
    const select = $('activeServerSelect');
    if (!select) return;
    select.innerHTML = '';
    state.servers.forEach((server) => {
      const option = document.createElement('option');
      option.value = server.id;
      option.textContent = server.name;
      select.append(option);
    });
    if (state.selectedId && state.servers.some((s) => s.id === state.selectedId)) select.value = state.selectedId;
    else if (state.servers[0]) { state.selectedId = state.servers[0].id; select.value = state.selectedId; }
  }

  async function loadOverview() {
    try {
      const data = await api('/api/overview');
      state.servers = data.servers || [];
      populateServerSelect();
      const server = selectedServer();
      if (!server) return;
      const status = server.status || {};
      const running = Boolean(status.running);
      const external = Boolean(status.external);
      const transitional = ['starting', 'stopping'].includes(status.state);
      const stateLabel = status.state_label || (running ? 'Работает' : 'Остановлен');
      $('overviewStatus').textContent = stateLabel;
      $('overviewStatus').style.color = transitional || external ? '#e5b85c' : running ? 'var(--accent)' : status.state === 'error' ? '#ff858b' : 'var(--text)';
      $('overviewStatusHint').textContent = external ? 'Порт сервера занят, но процесс не принадлежит этой копии D.Mine. Повторный запуск и команды консоли заблокированы; останови сервер из его исходного окна либо подключи RCON.' : status.state === 'starting' ? 'Сервер загружается. Это может занять несколько минут.' : status.state === 'stopping' ? 'Сохраняем мир и ждём завершения Java…' : status.state === 'error' ? (status.last_error || 'Проверь консоль сервера.') : running ? `Время работы: ${formatUptime(status.uptime || 0)}` : (server.jar_exists ? 'Ожидает запуска' : 'Нужно загрузить JAR');
      $('overviewStatusHint').classList.toggle('online', running && !external);
      ['startServer','stopServer','restartServer','bannerStart'].forEach((id) => { if ($(id)) $(id).disabled = transitional || external; });
      if ($('startServer')) $('startServer').textContent = status.state === 'starting' ? '◌ Запускаем…' : '▶ Запустить';
      if ($('stopServer')) $('stopServer').textContent = status.state === 'stopping' ? '◌ Останавливаем…' : '■ Остановить';
      $('overviewPlayers').innerHTML = status.players === null || status.players === undefined ? '— <small>/ —</small>' : `${status.players} <small>/ ${status.max_players ?? '—'}</small>`;
      $('overviewMemory').innerHTML = running && !external ? `${status.memory_mb || 0} <small>МБ</small>` : '— <small>МБ</small>';
      $('overviewCpu').textContent = running && !external ? `CPU: ${status.cpu_percent ?? 0}%` : 'CPU: —';
      $('overviewVersion').textContent = `${server.software}${server.version ? ` ${server.version}` : ''}`;
      $('overviewJar').textContent = `${server.jar_name} · ${server.jar_exists ? 'загружен' : 'не загружен'}`;
      $('serverHint').textContent = external ? 'Paper уже слушает порт, но запущен не этой копией D.Mine. Для безопасного управления используй исходное окно сервера или настрой RCON.' : !server.jar_exists ? `Загрузи ${server.jar_name} в разделе «Мой сервер».` : !server.eula_ok ? 'Проверь eula.txt: после ознакомления с лицензией в нём должно быть eula=true.' : running ? 'Сервер запущен. Перед обслуживанием корректно останови его.' : 'Всё готово к запуску.';
      if ($('bannerStart')) $('bannerStart').textContent = external ? '● Запущен вне D.Mine' : status.state === 'starting' ? '◌ Запускаем…' : status.state === 'stopping' ? '◌ Останавливаем…' : running ? '■ Остановить сервер' : '▶ Запустить сервер';
      renderServerCards();
      loadRecentBackups();
    } catch (error) { toast(error.message, true); }
  }

  function renderServerCards() {
    const wrap = $('serverList');
    if (!wrap) return;
    wrap.innerHTML = '';
    state.servers.forEach((server) => {
      const running = Boolean(server.status?.running);
      const external = Boolean(server.status?.external);
      const card = document.createElement('div');
      card.className = `server-card${server.id === state.selectedId ? ' selected' : ''}`;
      card.dataset.serverId = server.id;
      const phase = server.status?.state;
      const statusText = external ? '● Вне D.Mine' : phase === 'starting' ? '◌ Запускается' : phase === 'stopping' ? '◌ Останавливается' : running ? '● Работает' : phase === 'error' ? '● Ошибка' : '○ Остановлен';
      card.innerHTML = `<div class="server-card-icon">▣</div><div class="server-card-main"><b></b><small></small></div><span class="server-card-status ${running && !external ? 'online' : ''}">${statusText}</span>`;
      card.querySelector('b').textContent = server.name;
      card.querySelector('small').textContent = `${server.software}${server.version ? ' · ' + server.version : ''} · ${server.jar_exists ? server.jar_name : 'JAR не загружен'}`;
      card.addEventListener('click', () => {
        state.selectedId = server.id;
        populateServerSelect();
        renderServerCards();
        fillServerConfig(server);
        loadOverview();
      });
      wrap.append(card);
    });
    fillServerConfig(selectedServer());
  }

  async function loadServers() {
    try {
      const data = await api('/api/servers');
      state.servers = data.servers || [];
      populateServerSelect();
      renderServerCards();
    } catch (error) { toast(error.message, true); }
  }

  function fillServerConfig(server) {
    if (!server || !$('serverName')) return;
    $('serverName').value = server.name;
    if ($('serverPublicAddress')) $('serverPublicAddress').value = server.public_address || '';
    if ($('resourcePackUrl')) $('resourcePackUrl').value = server.pack_download_url || server.pack_url || ''; 
    if ($('resourcePackPrompt')) $('resourcePackPrompt').value = server.pack_prompt || 'Для игры на TerraMine необходимо принять ресурспак.';
    if ($('resourcePackRequired')) $('resourcePackRequired').checked = server.pack_required !== false;
    if ($('resourcePackHash')) $('resourcePackHash').textContent = `SHA-1: ${server.pack_sha1 || '—'}`;
    if ($('resourcePackInfo')) $('resourcePackInfo').textContent = server.pack_uploaded ? 'ZIP находится на сервере панели. SHA-1 сохранён.' : 'Архив ещё не загружен.';
    refreshPackLink();
    $('serverSoftware').value = server.software;
    $('serverVersion').value = server.version || '';
    if ($('serverFolder')) $('serverFolder').value = server.folder || '';
    $('serverJar').value = server.jar_name;
    $('serverJava').value = server.java_path;
    $('serverMinRam').value = server.min_ram;
    $('serverMaxRam').value = server.max_ram;
    $('serverFolderPath').textContent = `Папка: ${server.folder || server.rel_dir}`;
  }

  async function saveServerConfig() {
    const server = selectedServer(); if (!server) return;
    const payload = {
      name: $('serverName').value.trim(), software: $('serverSoftware').value,
      version: $('serverVersion').value.trim(), public_address: $('serverPublicAddress')?.value.trim() || '', folder: $('serverFolder')?.value.trim() || '', jar_name: $('serverJar').value.trim(),
      java_path: $('serverJava').value.trim(), min_ram: $('serverMinRam').value,
      max_ram: $('serverMaxRam').value,
    };
    try {
      await api(`/api/servers/${server.id}`, { method: 'PATCH', body: JSON.stringify(payload) });
      toast('Параметры сервера сохранены.'); await loadOverview();
    } catch (error) { toast(error.message, true); }
  }

  async function serverAction(action) {
    const server = selectedServer(); if (!server) return toast('Сначала выбери сервер.', true);
    try {
      const result = await api(`/api/servers/${server.id}/${action}`, { method: 'POST', body: '{}' });
      toast(result.message || 'Готово.');
      await loadOverview();
      // Keep the UI in a truthful transitional state until Java really starts/exits.
      const started = Date.now();
      while (Date.now() - started < 180000) {
        await new Promise(resolve => setTimeout(resolve, 1400));
        const current = await api(`/api/servers/${server.id}/status`);
        const phase = current.status.state;
        await loadOverview();
        if (phase !== 'starting' && phase !== 'stopping') break;
      }
      if (document.querySelector('#view-console.active')) loadConsole();
        if (document.querySelector('#view-players.active')) { updatePlayersCount(); }
        if (document.querySelector('#view-servers.active') && Date.now() - state.lastPackCheck > 15000) { state.lastPackCheck = Date.now(); checkResourcePackStatus(); }
    } catch (error) { toast(error.message, true); }
  }

  async function restartServer() {
    if (!selectedServer()) return;
    if (!confirm('Остановить и снова запустить выбранный сервер?')) return;
    try {
      await serverAction('stop');
      setTimeout(() => serverAction('start'), 1800);
    } catch (error) { toast(error.message, true); }
  }

  async function loadConsole() {
    const server = selectedServer(); if (!server) return;
    $('consoleServerName').textContent = `${server.name.toLowerCase().replace(/\s+/g, '-')}@dmine`;
    try {
      const data = await api(`/api/servers/${server.id}/logs`);
      const output = $('consoleOutput'); output.innerHTML = '';
      if (!data.lines.length) {
        const welcome = document.createElement('div'); welcome.className = 'console-welcome'; welcome.textContent = 'D.Mine Console · Ожидание запуска сервера…'; output.append(welcome);
      } else {
        data.lines.forEach((entry) => {
          const row = document.createElement('div'); row.className = 'console-line';
          const time = document.createElement('span'); time.className = 'console-time'; time.textContent = `[${entry.time}]`;
          const line = document.createElement('span'); line.className = 'console-text'; line.textContent = entry.line;
          row.append(time, line); output.append(row);
        });
      }
      output.scrollTop = output.scrollHeight;
      const status = await api(`/api/servers/${server.id}/status`);
      $('consoleState').textContent = `● ${status.status.state_label || (status.status.running ? 'Работает' : 'Остановлен')}`;
      $('consoleState').style.color = ['starting','stopping'].includes(status.status.state) || status.status.external ? '#e5b85c' : status.status.running ? 'var(--accent)' : 'var(--muted)';
    } catch (error) { toast(error.message, true); }
  }


  const terraMineOperationMap = {
    status: { syntax: 'status', fields: [], build: () => 'status' },
    'set-block': { syntax: 'set block <MATERIAL> <TM>', fields: [['material','Материал','DIRT'],['price','Цена продажи в TM','']], build: v => ['set','block',v.material,v.price].join(' ') },
    'set-tool': { syntax: 'set tool <mine> <TM>', fields: [['mine','Шахта','stone'],['price','Цена инструмента в TM','']], build: v => ['set','tool',v.mine,v.price].join(' ') },
    'set-pass': { syntax: 'set pass <mine> <TM>', fields: [['mine','Шахта','stone'],['price','Цена проходки в TM','']], build: v => ['set','pass',v.mine,v.price].join(' ') },
    'set-warehouse': { syntax: 'set warehouse <2-10> <TM>', fields: [['level','Уровень склада (2–10)','2'],['price','Цена в TM','']], build: v => ['set','warehouse',v.level,v.price].join(' ') },
    'set-upgrade': { syntax: 'set upgrade <id> <level> <TM>', fields: [['upgrade','Улучшение','magnet'],['level','Уровень улучшения','1'],['price','Цена в TM','']], build: v => ['set','upgrade',v.upgrade,v.level,v.price].join(' ') },
    'free-tool': { syntax: 'free tool <mine>', fields: [['mine','Шахта','stone']], build: v => ['free','tool',v.mine].join(' ') },
    'free-pass': { syntax: 'free pass <mine>', fields: [['mine','Шахта','stone']], build: v => ['free','pass',v.mine].join(' ') },
    'free-warehouse': { syntax: 'free warehouse <2-10>', fields: [['level','Уровень склада (2–10)','2']], build: v => ['free','warehouse',v.level].join(' ') },
    'free-upgrade': { syntax: 'free upgrade <id> <level>', fields: [['upgrade','Улучшение','magnet'],['level','Уровень улучшения','1']], build: v => ['free','upgrade',v.upgrade,v.level].join(' ') },
    'disable-block': { syntax: 'disable block <MATERIAL>', fields: [['material','Материал','DIRT']], build: v => ['disable','block',v.material].join(' ') },
    'disable-tool': { syntax: 'disable tool <mine>', fields: [['mine','Шахта','stone']], build: v => ['disable','tool',v.mine].join(' ') },
    'disable-pass': { syntax: 'disable pass <mine>', fields: [['mine','Шахта','stone']], build: v => ['disable','pass',v.mine].join(' ') },
    'disable-warehouse': { syntax: 'disable warehouse <2-10>', fields: [['level','Уровень склада (2–10)','2']], build: v => ['disable','warehouse',v.level].join(' ') },
    'disable-upgrade': { syntax: 'disable upgrade <id> <level>', fields: [['upgrade','Улучшение','magnet'],['level','Уровень улучшения','1']], build: v => ['disable','upgrade',v.upgrade,v.level].join(' ') },
    'level-mine': { syntax: 'level mine <mine> <player-level>', fields: [['mine','Шахта','stone'],['playerLevel','Требуемый уровень игрока','20']], build: v => ['level','mine',v.mine,v.playerLevel].join(' ') },
    'level-upgrade': { syntax: 'level upgrade <id> <level> <player-level>', fields: [['upgrade','Улучшение','magnet'],['level','Уровень улучшения','1'],['playerLevel','Требуемый уровень игрока','20']], build: v => ['level','upgrade',v.upgrade,v.level,v.playerLevel].join(' ') },
    'ah-formula': { syntax: 'ah formula <multiplier> <premium-%>', fields: [['multiplier','Множитель (0.01–1000)','2.0'],['premium','Надбавка за предмет (%)','1.0']], build: v => ['ah','formula',v.multiplier,v.premium].join(' ') },
    luck: { syntax: 'luck <1-5> <chance-%>', fields: [['level','Уровень Удачи (1–5)','1'],['chance','Шанс (%)','2']], build: v => ['luck',v.level,v.chance].join(' ') },
    regen: { syntax: 'regen <default|mine> <seconds>', fields: [['target','Общий таймер или шахта (default/earth/stone/...)','default'],['seconds','Время в секундах','300']], build: v => ['regen',v.target,v.seconds].join(' ') },
    'regen-reset': { syntax: 'regen reset <mine>', fields: [['mine','Шахта','earth']], build: v => ['regen','reset',v.mine].join(' ') },
    'blocks-list': { syntax: 'blocks list [mine]', fields: [['mine','Шахта (необязательно)','']], build: v => v.mine ? ['blocks','list',v.mine].join(' ') : 'blocks list' },
    'blocks-set': { syntax: 'blocks <mine> <MATERIAL> <weight>', fields: [['mine','Шахта','stone'],['material','Материал','STONE'],['weight','Вес (0–1000000)','1']], build: v => ['blocks',v.mine,v.material,v.weight].join(' ') },
    'blocks-reset': { syntax: 'blocks reset <mine>', fields: [['mine','Шахта','earth']], build: v => ['blocks','reset',v.mine].join(' ') },
    'quest-set': { syntax: 'quest set <id> <daily|weekly> <mine> <material|*> <target> <xp>', fields: [['id','ID задания','daily_earth'],['period','Период (daily/weekly)','daily'],['mine','Шахта','earth'],['material','Материал или *','DIRT'],['target','Цель блоков','100'],['xp','Награда EXP','250']], build: v => ['quest','set',v.id,v.period,v.mine,v.material,v.target,v.xp].join(' ') },
    'quest-disable': { syntax: 'quest disable <id>', fields: [['id','ID задания','daily_earth']], build: v => ['quest','disable',v.id].join(' ') },
    'quest-list': { syntax: 'quest list', fields: [], build: () => 'quest list' }
  };

  function renderTerraMineBuilder() {
    const key = $('tmOperation')?.value || 'status';
    const operation = terraMineOperationMap[key] || terraMineOperationMap.status;
    const container = $('tmBuilderFields');
    if (!container) return;
    container.replaceChildren();
    operation.fields.forEach(([fieldKey,label,placeholder]) => {
      const field = document.createElement('label');
      field.className = 'field';
      field.textContent = label;
      let input;
      if (fieldKey === 'period') {
        input = document.createElement('select');
        [['daily','Ежедневно'],['weekly','Еженедельно']].forEach(([value,label]) => {
          const option=document.createElement('option'); option.value=value; option.textContent=label; input.append(option);
        });
      } else if (fieldKey === 'upgrade') {
        input = document.createElement('select');
        ['magnet','bur','power','exp_flow','miner_luck','finder','speed','efficiency'].forEach(value => {
          const option=document.createElement('option'); option.value=value; option.textContent=value; input.append(option);
        });
      } else if (fieldKey === 'mine') {
        input = document.createElement('select');
        const toolOnly=['set-tool','set-pass','free-tool','free-pass','disable-tool','disable-pass','level-mine'].includes(key);
        const mines=toolOnly
          ? [['earth','Земля'],['stone','Камень'],['logging','Лесорубка'],['wool','Шерсть'],['hoe','Грядка'],['fishing','Рыбалка']]
          : [['earth','Земля'],['stone','Камень'],['depths','Глубины'],['logging','Лесорубка'],['wool','Шерсть'],['hoe','Грядка'],['fishing','Рыбалка']];
        if(key==='blocks-list') {
          const all=document.createElement('option'); all.value=''; all.textContent='Все шахты'; input.append(all);
        }
        mines.forEach(([value,label]) => {
          const option=document.createElement('option'); option.value=value; option.textContent=label; input.append(option);
        });
      } else {
        input = document.createElement('input');
        input.type = ['price','level','playerLevel','weight','target','xp','chance','seconds','multiplier','premium'].includes(fieldKey) ? 'number' : 'text';
        if(input.type==='number') {
          input.step = ['chance','multiplier','premium'].includes(fieldKey) ? 'any' : '1';
          if(['price','level','playerLevel','weight','target','xp','seconds'].includes(fieldKey)) input.min='0';
        }
        input.placeholder = placeholder || '';
        input.maxLength = 64;
      }
      input.id = 'tmBuilder_' + fieldKey;
      input.autocomplete = 'off';
      input.required = !(key === 'blocks-list' && fieldKey === 'mine');
      field.append(input);
      container.append(field);
    });
    $('tmBuilderPreview').textContent = 'tmeconomy ' + operation.syntax;
  }

  async function submitTerraMineBuilder() {
    const key = $('tmOperation')?.value || 'status';
    const operation = terraMineOperationMap[key] || terraMineOperationMap.status;
    const values = {};
    for (const [fieldKey] of operation.fields) values[fieldKey] = $('tmBuilder_' + fieldKey)?.value.trim() || '';
    const missing = operation.fields.find(([fieldKey,label]) => !values[fieldKey] && !(key === 'blocks-list' && fieldKey === 'mine'));
    if (missing) return toast('Заполни поле: ' + missing[1], true);
    await sendTerraMineCommand(operation.build(values));
  }

  async function loadTerraMineStatus() {
    const server = selectedServer();
    if (!server) return;
    try {
      const data = await api(`/api/servers/${server.id}/terramine/status`);
      const status = data.server_status || {};
      $('tmPluginState').textContent = data.plugin_installed ? 'JAR найден' : 'JAR не найден';
      $('tmConfigState').textContent = data.plugin_config ? 'Есть' : 'Нет';
      $('tmGameState').textContent = data.game_config ? 'Есть' : 'Нет';
      const managedRunning = Boolean(status.managed && status.running);
      $('tmServerState').textContent = managedRunning ? 'Запущен через D.Mine' : (status.external ? 'Внешний Paper — команды недоступны' : 'Остановлен');
      $('terraminePanelState').textContent = managedRunning ? '● Управляется D.Mine' : (status.external ? '● Внешний процесс' : '● Ожидает запуска');
      $('terraminePanelState').style.color = managedRunning ? 'var(--accent)' : '#e5b85c';
      const canSend = managedRunning && Boolean(data.plugin_installed);
      $('sendTerraMineCommand').disabled = !canSend;
      $('sendTerraMineBuilder').disabled = !canSend;
      $('tmStatusCommand').disabled = !canSend;
    } catch (error) {
      $('terraminePanelState').textContent = '● Нет данных';
      $('terraminePanelState').style.color = '#e5b85c';
      toast(error.message, true);
    }
  }

  async function sendTerraMineCommand(command) {
    const server = selectedServer();
    if (!server) return toast('Сначала выбери сервер.', true);
    const value = String(command || '').trim();
    if (!value) return toast('Введи команду TerraMine.', true);
    try {
      const result = await api(`/api/servers/${server.id}/terramine/command`, {
        method: 'POST', body: JSON.stringify({ command: value })
      });
      $('terramineCommandResult').textContent = result.message || 'Команда отправлена.';
      $('terramineCommandInput').value = '';
      toast(result.message || 'Команда отправлена.');
      setTimeout(loadConsole, 350);
    } catch (error) {
      $('terramineCommandResult').textContent = error.message;
      toast(error.message, true);
    }
  }

  async function sendCommand(command) {
    const server = selectedServer(); if (!server) return;
    try {
      const result = await api(`/api/servers/${server.id}/command`, { method: 'POST', body: JSON.stringify({ command }) });
      $('consoleCommand').value = '';
      toast(result.message || 'Команда отправлена.');
      setTimeout(loadConsole, 350);
    } catch (error) { toast(error.message, true); }
  }

  async function playerAction(action) {
    const server = selectedServer(); if (!server) return;
    const player = $('playerName').value.trim();
    if (!player) return toast('Введи ник игрока.', true);
    if (['ban', 'kick', 'deop', 'whitelist_remove'].includes(action) && !confirm('Подтвердить действие для игрока ' + player + '?')) return;
    try {
      const result = await api(`/api/servers/${server.id}/player-action`, { method: 'POST', body: JSON.stringify({ action, player }) });
      toast(result.message || 'Команда отправлена.');
      setPage('console');
    } catch (error) { toast(error.message, true); }
  }

  async function updatePlayersCount() {
    const server = selectedServer(); if (!server) return;
    try {
      const data = await api(`/api/servers/${server.id}/status`);
      const names = Array.isArray(data.status.player_names) ? data.status.player_names : [];
      $('playersCount').innerHTML = `${names.length} <small>игроков онлайн</small>`;
      const list = $('onlinePlayersList');
      if (!list) return;
      list.innerHTML = '';
      if (!names.length) {
        const empty = document.createElement('div'); empty.className = 'empty-state'; empty.textContent = 'Игроков нету на сервере'; list.append(empty); return;
      }
      names.forEach((name) => {
        const row = document.createElement('div'); row.className = 'online-player-row';
        const who = document.createElement('button'); who.className = 'online-player-name'; who.textContent = '● ' + name;
        who.addEventListener('click', () => { $('playerName').value = name; document.querySelectorAll('.online-player-row').forEach(el => el.classList.remove('selected')); row.classList.add('selected'); });
        const kick = document.createElement('button'); kick.className = 'btn danger-soft small'; kick.textContent = 'Кик';
        kick.addEventListener('click', async () => { $('playerName').value = name; await playerAction('kick'); });
        const packState = data.status.player_pack_status?.[name] || 'WAITING';
        const packNames = {SUCCESSFULLY_LOADED:'Пак загружен', ACCEPTED:'Скачивается…', DECLINED:'Отклонён', FAILED_DOWNLOAD:'Ошибка загрузки', WAITING:'Ожидает'};
        const pack = document.createElement('small'); pack.className = 'player-pack-state'; pack.textContent = packNames[packState] || packState;
        row.append(who, pack, kick); list.append(row);
      });
    } catch (error) { toast(error.message, true); }
  }

  async function loadLocations() {
    const server = selectedServer(); if (!server || !$('savedLocations')) return;
    try {
      const data = await api(`/api/servers/${server.id}/locations`);
      const list = $('savedLocations'); list.innerHTML = '';
      if (!data.locations.length) { const empty=document.createElement('div'); empty.className='empty-state slim'; empty.textContent='Сохранённых точек пока нет.'; list.append(empty); return; }
      data.locations.forEach((loc) => {
        const row=document.createElement('div'); row.className='saved-location-row';
        const info=document.createElement('div'); info.className='saved-location-info';
        const title=document.createElement('b'); title.textContent=loc.name;
        const coords=document.createElement('small'); coords.textContent=`${loc.dimension} · ${loc.x}, ${loc.y}, ${loc.z}`;
        info.append(title,coords);
        const tp=document.createElement('button'); tp.className='btn primary small'; tp.textContent='ТП игрока';
        tp.addEventListener('click', async()=>{
          const player=$('playerName').value.trim(); if(!player) return toast('Сначала выбери игрока онлайн.',true);
          try { const r=await api(`/api/servers/${server.id}/players/teleport`,{method:'POST',body:JSON.stringify({player,location_id:loc.id})}); toast(r.message); }
          catch(error){toast(error.message,true);}
        });
        const del=document.createElement('button'); del.className='btn danger-soft small'; del.textContent='×'; del.title='Удалить точку';
        del.addEventListener('click',async()=>{ if(!confirm(`Удалить точку «${loc.name}»?`)) return; try{await api(`/api/servers/${server.id}/locations/${loc.id}`,{method:'DELETE'}); await loadLocations();}catch(error){toast(error.message,true);} });
        row.append(info,tp,del); list.append(row);
      });
    } catch(error){toast(error.message,true);}
  }

  async function saveLocation() {
    const server=selectedServer(); if(!server) return;
    const payload={name:$('locationName').value.trim(),dimension:$('locationDimension').value,x:$('locationX').value,y:$('locationY').value,z:$('locationZ').value};
    try { const r=await api(`/api/servers/${server.id}/locations`,{method:'POST',body:JSON.stringify(payload)}); toast(r.message); $('locationName').value=''; await loadLocations(); }
    catch(error){toast(error.message,true);}
  }

  async function sendBroadcast() {
    const server=selectedServer(); if(!server) return;
    const message=$('broadcastMessage').value.trim(); if(!message) return toast('Напиши текст объявления.',true);
    try { const r=await api(`/api/servers/${server.id}/broadcast`,{method:'POST',body:JSON.stringify({message})}); toast(r.message); $('broadcastMessage').value=''; }
    catch(error){toast(error.message,true);}
  }

  async function applyFlySpeed() {
    const server=selectedServer(); if(!server) return;
    const player=$('playerName').value.trim(); const speed=Number($('flySpeedValue').value);
    if(!player) return toast('Выбери игрока онлайн.',true);
    if(!Number.isFinite(speed)||speed<0.1||speed>1) return toast('Скорость должна быть от 0.1 до 1.0.',true);
    try { const r=await api(`/api/servers/${server.id}/command`,{method:'POST',body:JSON.stringify({command:`flyspeed ${player} ${speed.toFixed(1)}`})}); toast(r.message||'Команда отправлена.'); }
    catch(error){toast(error.message,true);}
  }

  function refreshPackLink() {
    const server = selectedServer(); if (!server || !$('resourcePackUrl')) return;
    if (server.pack_url && /^https:\/\//i.test(server.pack_url)) {
      $('resourcePackUrl').value = server.pack_url;
      return;
    }
    const token = server.pack_token || '';
    const raw = ($('serverPublicAddress')?.value || server.public_address || '').trim();
    const host = raw.replace(/^https?:\/\//i, '').split(/[/:]/)[0];
    if (token && host) {
      $('resourcePackUrl').value = `http://${host}:8001/resource-pack/${server.id}/${token}.zip`;
      return;
    }
    $('resourcePackUrl').value = '';
  }

  async function detectPublicIp() {
    const button = $('detectPublicIp');
    if (button) { button.disabled = true; button.textContent = 'Определяю…'; }
    try {
      const result = await api('/api/network/public-ip');
      $('serverPublicAddress').value = result.ip;
      refreshPackLink();
      if ($('publicIpInfo')) $('publicIpInfo').textContent = `${result.ip} · ${result.note}`;
      toast(`Внешний IP: ${result.ip}. Не забудь проброс TCP 8001 на роутере.`);
      await saveServerConfig();
    } catch (error) {
      if ($('publicIpInfo')) $('publicIpInfo').textContent = error.message;
      toast(error.message, true);
    } finally {
      if (button) { button.disabled = false; button.textContent = 'Определить внешний IP'; }
    }
  }

  async function checkResourcePackStatus() {
    const server = selectedServer(); if (!server) return;
    state.lastPackCheck = Date.now();
    const box = $('resourcePackStatus');
    if (box) { box.className = 'rp-status checking'; box.innerHTML = '<span class="rp-status-dot"></span><span>Проверяю ZIP, SHA-1, ссылку и server.properties…</span>'; }
    try {
      const d = await api(`/api/servers/${server.id}/resource-pack/status`);
      if ($('resourcePackHash')) $('resourcePackHash').textContent = `SHA-1: ${d.sha1 || '—'}`;
      if ($('resourcePackUrl')) $('resourcePackUrl').value = d.url || '';
      const lines = [];
      lines.push(d.exists ? `ZIP: ${formatBytes(d.size)}` : 'ZIP не найден');
      lines.push(d.hash_matches ? 'SHA-1 совпадает' : 'SHA-1 не совпадает');
      lines.push(d.local_host_ok ? 'локальный файловый хост отвечает' : 'локальный файловый хост не отвечает');
      lines.push(d.applied ? 'ссылка записана в server.properties' : 'ссылка ещё не применена к серверу');
      lines.push(d.require ? 'принятие обязательно' : 'пак необязательный');
      lines.push(d.public_url_ok ? 'публичная ссылка отвечает' : 'внешняя доступность не подтверждена');
      const statuses = d.client_status || {};
      const values = Object.values(statuses);
      const loaded = values.filter(v => v === 'SUCCESSFULLY_LOADED').length;
      const failed = values.filter(v => v === 'FAILED_DOWNLOAD' || v === 'DECLINED').length;
      if (loaded) lines.push(`игроков с загруженным паком: ${loaded}`);
      if (failed) lines.push(`отказов/ошибок загрузки: ${failed}`);
      const clientBox = $('resourcePackClientStatus');
      if (clientBox) {
        clientBox.replaceChildren();
        const entries = Object.entries(statuses);
        if (!entries.length) {
          const empty = document.createElement('span');
          empty.className = 'muted small';
          empty.textContent = 'Пока нет подключённых игроков со статусом ресурспака.';
          clientBox.append(empty);
        } else {
          const labels = {
            WAITING: 'Ожидает загрузки',
            ACCEPTED: 'Принял — скачивает',
            DOWNLOADED: 'Скачал — подключается',
            SUCCESSFULLY_LOADED: 'Ресурспак загружен',
            DECLINED: 'Отклонил запрос',
            FAILED_DOWNLOAD: 'Ошибка скачивания'
          };
          entries.sort((a, b) => a[0].localeCompare(b[0], 'ru'));
          entries.forEach(([playerName, code]) => {
            const row = document.createElement('div');
            row.className = 'rp-client-row';
            const name = document.createElement('span');
            name.className = 'rp-client-name';
            name.textContent = playerName;
            const state = document.createElement('b');
            state.className = `rp-client-state ${code === 'SUCCESSFULLY_LOADED' ? 'loaded' : (code === 'DECLINED' || code === 'FAILED_DOWNLOAD' ? 'failed' : 'pending')}`;
            state.textContent = labels[code] || 'Статус неизвестен';
            row.append(name, state);
            clientBox.append(row);
          });
        }
      }
      const ok = d.exists && d.hash_matches && d.local_host_ok && d.applied && d.require && d.public_url_ok;
      if (box) { box.className = `rp-status ${ok ? 'success' : 'warning'}`; box.innerHTML = `<span class="rp-status-dot"></span><span>${lines.join(' · ')}</span>`; }
      if ($('resourcePackInfo') && d.exists) $('resourcePackInfo').textContent = `ZIP исправен · ${formatBytes(d.size)} · pack_format 15`;
      if ($('publicIpInfo') && d.public_url_error) $('publicIpInfo').textContent = `Внешняя проверка: ${d.public_url_error}`;
      return d;
    } catch (error) {
      if (box) { box.className = 'rp-status error'; box.innerHTML = `<span class="rp-status-dot"></span><span>${escapeHtml(error.message)}</span>`; }
      toast(error.message, true); return null;
    }
  }

  async function createResourcePackTunnel() {
    const server = selectedServer(); if (!server) return;
    const button = $('createResourcePackTunnel');
    if (button) { button.disabled = true; button.textContent = 'Создаю HTTPS-ссылку…'; }
    try {
      const result = await api(`/api/servers/${server.id}/resource-pack/tunnel/start`, {method: 'POST', body: JSON.stringify({})});
      if ($('resourcePackUrl')) $('resourcePackUrl').value = result.url;
      if ($('publicIpInfo')) $('publicIpInfo').textContent = 'Временная HTTPS-ссылка Cloudflare готова. Не закрывай D.Mine во время работы сервера.';
      toast(result.message);
      await loadServers();
      if ($('resourcePackUrl')) $('resourcePackUrl').value = result.url;
      await checkResourcePackStatus();
    } catch (error) {
      toast(error.message, true);
      if ($('resourcePackStatus')) {
        $('resourcePackStatus').className = 'rp-status warning';
        $('resourcePackStatus').textContent = error.message;
      }
    } finally {
      if (button) { button.disabled = false; button.textContent = 'Создать HTTPS-ссылку'; }
    }
  }

  async function copyResourcePackUrl() {
    const value = $('resourcePackUrl')?.value || '';
    if (!value) return toast('Сначала загрузи ZIP и задай публичный адрес сервера.', true);
    try { await navigator.clipboard.writeText(value); toast('Ссылка на ресурспак скопирована.'); }
    catch (_) { $('resourcePackUrl').focus(); $('resourcePackUrl').select(); toast('Выделил ссылку — скопируй её вручную.'); }
  }

  async function uploadResourcePack() {
    const server = selectedServer();
    if (!server) return;
    const file = $('resourcePackFile')?.files?.[0];
    if (!file) return toast('Сначала выбери ZIP ресурспака.', true);
    if (!file.name.toLowerCase().endsWith('.zip')) return toast('Нужен ZIP-файл ресурспака.', true);
    const button = $('uploadResourcePack');
    if (button) { button.disabled = true; button.textContent = 'Загружаю и проверяю…'; }
    if ($('resourcePackInfo')) $('resourcePackInfo').textContent = `Загрузка: ${file.name} · ${formatBytes(file.size)}`;
    if ($('resourcePackStatus')) {
      $('resourcePackStatus').className = 'rp-status checking';
      $('resourcePackStatus').textContent = 'Проверяю ZIP, pack.mcmeta и SHA-1…';
    }
    const form = new FormData();
    form.append('file', file, file.name);
    try {
      const r = await api(`/api/servers/${server.id}/resource-pack/upload`, {method: 'POST', body: form});
      toast(r.message);
      if ($('resourcePackHash')) $('resourcePackHash').textContent = `SHA-1: ${r.sha1}`;
      if ($('resourcePackInfo')) $('resourcePackInfo').textContent = `ZIP проверен · ${r.filename} · ${formatBytes(r.size)}`;
      if ($('resourcePackStatus')) {
        $('resourcePackStatus').className = 'rp-status success';
        $('resourcePackStatus').textContent = 'ZIP сохранён на диск, pack_format 15 и SHA-1 проверены.';
      }
      await loadServers();
      if (r.download_url && $('resourcePackUrl')) $('resourcePackUrl').value = r.download_url;
      await checkResourcePackStatus();
    } catch (error) {
      toast(error.message, true);
      if ($('resourcePackStatus')) {
        $('resourcePackStatus').className = 'rp-status error';
        $('resourcePackStatus').textContent = error.message;
      }
      if ($('resourcePackInfo')) $('resourcePackInfo').textContent = 'Загрузка не завершена. Проверь сообщение об ошибке.';
    } finally {
      if (button) { button.disabled = false; button.textContent = 'Загрузить и проверить'; }
    }
  }

  async function applyResourcePack() {
    const server=selectedServer(); if(!server) return;
    const payload={url:$('resourcePackUrl').value.trim(),prompt:$('resourcePackPrompt').value.trim(),required:$('resourcePackRequired').checked};
    try { const r=await api(`/api/servers/${server.id}/resource-pack/apply`,{method:'POST',body:JSON.stringify(payload)}); toast(r.message); await loadServers(); await checkResourcePackStatus(); }
    catch(error){toast(error.message,true);}
  }

  async function loadFiles(path = '') {
    const server = selectedServer(); if (!server) return;
    state.currentFilePath = path;
    try {
      const data = await api(`/api/files?server_id=${encodeURIComponent(server.id)}&path=${encodeURIComponent(path)}`);
      $('fileBreadcrumbs').textContent = '/' + (path ? path.split('/').join(' / ') : '');
      const list = $('fileList'); list.innerHTML = '';
      const head = document.createElement('div'); head.className = 'file-table-head'; head.innerHTML = '<span>Имя</span><span>Изменён</span><span>Размер</span><span></span>'; list.append(head);
      if (path) {
        const parent = path.split('/').slice(0, -1).join('/');
        const row = document.createElement('div'); row.className = 'file-row';
        row.innerHTML = '<div class="file-name"><span class="file-kind">↰</span><button>.. Назад</button></div><span>—</span><span>—</span><span></span>';
        row.querySelector('button').addEventListener('click', () => loadFiles(parent)); list.append(row);
      }
      if (!data.entries.length && !path) {
        const empty = document.createElement('div'); empty.className = 'empty-state'; empty.textContent = 'Папка сервера пока пуста. Загрузи JAR-файл в разделе «Мой сервер».'; list.append(empty);
      }
      data.entries.forEach((item) => {
        const row = document.createElement('div'); row.className = 'file-row';
        const name = document.createElement('div'); name.className = 'file-name';
        const icon = document.createElement('span'); icon.className = 'file-kind'; icon.textContent = item.is_dir ? '▰' : '▧';
        const button = document.createElement('button'); button.textContent = item.name;
        button.addEventListener('click', () => item.is_dir ? loadFiles([path, item.name].filter(Boolean).join('/')) : openFile([path, item.name].filter(Boolean).join('/')));
        name.append(icon, button);
        const modified = document.createElement('span'); modified.textContent = item.modified;
        const size = document.createElement('span'); size.textContent = item.is_dir ? 'Папка' : formatBytes(item.size);
        const action = document.createElement('span');
        row.append(name, modified, size, action); list.append(row);
      });
    } catch (error) { toast(error.message, true); }
  }

  async function openFile(path) {
    const server = selectedServer(); if (!server) return;
    try {
      const data = await api(`/api/files/read?server_id=${encodeURIComponent(server.id)}&path=${encodeURIComponent(path)}`);
      state.editorPath = data.path;
      $('editorTitle').textContent = data.path;
      $('editorContent').value = data.content;
      $('editorModal').classList.add('open');
    } catch (error) { toast(error.message, true); }
  }

  async function saveFile() {
    const server = selectedServer(); if (!server) return;
    try {
      const data = await api('/api/files/write', { method: 'PUT', body: JSON.stringify({ server_id: server.id, path: state.editorPath, content: $('editorContent').value }) });
      $('editorModal').classList.remove('open'); toast(data.message || 'Файл сохранён.'); loadFiles(state.currentFilePath);
    } catch (error) { toast(error.message, true); }
  }

  async function loadPlugins() {
    const server = selectedServer(); if (!server) return;
    try {
      const data = await api(`/api/plugins?server_id=${encodeURIComponent(server.id)}`);
      renderExtensions('pluginList', data.plugins || [], 'Плагины пока не загружены.', 'plugins');
      renderExtensions('modList', data.mods || [], 'Моды пока не загружены.', 'mods');
    } catch (error) { toast(error.message, true); }
  }

  function renderExtensions(id, items, emptyText, kind) {
    const wrap = $(id); wrap.innerHTML = '';
    if (!items.length) { const empty = document.createElement('div'); empty.className = 'empty-state slim'; empty.textContent = emptyText; wrap.append(empty); return; }
    items.forEach((item) => {
      const row = document.createElement('div'); row.className = 'extension-item';
      const icon = document.createElement('div'); icon.className = 'extension-icon'; icon.textContent = '◇';
      const copy = document.createElement('div'); copy.style.minWidth = '0'; copy.style.flex = '1';
      const name = document.createElement('b'); name.textContent = item.name;
      const size = document.createElement('small'); size.textContent = `${item.enabled ? 'Включён' : 'Отключён'} · ${formatBytes(item.size)} · ${item.modified}`;
      const actions = document.createElement('div'); actions.style.display = 'flex'; actions.style.gap = '5px';
      const toggle = document.createElement('button'); toggle.className = 'btn soft'; toggle.textContent = item.enabled ? 'Отключить' : 'Включить'; toggle.style.padding = '6px 8px'; toggle.style.fontSize = '9px';
      toggle.addEventListener('click', async () => {
        const server = selectedServer(); if (!server) return;
        try { const result = await api(`/api/extensions/${kind}/${encodeURIComponent(item.name)}/toggle?server_id=${encodeURIComponent(server.id)}`, { method: 'POST', body: '{}' }); toast(result.message); loadPlugins(); }
        catch (error) { toast(error.message, true); }
      });
      const remove = document.createElement('button'); remove.className = 'btn danger-soft'; remove.textContent = 'Удалить'; remove.style.padding = '6px 8px'; remove.style.fontSize = '9px';
      remove.addEventListener('click', async () => {
        const server = selectedServer(); if (!server) return;
        if (!confirm(`Удалить ${item.name}? Сервер должен быть остановлен.`)) return;
        try { const result = await api(`/api/extensions/${kind}/${encodeURIComponent(item.name)}?server_id=${encodeURIComponent(server.id)}`, { method: 'DELETE' }); toast(result.message); loadPlugins(); }
        catch (error) { toast(error.message, true); }
      });
      actions.append(toggle, remove); copy.append(name, size); row.append(icon, copy, actions); wrap.append(row);
    });
  }

  async function downloadExtensionFromUrl() {
    const server = selectedServer(); if (!server) return;
    const url = $('extensionUrl')?.value.trim();
    const kind = $('extensionKind')?.value || 'plugins';
    if (!url) return toast('Вставь прямую HTTPS-ссылку на .jar файл.', true);
    const button = $('extensionDownload'); if (button) { button.disabled = true; button.textContent = 'Скачиваем…'; }
    try {
      const result = await api('/api/extensions/download', { method: 'POST', body: JSON.stringify({ server_id: server.id, kind, url }) });
      toast(result.message || 'Расширение установлено.');
      $('extensionUrl').value = '';
      await loadPlugins();
    } catch (error) { toast(error.message, true); }
    finally { if (button) { button.disabled = false; button.textContent = 'Скачать и установить'; } }
  }

  async function uploadJar(kind, file) {
    const server = selectedServer(); if (!server || !file) return;
    const form = new FormData(); form.append('server_id', server.id); form.append('file', file);
    try {
      const result = await api(`/api/upload/${kind}`, { method: 'POST', body: form });
      toast(result.message || 'Файл загружен.');
      if (kind === 'server') await loadOverview(); else await loadPlugins();
    } catch (error) { toast(error.message, true); }
  }

  async function loadBackups() {
    const server = selectedServer(); if (!server) return;
    try {
      const data = await api(`/api/backups?server_id=${encodeURIComponent(server.id)}`);
      renderBackups(data.backups || []);
    } catch (error) { toast(error.message, true); }
  }

  function renderBackups(items) {
    const list = $('backupList'); list.innerHTML = '';
    $('backupTotal').textContent = items.length;
    const autos = items.filter((x) => x.auto).length; $('backupAuto').textContent = autos ? `${autos} авто` : 'По расписанию';
    if (!items.length) { const empty = document.createElement('div'); empty.className = 'empty-state'; empty.textContent = 'Резервных копий пока нет. Создай первую копию кнопкой выше.'; list.append(empty); return; }
    items.forEach((item) => {
      const row = document.createElement('div'); row.className = 'backup-row';
      const name = document.createElement('div'); name.className = 'backup-file';
      const icon = document.createElement('span'); icon.textContent = '▣';
      const title = document.createElement('b'); title.textContent = item.filename; title.title = item.filename;
      name.append(icon, title);
      const date = document.createElement('span'); date.textContent = item.created_at;
      const size = document.createElement('span'); size.textContent = formatBytes(item.size);
      const type = document.createElement('span'); type.textContent = item.auto ? 'Авто' : 'Вручную';
      const actions = document.createElement('div'); actions.className = 'backup-row-actions';
      const download = document.createElement('button'); download.className = 'btn soft'; download.textContent = 'Скачать'; download.addEventListener('click', () => { window.location.href = `/api/backups/${item.id}/download`; });
      const restore = document.createElement('button'); restore.className = 'btn'; restore.textContent = 'Восстановить'; restore.addEventListener('click', async () => {
        if (!confirm('Восстановить файлы из этой копии? Сервер должен быть остановлен. Существующие файлы с такими же именами будут перезаписаны.')) return;
        try { const result = await api(`/api/backups/${item.id}/restore`, { method: 'POST', body: '{}' }); toast(result.message); } catch (error) { toast(error.message, true); }
      });
      const remove = document.createElement('button'); remove.className = 'btn danger-soft'; remove.textContent = '×'; remove.title = 'Удалить копию'; remove.addEventListener('click', async () => {
        if (!confirm('Удалить эту резервную копию без возможности восстановления?')) return;
        try { const result = await api(`/api/backups/${item.id}`, { method: 'DELETE' }); toast(result.message); loadBackups(); } catch (error) { toast(error.message, true); }
      });
      actions.append(download, restore, remove); row.append(name, date, size, type, actions); list.append(row);
    });
  }

  async function loadRecentBackups() {
    const server = selectedServer(); if (!server || !$('recentBackups')) return;
    try {
      const data = await api(`/api/backups?server_id=${encodeURIComponent(server.id)}`);
      const wrap = $('recentBackups'); wrap.innerHTML = '';
      if (!data.backups.length) { wrap.textContent = 'Пока нет резервных копий.'; $('backupTotal').textContent = '0'; return; }
      data.backups.slice(0, 3).forEach((item) => {
        const line = document.createElement('div'); line.className = 'extension-item';
        const icon = document.createElement('div'); icon.className = 'extension-icon'; icon.textContent = '◷';
        const text = document.createElement('div'); text.style.minWidth = '0';
        const b = document.createElement('b'); b.textContent = item.filename;
        const small = document.createElement('small'); small.textContent = `${item.created_at} · ${formatBytes(item.size)}`;
        text.append(b, small); line.append(icon, text); wrap.append(line);
      });
    } catch (_) { /* The full backups screen shows the actionable error. */ }
  }

  async function createBackup() {
    const server = selectedServer(); if (!server) return;
    const btn = $('createBackup'); if (btn) { btn.disabled = true; btn.textContent = 'Создаём…'; }
    try {
      const result = await api('/api/backups', { method: 'POST', body: JSON.stringify({ server_id: server.id }) });
      toast(result.message || 'Резервная копия создана.'); await loadBackups(); await loadOverview();
    } catch (error) { toast(error.message, true); }
    finally { if (btn) { btn.disabled = false; btn.textContent = '＋ Создать копию'; } }
  }

  function applyTheme(theme) {
    document.documentElement.dataset.theme = theme;
    document.querySelectorAll('[data-theme-choice]').forEach((button) => button.classList.toggle('active', button.dataset.themeChoice === theme));
  }

  function applyAppearancePreview() {
    const root = document.documentElement;
    if ($('settingAccent')) root.style.setProperty('--accent', $('settingAccent').value);
    if ($('settingAccent2')) root.style.setProperty('--accent2', $('settingAccent2').value);
    if ($('settingBg')) root.style.setProperty('--bg', $('settingBg').value);
    if ($('settingPanel')) root.style.setProperty('--panel', $('settingPanel').value);
    if ($('settingRadius')) root.style.setProperty('--radius', `${$('settingRadius').value}px`);
  }

  async function loadSettings() {
    try {
      const data = await api('/api/settings'); const cfg = data.settings;
      $('settingAccent').value = cfg.accent; $('settingAccent2').value = cfg.accent2;
      $('settingBg').value = cfg.bg; $('settingPanel').value = cfg.panel;
      $('settingRadius').value = cfg.radius; $('backupInterval').value = cfg.backup_interval_hours;
      $('backupRetention').value = cfg.max_backups; $('notifyEmail').value = cfg.notify_email || '';
      $('smtpUser').value = cfg.smtp_user || ''; $('smtpHost').value = cfg.smtp_host || 'smtp.gmail.com';
      $('smtpPort').value = cfg.smtp_port || '465'; $('smtpPassword').value = '';
      $('backupEmailEnabled').checked = cfg.backup_email_enabled === '1';
      $('systemServersPath').textContent = cfg.servers_root; $('systemBackupsPath').textContent = cfg.backups_root;
      $('consoleLogDir').value = cfg.console_log_dir || ''; $('systemConsoleLogsPath').textContent = cfg.console_log_dir || '—';
      $('backupLocation').textContent = cfg.backups_root;
      applyTheme(cfg.theme || 'dark'); applyAppearancePreview();
    } catch (error) { toast(error.message, true); }
  }

  async function saveAppearance() {
    const payload = { accent: $('settingAccent').value, accent2: $('settingAccent2').value,
      bg: $('settingBg').value, panel: $('settingPanel').value, radius: $('settingRadius').value,
      theme: document.documentElement.dataset.theme || 'dark' };
    try { const result = await api('/api/settings', { method: 'PUT', body: JSON.stringify(payload) }); toast(result.message); }
    catch (error) { toast(error.message, true); }
  }

  async function saveBackupSettings() {
    const payload = { backup_interval_hours: $('backupInterval').value, max_backups: $('backupRetention').value,
      notify_email: $('notifyEmail').value.trim(), smtp_user: $('smtpUser').value.trim(),
      smtp_host: $('smtpHost').value.trim(), smtp_port: $('smtpPort').value,
      smtp_password: $('smtpPassword').value, backup_email_enabled: $('backupEmailEnabled').checked };
    try {
      const result = await api('/api/settings', { method: 'PUT', body: JSON.stringify(payload) });
      $('smtpPassword').value = ''; toast(result.message); return true;
    } catch (error) { toast(error.message, true); return false; }
  }

  async function saveConsoleLogDir() {
    const path=$('consoleLogDir').value.trim(); if(!path) return toast('Укажи папку для логов.',true);
    try { await api('/api/settings',{method:'PUT',body:JSON.stringify({console_log_dir:path})}); $('systemConsoleLogsPath').textContent=path; toast('Папка архивов консоли сохранена.'); }
    catch(error){toast(error.message,true);}
  }

  async function changePassword() {
    const current = $('currentPassword').value, next = $('newPassword').value, confirmPassword = $('confirmPassword').value;
    if (next.length < 10) return toast('Новый пароль должен содержать не менее 10 символов.', true);
    if (next !== confirmPassword) return toast('Новые пароли не совпадают.', true);
    try {
      const result = await api('/api/account/password', { method: 'POST', body: JSON.stringify({ current, new: next }) });
      toast(result.message); $('currentPassword').value = ''; $('newPassword').value = ''; $('confirmPassword').value = '';
    } catch (error) { toast(error.message, true); }
  }


  function selectedWebsiteSlug() {
    return $('websiteSelect')?.value || 'terramine-store';
  }

  function updateWebsiteDescription(site) {
    if (!$('websiteDescription')) return;
    if (!site) { $('websiteDescription').textContent = 'Сайт не выбран.'; return; }
    $('websiteDescription').replaceChildren();
    const title = document.createElement('b');
    title.textContent = site.name || site.slug;
    const desc = document.createElement('p');
    desc.className = 'muted tiny';
    desc.textContent = site.description || '';
    const meta = document.createElement('small');
    meta.textContent = `${site.files} файлов • ${formatBytes(site.size)} • ${site.active ? 'выбран в D.Mine' : 'не выбран'} • ${site.enabled ? 'локально включён' : 'локально выключен'} • ${site.payments_enabled ? 'платежи включены' : 'оплата отключена'}`;
    $('websiteDescription').append(title, desc, meta);
    const toggle = $('toggleWebsiteSite');
    if (toggle) toggle.textContent = site.enabled ? 'Выключить локальный сайт' : 'Включить локальный сайт';
    const health = $('websitePreviewHealth');
    if (health) {
      health.classList.toggle('ok', !!site.preview_ok);
      health.classList.toggle('bad', !site.preview_ok);
      if (site.preview_ok) {
        health.textContent = `Файлы предпросмотра на месте: ${site.checked_assets || 0} локальных ссылок проверено. Оплата: ${site.payments_enabled ? 'включена на уровне описания' : 'не подключена'}.`;
      } else {
        const missing = (site.missing_assets || []).slice(0, 5).join(', ');
        health.textContent = `Есть отсутствующие локальные файлы: ${missing || 'проверь index.html и пути ресурсов'}.`;
      }
    }
    const liveLink = $('websiteLiveLink');
    const liveState = $('websiteLiveState');
    if (liveLink) {
      liveLink.hidden = !site.enabled;
      if (site.enabled) {
        liveLink.href = site.live_url || `/site-live/${encodeURIComponent(site.slug)}/`;
        liveLink.textContent = 'Открыть включённый локальный сайт ↗';
      } else {
        liveLink.removeAttribute('href');
      }
    }
    if (liveState) liveState.textContent = site.enabled ? 'Работает локально в D.Mine' : 'Локально выключен';
  }

  async function loadWebsites() {
    try {
      const data = await api('/api/sites');
      state.websites = data.sites || [];
      const select = $('websiteSelect');
      if (!select) return;
      const previous = select.value;
      select.innerHTML = '';
      (data.sites || []).forEach((site) => {
        const option = document.createElement('option');
        option.value = site.slug;
        option.textContent = site.name;
        select.append(option);
      });
      const active = data.active_site_slug || 'terramine-store';
      select.value = (data.sites || []).some((s) => s.slug === previous) ? previous : active;
      if (!select.value && data.sites?.[0]) select.value = data.sites[0].slug;
      const selectedSite = (data.sites || []).find((s) => s.slug === select.value);
      updateWebsiteDescription(selectedSite);
      const previewFrame = $('websitePreview');
      if (previewFrame && select.value) {
        const previewUrl = `/site-preview/${encodeURIComponent(select.value)}/?preview=${Date.now()}`;
        if (!previewFrame.src.includes(`/site-preview/${encodeURIComponent(select.value)}/`)) previewFrame.src = previewUrl;
      }
      if ($('netlifySiteName') && !previous) $('netlifySiteName').value = select.value || 'terramine-store';
      const status = await api('/api/sites/netlify-status');
      if ($('websiteStatus')) {
        $('websiteStatus').textContent = status.token_configured
          ? 'Netlify подключён. Можно опубликовать выбранный сайт.'
          : 'Netlify ещё не подключён. Сохрани Personal Access Token, чтобы публиковать сайты.';
      }
      const link = $('websitePublicLink');
      if (link) {
        if (status.site_url) { link.href = status.site_url; link.hidden = false; link.textContent = `Открыть публичный сайт: ${status.site_url} ↗`; }
        else { link.hidden = true; link.removeAttribute('href'); }
      }
    } catch (error) { toast(error.message, true); }
  }

  async function toggleWebsiteSite() {
    const slug = selectedWebsiteSlug();
    const site = state.websites.find((item) => item.slug === slug);
    if (!site) return toast('Сначала выбери сайт.', true);
    try {
      const result = await api('/api/sites/toggle', {
        method: 'POST',
        body: JSON.stringify({ slug, enabled: !site.enabled })
      });
      toast(result.message);
      await loadWebsites();
      if (result.enabled && result.url) {
        const frame = $('websitePreview');
        if (frame) frame.src = result.url;
      }
    } catch (error) { toast(error.message, true); }
  }

  async function activateWebsite() {
    try {
      const result = await api('/api/sites/select', { method: 'POST', body: JSON.stringify({ slug: selectedWebsiteSlug() }) });
      toast(result.message); await loadWebsites();
    } catch (error) { toast(error.message, true); }
  }

  function previewWebsite() {
    const slug = selectedWebsiteSlug();
    if (!slug) return toast('Сначала выбери сайт.', true);
    const frame = $('websitePreview');
    if (frame) frame.src = `/site-preview/${encodeURIComponent(slug)}/?preview=${Date.now()}`;
  }

  function setWebsitePreviewSize(size) {
    const viewport = $('websitePreviewViewport');
    if (!viewport) return;
    viewport.classList.remove('size-tablet','size-mobile');
    if (size === 'tablet') viewport.classList.add('size-tablet');
    if (size === 'mobile') viewport.classList.add('size-mobile');
    document.querySelectorAll('[data-preview-size]').forEach((button) => {
      button.classList.toggle('active', button.dataset.previewSize === size);
    });
  }

  function openWebsitePreviewInTab() {
    const slug = selectedWebsiteSlug();
    if (!slug) return toast('Сначала выбери сайт.', true);
    window.open(`/site-preview/${encodeURIComponent(slug)}/?preview=${Date.now()}`, '_blank', 'noopener');
  }

  async function saveNetlifyToken() {
    const token = $('netlifyToken')?.value.trim();
    if (!token) return toast('Вставь Netlify Personal Access Token.', true);
    try {
      const result = await api('/api/sites/netlify-token', { method: 'POST', body: JSON.stringify({ token }) });
      $('netlifyToken').value = '';
      toast(result.message); await loadWebsites();
    } catch (error) { toast(error.message, true); }
  }

  async function publishWebsite() {
    const slug = selectedWebsiteSlug();
    const siteName = $('netlifySiteName')?.value.trim() || slug;
    if (!slug) return toast('Сначала выбери сайт.', true);
    if (!confirm('Загрузить выбранную статическую витрину в Netlify? На новых аккаунтах она может остаться приватной. Для публичного доступа после загрузки открой Netlify Dashboard и нажми Make public.')) return;
    if ($('publishWebsite')) $('publishWebsite').disabled = true;
    try {
      const result = await api('/api/sites/publish', { method: 'POST', body: JSON.stringify({ slug, site_name: siteName }) });
      if ($('websiteStatus')) $('websiteStatus').textContent = `${result.message} Если проект Private, открой Netlify Dashboard → проект → Make public, чтобы сайт стал доступен игрокам.`;
      if ($('websitePublicLink') && result.url) {
        $('websitePublicLink').href = result.url;
        $('websitePublicLink').hidden = false;
        $('websitePublicLink').textContent = `Открыть публичный сайт: ${result.url} ↗`;
      }
      toast(result.message);
    } catch (error) {
      toast(error.message, true);
      if ($('websiteStatus')) $('websiteStatus').textContent = error.message;
    } finally { if ($('publishWebsite')) $('publishWebsite').disabled = false; }
  }

  function bindEvents() {
    document.querySelectorAll('.nav-link').forEach((button) => button.addEventListener('click', () => setPage(button.dataset.page)));
    document.querySelectorAll('[data-goto]').forEach((button) => button.addEventListener('click', () => setPage(button.dataset.goto)));
    $('menuToggle')?.addEventListener('click', () => $('sidebar').classList.add('open'));
    $('sidebarClose')?.addEventListener('click', () => $('sidebar').classList.remove('open'));
    $('activeServerSelect')?.addEventListener('change', (event) => { state.selectedId = event.target.value; loadOverview(); if(document.querySelector('#view-terramine.active')) loadTerraMineStatus(); });
    $('refreshOverview')?.addEventListener('click', loadOverview);
    $('startServer')?.addEventListener('click', () => serverAction('start'));
    $('stopServer')?.addEventListener('click', () => serverAction('stop'));
    $('restartServer')?.addEventListener('click', restartServer);
    $('bannerStart')?.addEventListener('click', () => selectedServer()?.status?.running ? serverAction('stop') : serverAction('start'));
    $('saveServerConfig')?.addEventListener('click', saveServerConfig);
    $('uploadResourcePack')?.addEventListener('click', uploadResourcePack);
    $('checkResourcePack')?.addEventListener('click', checkResourcePackStatus);
    $('copyResourcePackUrl')?.addEventListener('click', copyResourcePackUrl);
    $('serverPublicAddress')?.addEventListener('input', refreshPackLink);
    $('detectPublicIp')?.addEventListener('click', detectPublicIp);
    $('createResourcePackTunnel')?.addEventListener('click', createResourcePackTunnel);
    $('applyResourcePack')?.addEventListener('click', applyResourcePack);
    $('serverJarUpload')?.addEventListener('change', (event) => uploadJar('server', event.target.files[0]));
    $('addServerBtn')?.addEventListener('click', () => $('newServerModal').classList.add('open'));
    $('closeNewServer')?.addEventListener('click', () => $('newServerModal').classList.remove('open'));
    $('cancelNewServer')?.addEventListener('click', () => $('newServerModal').classList.remove('open'));
    $('createNewServer')?.addEventListener('click', async () => {
      const name = $('newServerName').value.trim(); if (!name) return toast('Введи название сервера.', true);
      try { const result = await api('/api/servers', { method: 'POST', body: JSON.stringify({ name, software: $('newServerSoftware').value }) });
        state.selectedId = result.server.id; $('newServerName').value = ''; $('newServerModal').classList.remove('open'); toast('Профиль сервера создан.'); await loadOverview();
      } catch (error) { toast(error.message, true); }
    });
    $('consoleForm')?.addEventListener('submit', (event) => { event.preventDefault(); sendCommand($('consoleCommand').value); });
    $('refreshTerraMine')?.addEventListener('click', loadTerraMineStatus);
    $('tmStatusCommand')?.addEventListener('click', () => sendTerraMineCommand('status'));
    $('tmOperation')?.addEventListener('change', renderTerraMineBuilder);
    $('terramineBuilderForm')?.addEventListener('submit', (event) => { event.preventDefault(); submitTerraMineBuilder(); });
    $('terramineCommandForm')?.addEventListener('submit', (event) => { event.preventDefault(); sendTerraMineCommand($('terramineCommandInput').value); });
    $('clearTerraMineCommand')?.addEventListener('click', () => { $('terramineCommandInput').value=''; $('terramineCommandResult').textContent='Команда ещё не отправлялась.'; });
    $('clearConsole')?.addEventListener('click', () => { $('consoleOutput').innerHTML = '<div class="console-welcome">Экран очищен. История процесса не удалена.</div>'; });
    $('refreshPlayers')?.addEventListener('click', updatePlayersCount);
    $('saveLocation')?.addEventListener('click', saveLocation);
    $('sendBroadcast')?.addEventListener('click', sendBroadcast);
    $('applyFlySpeed')?.addEventListener('click', applyFlySpeed);
    document.querySelectorAll('[data-player-action]').forEach((button) => button.addEventListener('click', () => playerAction(button.dataset.playerAction)));
    $('reloadFiles')?.addEventListener('click', () => loadFiles(state.currentFilePath));
    $('closeEditor')?.addEventListener('click', () => $('editorModal').classList.remove('open'));
    $('cancelEditor')?.addEventListener('click', () => $('editorModal').classList.remove('open'));
    $('saveEditor')?.addEventListener('click', saveFile);
    $('pluginUpload')?.addEventListener('change', (event) => uploadJar('plugins', event.target.files[0]));
    $('modUpload')?.addEventListener('change', (event) => uploadJar('mods', event.target.files[0]));
    $('extensionDownload')?.addEventListener('click', downloadExtensionFromUrl);
    $('reloadWebsites')?.addEventListener('click', loadWebsites);
    $('reloadWebsitePreview')?.addEventListener('click', previewWebsite);
    $('openWebsitePreview')?.addEventListener('click', openWebsitePreviewInTab);
    document.querySelectorAll('[data-preview-size]').forEach((button) => {
      button.addEventListener('click', () => setWebsitePreviewSize(button.dataset.previewSize));
    });
    $('websiteSelect')?.addEventListener('change', () => {
      const slug = selectedWebsiteSlug();
      const sites = [...$('websiteSelect').options];
      const option = sites.find((item) => item.value === slug);
      if (option && $('netlifySiteName')) $('netlifySiteName').value = slug;
      loadWebsites();
    });
    $('activateWebsite')?.addEventListener('click', activateWebsite);
    $('previewWebsite')?.addEventListener('click', previewWebsite);
    $('toggleWebsiteSite')?.addEventListener('click', toggleWebsiteSite);
    $('saveNetlifyToken')?.addEventListener('click', saveNetlifyToken);
    $('publishWebsite')?.addEventListener('click', publishWebsite);
    $('createBackup')?.addEventListener('click', createBackup);
    $('reloadBackups')?.addEventListener('click', loadBackups);
    document.querySelectorAll('[data-settings-tab]').forEach((button) => button.addEventListener('click', () => {
      document.querySelectorAll('[data-settings-tab]').forEach((el) => el.classList.toggle('active', el === button));
      document.querySelectorAll('.settings-pane').forEach((el) => el.classList.toggle('active', el.id === `settings-${button.dataset.settingsTab}`));
    }));
    document.querySelectorAll('[data-theme-choice]').forEach((button) => button.addEventListener('click', () => applyTheme(button.dataset.themeChoice)));
    ['settingAccent','settingAccent2','settingBg','settingPanel','settingRadius'].forEach((id) => $(id)?.addEventListener('input', applyAppearancePreview));
    $('saveAppearance')?.addEventListener('click', saveAppearance);
    $('resetAppearance')?.addEventListener('click', async () => {
      $('settingAccent').value = '#35c98b'; $('settingAccent2').value = '#1d8d72'; $('settingBg').value = '#10151d'; $('settingPanel').value = '#171f2a'; $('settingRadius').value = '18'; applyTheme('dark'); applyAppearancePreview(); await saveAppearance();
    });
    $('saveBackupSettings')?.addEventListener('click', saveBackupSettings);
    $('testEmail')?.addEventListener('click', async () => {
      const saved = await saveBackupSettings(); if (!saved) return;
      try { const result = await api('/api/settings/test-email', { method: 'POST', body: '{}' }); toast(result.message); }
      catch (error) { toast(error.message, true); }
    });
    $('changePassword')?.addEventListener('click', changePassword);
    $('saveConsoleLogDir')?.addEventListener('click', saveConsoleLogDir);
    $('editorModal')?.addEventListener('click', (event) => { if (event.target === $('editorModal')) $('editorModal').classList.remove('open'); });
    $('newServerModal')?.addEventListener('click', (event) => { if (event.target === $('newServerModal')) $('newServerModal').classList.remove('open'); });
  }

  function clock() {
    if ($('localClock')) $('localClock').textContent = new Intl.DateTimeFormat('ru-RU', { hour: '2-digit', minute: '2-digit' }).format(new Date());
  }

  async function init() {
    bindEvents(); renderTerraMineBuilder(); clock(); setInterval(clock, 30000);
    await loadOverview();
    state.timer = setInterval(() => {
      if (document.visibilityState === 'visible') {
        loadOverview();
        if (document.querySelector('#view-console.active')) loadConsole();
        if (document.querySelector('#view-players.active')) { updatePlayersCount(); }
        if (document.querySelector('#view-servers.active') && Date.now() - state.lastPackCheck > 15000) { state.lastPackCheck = Date.now(); checkResourcePackStatus(); }
      }
    }, 5000);
  }

  document.addEventListener('DOMContentLoaded', init);
})();
