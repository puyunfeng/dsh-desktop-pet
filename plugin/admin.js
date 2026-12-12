import { timingSafeEqual } from 'node:crypto'

const DEFAULT_BASE = '/dsh-wakelamp'
const MAX_BODY = 16 * 1024

function secureHeaders(res) {
  res.setHeader('Cache-Control', 'no-store')
  res.setHeader('X-Content-Type-Options', 'nosniff')
  res.setHeader('Referrer-Policy', 'no-referrer')
  res.setHeader('X-Frame-Options', 'DENY')
}

function sendJson(res, status, value) {
  const body = JSON.stringify(value)
  secureHeaders(res)
  res.writeHead(status, {
    'Content-Length': String(Buffer.byteLength(body)),
    'Content-Type': 'application/json; charset=utf-8',
  })
  res.end(body)
}

function sendHtml(res, body) {
  secureHeaders(res)
  res.writeHead(200, {
    'Content-Length': String(Buffer.byteLength(body)),
    'Content-Type': 'text/html; charset=utf-8',
  })
  res.end(body)
}

function methodNotAllowed(res, allow) {
  res.setHeader('Allow', allow)
  sendJson(res, 405, { error: 'method-not-allowed' })
}

async function readJson(req) {
  const chunks = []
  let size = 0
  for await (const chunk of req) {
    const buffer = Buffer.isBuffer(chunk) ? chunk : Buffer.from(chunk)
    size += buffer.byteLength
    if (size > MAX_BODY) throw new Error('body-too-large')
    chunks.push(buffer)
  }
  if (chunks.length === 0) return {}
  return JSON.parse(Buffer.concat(chunks).toString('utf8'))
}

function authorized(req, token) {
  const header = req.headers['x-dsh-wakelamp-admin']
  if (typeof header !== 'string') return false
  const actual = Buffer.from(header)
  const expected = Buffer.from(token)
  return actual.length === expected.length && timingSafeEqual(actual, expected)
}

function page(token) {
  return `<!doctype html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>DSH 唤醒灯控制台</title>
<style>
  :root { color-scheme: dark; --bg:#0b0f14; --card:#151a21; --card2:#1b222b; --text:#e8eef7; --muted:#9aa7b8; --line:#2a3543; --accent:#8ab4f8; --red:#ff6b6b; --yellow:#f2b705; --green:#67d47a; }
  * { box-sizing: border-box; }
  body { margin:0; background:var(--bg); color:var(--text); font:14px/1.5 -apple-system,BlinkMacSystemFont,"Segoe UI",Roboto,"Noto Sans SC",sans-serif; }
  header { padding:24px 28px 12px; display:flex; align-items:flex-start; justify-content:space-between; gap:16px; }
  h1 { margin:0 0 4px; font-size:22px; font-weight:600; letter-spacing:.2px; }
  .sub { color:var(--muted); font-size:13px; }
  main { max-width:980px; margin:0 auto; padding:0 20px 40px; display:grid; gap:14px; }
  .card { background:var(--card); border:1px solid var(--line); border-radius:16px; padding:18px; }
  .card h2 { margin:0 0 12px; font-size:14px; font-weight:600; color:var(--text); }
  .grid { display:grid; grid-template-columns:repeat(auto-fit,minmax(180px,1fr)); gap:10px; }
  .stat { background:var(--card2); border-radius:12px; padding:12px; }
  .stat .k { color:var(--muted); font-size:12px; }
  .stat .v { font-size:18px; font-weight:600; margin-top:2px; }
  .row { display:flex; flex-wrap:wrap; gap:8px; align-items:center; }
  button { appearance:none; border:1px solid var(--line); background:var(--card2); color:var(--text); border-radius:999px; padding:8px 14px; font:inherit; cursor:pointer; }
  button:hover { border-color:var(--accent); }
  button.primary { background:#24344a; border-color:#3c5a7d; }
  button.active { background:#2d4a6b; border-color:var(--accent); color:#fff; }
  button.danger { border-color:#5a2a2a; color:#ffb4b4; }
  .dot { width:10px; height:10px; border-radius:50%; display:inline-block; margin-right:6px; vertical-align:middle; }
  .task { background:var(--card2); border-radius:10px; padding:8px 10px; display:flex; align-items:center; gap:8px; }
  .task small { color:var(--muted); }
  .tasks { display:flex; flex-wrap:wrap; gap:8px; }
  .badge { display:inline-block; border-radius:999px; padding:2px 8px; font-size:12px; background:#2b3a2e; color:#b8f0c0; }
  .badge.off { background:#2a2f36; color:var(--muted); }
  .error { color:#ffb4b4; }
  .hint { color:var(--muted); font-size:12px; }
  label.blink { display:inline-flex; align-items:center; gap:6px; padding:6px 10px; border:1px solid var(--line); border-radius:999px; background:var(--card2); cursor:pointer; }
  label.blink input { accent-color: var(--accent); }
  input[type=range] { accent-color: var(--accent); }
  table { width:100%; border-collapse:collapse; font-size:13px; }
  td { padding:4px 0; border-bottom:1px solid #202a35; vertical-align:top; }
  td:first-child { color:var(--muted); width:120px; }
  code { color:#cfe0f7; }
</style>
</head>
<body>
<header>
  <h1>DSH 唤醒灯控制台</h1>
  <div class="sub">设置桌面唤醒灯，或注入测试状态确认颜色、布局与尺寸。此页面只在本机 DSH Web 服务中提供。</div>
  <button id="back" type="button">返回 DSH</button>
</header>
<main>
  <section class="card">
    <h2>状态</h2>
    <div class="grid">
      <div class="stat"><div class="k">桥接</div><div class="v" id="bridge">—</div></div>
      <div class="stat"><div class="k">桌面客户端</div><div class="v" id="clients">—</div></div>
      <div class="stat"><div class="k">任务 / 介入</div><div class="v" id="counts">—</div></div>
      <div class="stat"><div class="k">测试模式</div><div class="v" id="testMode">—</div></div>
    </div>
    <div class="tasks" id="tasks" style="margin-top:12px"></div>
    <table style="margin-top:12px">
      <tr><td>安装</td><td id="install">—</td></tr>
      <tr><td>启动</td><td id="launch">—</td></tr>
    </table>
    <div class="error" id="error"></div>
  </section>

  <section class="card">
    <h2>唤醒灯设置（发送到桌面程序）</h2>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">排列</span>
      <button data-cmd="set-layout" data-value="horizontal">横向</button>
      <button data-cmd="set-layout" data-value="vertical">竖直</button>
    </div>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">统一像素</span>
      <input id="sizeRange" type="range" min="10" max="160" step="1" value="58" style="width:180px">
      <input id="sizeNumber" type="number" min="10" max="160" step="1" value="58" style="width:72px; padding:4px 6px; border-radius:8px; border:1px solid var(--line); background:var(--card2); color:var(--text)">
      <button id="applySize" class="primary">应用</button>
    </div>
    <div class="hint" style="margin-bottom:10px">所有圆灯统一为同一像素直径（10–160 px），也可直接输入。</div>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">显示图层</span>
      <label class="blink"><input type="checkbox" id="showFrame"> 边缘边框</label>
      <label class="blink"><input type="checkbox" id="showQueue"> 悬浮队列</label>
    </div>
    <div class="hint" style="margin-bottom:10px">边框与悬浮队列是独立图层：可只显示其一，也可同时显示或全部关闭；设置会持久化。</div>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">队列显示</span>
      <button data-queue="always">一直显示</button>
      <button data-queue="attention">仅介入时</button>
    </div>
    <div class="hint" style="margin-bottom:10px">一直显示：有任务即显示；仅介入时：只有需要介入的任务时显示。关闭上方“悬浮队列”则完全隐藏。</div>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">队列位置</span>
      <button data-placement="floating">悬浮</button>
      <button data-placement="status">状态栏中间</button>
    </div>
    <div class="row" style="margin-bottom:10px">
      <span class="hint">毛玻璃透明度</span>
      <input id="glassRange" type="range" min="0" max="100" step="1" value="35">
      <span class="hint" id="glassValue">35%</span>
    </div>
    <div class="hint" style="margin-bottom:10px">边框内部毛玻璃的颜色跟随红色/绿色边框，透明度 0–100%。</div>
    <div class="row" style="margin-bottom:10px">
      <button data-cmd="reconnect">重连桌面程序</button>
    </div>
    <div class="row" style="margin-bottom:8px">
      <span class="hint">闪烁</span>
      <label class="blink"><input type="checkbox" data-blink="blinkRunning" checked> 执行中（黄）</label>
      <label class="blink"><input type="checkbox" data-blink="blinkAttention" checked> 需要介入（红）</label>
      <label class="blink"><input type="checkbox" data-blink="blinkCompleted"> 完成（绿）</label>
    </div>
    <div class="row">
      <span class="hint">球内文字</span>
      <label class="blink"><input type="checkbox" data-show-index> 显示序号</label>
      <label class="blink"><input type="checkbox" data-show-title> 显示头顶标题</label>
    </div>
    <div class="hint" style="margin-top:8px">每种状态可单独闪烁；红色当前默认开启。设置通过 /v1/state 的命令队列发送，桌面程序下一轮询应用并持久化。</div>
  </section>

  <section class="card">
    <h2>测试唤醒灯</h2>
    <div class="row" style="margin-bottom:8px">
      <button data-test="idle">空闲</button>
      <button data-test="running1">运行 1</button>
      <button data-test="running2">运行 2</button>
      <button data-test="attention">需要介入</button>
      <button data-test="completed">完成</button>
      <button data-test="mixed">混合</button>
    </div>
    <div class="row">
      <button class="danger" data-test="clear">清除测试，恢复真实状态</button>
    </div>
    <div class="hint" style="margin-top:8px">测试状态只覆盖 Web 控制台和桌面程序收到的快照，不写入 Session，也不改变真实任务。关闭测试后立即恢复。</div>
  </section>
</main>
<script>
const TOKEN = ${JSON.stringify(token)};
const API = '/dsh-wakelamp/api';
const errorEl = document.getElementById('error');
const colors = { attention: 'var(--red)', running: 'var(--yellow)', completed: 'var(--green)' };
const labels = { attention: '需要介入', running: '执行中', completed: '完成' };

async function api(path, options) {
  const headers = Object.assign({ 'X-DSH-Wakelamp-Admin': TOKEN }, (options && options.headers) || {});
  if (options && options.body) headers['Content-Type'] = 'application/json';
  const response = await fetch(API + path, Object.assign({}, options, { headers }));
  if (!response.ok) {
    let text = '';
    try { text = (await response.json()).error || ''; } catch {}
    throw new Error('HTTP ' + response.status + (text ? ': ' + text : ''));
  }
  return response.json();
}

function render(data) {
  const state = data.state || {};
  const health = data.health || {};
  const tasks = Array.isArray(state.tasks) ? state.tasks : [];
  document.getElementById('bridge').textContent = data.bridge && data.bridge.port ? ('127.0.0.1:' + data.bridge.port) : '未启动';
  document.getElementById('clients').textContent = String((health.clients || []).length);
  document.getElementById('counts').textContent = (state.runningCount || 0) + ' / ' + (state.attentionCount || 0);
  const test = data.test || {};
  const testEl = document.getElementById('testMode');
  testEl.textContent = test.active ? test.scenario : '关闭';
  testEl.className = 'v';
  document.getElementById('install').textContent = health.install ? (health.install.state + (health.install.version ? ' · ' + health.install.version : '') + ' · ' + health.install.detail) : '—';
  document.getElementById('launch').textContent = health.launch ? ('userClosed=' + health.launch.userClosed + ', lastLaunchAt=' + health.launch.lastLaunchAt + (health.launch.lastError ? ', error=' + health.launch.lastError : '')) : '—';
  const settings = data.settings || {};
  const blinkValues = {
    blinkRunning: settings.blinkRunning,
    blinkAttention: settings.blinkAttention,
    blinkCompleted: settings.blinkCompleted,
  };
  document.querySelectorAll('[data-blink]').forEach(input => {
    const value = blinkValues[input.dataset.blink];
    if (typeof value === 'boolean') input.checked = value;
  });
  if (typeof settings.showIndex === 'boolean') {
    document.querySelector('[data-show-index]').checked = settings.showIndex;
  }
  if (typeof settings.showTitle === 'boolean') {
    document.querySelector('[data-show-title]').checked = settings.showTitle;
  }
  if (typeof settings.showFrame === 'boolean') {
    document.getElementById('showFrame').checked = settings.showFrame;
  }
  if (typeof settings.queue === 'string') {
    document.getElementById('showQueue').checked = settings.queue !== 'hidden';
  }
  if (typeof settings.glassOpacity === 'number' && document.activeElement !== glassRange) {
    const percent = Math.round(settings.glassOpacity * 100);
    glassRange.value = String(percent);
    glassValue.textContent = percent + '%';
  }
  document.querySelectorAll('[data-queue]').forEach(button => {
    button.classList.toggle('active', settings.queue === button.dataset.queue);
  });
  document.querySelectorAll('[data-placement]').forEach(button => {
    button.classList.toggle('active', settings.placement === button.dataset.placement);
  });
  if (typeof settings.sizePx === 'number'
      && document.activeElement !== sizeRange
      && document.activeElement !== sizeNumber) {
    sizeRange.value = String(settings.sizePx);
    sizeNumber.value = String(settings.sizePx);
  }
  const container = document.getElementById('tasks');
  container.textContent = '';
  if (tasks.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'hint';
    empty.textContent = '当前没有圆灯任务。';
    container.appendChild(empty);
  } else {
    tasks.forEach((task, index) => {
      const chip = document.createElement('div');
      chip.className = 'task';
      const dot = document.createElement('span');
      dot.className = 'dot';
      dot.style.background = colors[task.state] || 'var(--muted)';
      const label = document.createElement('span');
      label.textContent = (index + 1) + ' · ' + (task.title || task.id || '') + ' · ' + (labels[task.state] || task.state);
      const id = document.createElement('small');
      id.textContent = task.id || '';
      chip.appendChild(dot);
      chip.appendChild(label);
      chip.appendChild(id);
      container.appendChild(chip);
    });
  }
  errorEl.textContent = '';
}

document.getElementById('back').addEventListener('click', () => window.history.back());

const glassRange = document.getElementById('glassRange');
const glassValue = document.getElementById('glassValue');
glassRange.addEventListener('input', () => { glassValue.textContent = glassRange.value + '%'; });
glassRange.addEventListener('change', async () => {
  try {
    await api('/command', {
      method: 'POST',
      body: JSON.stringify({ type: 'set-glass-opacity', value: String(Number(glassRange.value) / 100) }),
    });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
});

const sizeRange = document.getElementById('sizeRange');
const sizeNumber = document.getElementById('sizeNumber');
function clampSize(value) {
  const number = Number(value);
  if (!Number.isFinite(number)) return 58;
  return Math.max(10, Math.min(160, Math.round(number)));
}
async function applySize() {
  try {
    const px = clampSize(sizeNumber.value);
    sizeRange.value = String(px);
    sizeNumber.value = String(px);
    await api('/command', { method: 'POST', body: JSON.stringify({ type: 'set-size', value: String(px) }) });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
}
sizeRange.addEventListener('input', () => { sizeNumber.value = sizeRange.value; });
sizeNumber.addEventListener('input', () => { sizeRange.value = String(clampSize(sizeNumber.value)); });
sizeNumber.addEventListener('keydown', event => { if (event.key === 'Enter') applySize(); });
document.getElementById('applySize').addEventListener('click', applySize);

async function refresh() {
  try { render(await api('/status')); } catch (error) { errorEl.textContent = String(error.message || error); }
}

document.querySelectorAll('[data-cmd]').forEach(button => {
  button.addEventListener('click', async () => {
    try {
      await api('/command', { method: 'POST', body: JSON.stringify({ type: button.dataset.cmd, value: button.dataset.value }) });
      await refresh();
    } catch (error) { errorEl.textContent = String(error.message || error); }
  });
});

document.querySelectorAll('[data-placement]').forEach(button => {
  button.addEventListener('click', async () => {
    try {
      await api('/command', {
        method: 'POST',
        body: JSON.stringify({ type: 'set-queue-placement', value: button.dataset.placement }),
      });
      await refresh();
    } catch (error) { errorEl.textContent = String(error.message || error); }
  });
});

document.querySelectorAll('[data-queue]').forEach(button => {
  button.addEventListener('click', async () => {
    try {
      await api('/command', {
        method: 'POST',
        body: JSON.stringify({ type: 'set-queue-visibility', value: button.dataset.queue }),
      });
      await refresh();
    } catch (error) { errorEl.textContent = String(error.message || error); }
  });
});

document.querySelector('[data-show-title]').addEventListener('change', async event => {
  try {
    await api('/command', {
      method: 'POST',
      body: JSON.stringify({ type: 'set-task-title', showTitle: event.target.checked }),
    });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
});

document.querySelector('[data-show-index]').addEventListener('change', async event => {
  try {
    await api('/command', {
      method: 'POST',
      body: JSON.stringify({ type: 'set-index', showIndex: event.target.checked }),
    });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
});

document.getElementById('showFrame').addEventListener('change', async event => {
  try {
    await api('/command', {
      method: 'POST',
      body: JSON.stringify({ type: 'set-visibility', showFrame: event.target.checked }),
    });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
});

document.getElementById('showQueue').addEventListener('change', async event => {
  try {
    await api('/command', {
      method: 'POST',
      body: JSON.stringify({ type: 'set-queue-visible', showQueue: event.target.checked }),
    });
    await refresh();
  } catch (error) { errorEl.textContent = String(error.message || error); }
});

document.querySelectorAll('[data-blink]').forEach(input => {
  input.addEventListener('change', async () => {
    try {
      const value = name => document.querySelector('[data-blink="' + name + '"]').checked;
      await api('/command', {
        method: 'POST',
        body: JSON.stringify({
          type: 'set-blink',
          blinkRunning: value('blinkRunning'),
          blinkAttention: value('blinkAttention'),
          blinkCompleted: value('blinkCompleted'),
        }),
      });
      await refresh();
    } catch (error) { errorEl.textContent = String(error.message || error); }
  });
});

document.querySelectorAll('[data-test]').forEach(button => {
  button.addEventListener('click', async () => {
    try {
      await api('/test', { method: 'POST', body: JSON.stringify({ scenario: button.dataset.test }) });
      await refresh();
    } catch (error) { errorEl.textContent = String(error.message || error); }
  });
});

refresh();
setInterval(refresh, 1000);
</script>
</body>
</html>`
}

/**
 * Register the console page and its same-origin API on the DSH web server.
 * The page carries a per-process admin token; mutating API calls require it.
 */
export function registerAdminRoutes({
  webServer,
  basePath = DEFAULT_BASE,
  token,
  getState,
  getHealth,
  server,
  testState,
  logger = console,
}) {
  const disposers = []
  const register = (path, handler) => {
    disposers.push(webServer.register({ kind: 'exact', path, handler }))
  }

  register(`${basePath}/admin`, (req, res) => {
    if (req.method !== 'GET') return methodNotAllowed(res, 'GET')
    sendHtml(res, page(token))
  })

  register(`${basePath}/api/status`, (req, res) => {
    if (req.method !== 'GET') return methodNotAllowed(res, 'GET')
    if (!authorized(req, token)) return sendJson(res, 401, { error: 'unauthorized' })
    sendJson(res, 200, {
      state: getState(),
      health: getHealth(),
      test: testState.info(),
      settings: server.latestSettings(),
      bridge: { port: server.port },
    })
  })

  register(`${basePath}/api/test`, async (req, res) => {
    if (req.method !== 'POST') return methodNotAllowed(res, 'POST')
    if (!authorized(req, token)) return sendJson(res, 401, { error: 'unauthorized' })
    try {
      const body = await readJson(req)
      if (body.scenario === 'clear') {
        testState.clear()
      } else {
        testState.set(body.scenario)
      }
      sendJson(res, 200, { test: testState.info() })
    } catch (error) {
      logger.warn?.('Wake Lamp admin test failed', error)
      sendJson(res, 400, { error: error.message || 'invalid-test' })
    }
  })

  register(`${basePath}/api/command`, async (req, res) => {
    if (req.method !== 'POST') return methodNotAllowed(res, 'POST')
    if (!authorized(req, token)) return sendJson(res, 401, { error: 'unauthorized' })
    try {
      const body = await readJson(req)
      const type = String(body.type || '')
      const payload = {}
      if (type === 'set-layout') {
        if (!['horizontal', 'vertical'].includes(body.value)) throw new Error('invalid-layout')
        payload.value = body.value
      } else if (type === 'set-size') {
        const numeric = Number(body.value)
        if (Number.isInteger(numeric) && numeric >= 10 && numeric <= 160) {
          payload.value = String(numeric)
        } else if (['small', 'medium', 'large'].includes(body.value)) {
          payload.value = body.value
        } else {
          throw new Error('invalid-size')
        }
      } else if (type === 'set-visibility') {
        if (typeof body.showFrame === 'boolean') payload.showFrame = body.showFrame
        if (payload.showFrame === undefined) throw new Error('empty-visibility')
      } else if (type === 'set-queue-visible') {
        if (typeof body.showQueue !== 'boolean') throw new Error('invalid-show-queue')
        payload.showQueue = body.showQueue
      } else if (type === 'set-glass-opacity') {
        const opacity = Number(body.value)
        if (!Number.isFinite(opacity) || opacity < 0 || opacity > 1) throw new Error('invalid-glass-opacity')
        payload.value = String(opacity)
      } else if (type === 'set-queue-placement') {
        if (!['floating', 'status'].includes(body.value)) throw new Error('invalid-queue-placement')
        payload.value = body.value
      } else if (type === 'set-queue-visibility') {
        if (!['always', 'attention', 'hidden'].includes(body.value)) throw new Error('invalid-queue-visibility')
        payload.value = body.value
      } else if (type === 'set-task-title') {
        if (typeof body.showTitle !== 'boolean') throw new Error('invalid-show-title')
        payload.showTitle = body.showTitle
      } else if (type === 'set-index') {
        if (typeof body.showIndex !== 'boolean') throw new Error('invalid-show-index')
        payload.showIndex = body.showIndex
      } else if (type === 'set-blink') {
        for (const field of ['blinkRunning', 'blinkAttention', 'blinkCompleted']) {
          if (typeof body[field] === 'boolean') payload[field] = body[field]
        }
        if (Object.keys(payload).length === 0) throw new Error('empty-blink')
      } else if (!['reconnect', 'toggle-frame', 'toggle-badge', 'cycle-queue-visibility', 'cycle-queue-placement'].includes(type)) {
        throw new Error('unknown-command')
      }
      const id = server.enqueueCommand(type, payload)
      sendJson(res, 200, { queued: true, id })
    } catch (error) {
      logger.warn?.('Wake Lamp admin command failed', error)
      sendJson(res, 400, { error: error.message || 'invalid-command' })
    }
  })

  return () => {
    for (const dispose of disposers) {
      try { dispose() } catch { /* Already disposed. */ }
    }
  }
}
