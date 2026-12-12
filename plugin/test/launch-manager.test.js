import test from 'node:test'
import assert from 'node:assert/strict'
import { DesktopManager } from '../desktop/manager.js'
import { launchCommand } from '../desktop/launch.js'

function makeConfig(overrides = {}) {
  return {
    launch: {
      onLoad: true,
      relaunchOnNextAttention: true,
      cooldownMs: 0,
      maxAttemptsPerHour: 10,
      ...overrides,
    },
  }
}

function makeInstaller(result = { entryPath: '/tmp/DSH Wake Lamp.app' }, error = undefined) {
  return {
    calls: 0,
    async ensureInstalled() {
      this.calls += 1
      if (error !== undefined) throw error
      return result
    },
    health: () => ({ state: 'installed' }),
    dispose() {},
  }
}

function makeManager({ config = makeConfig(), installer = makeInstaller(), hasClient = () => false, launch } = {}) {
  const launched = []
  const manager = new DesktopManager({
    config,
    installer,
    platform: 'darwin',
    hasClient,
    launch: launch ?? (async (entryPath, options) => { launched.push({ entryPath, options }) }),
    now: () => 10_000,
    logger: { warn() {}, info() {} },
  })
  return { manager, launched, installer }
}

test('builds detached launch commands per platform', () => {
  const mac = launchCommand('/Applications/DSH Wake Lamp.app', 'darwin')
  assert.equal(mac.command, 'open')
  assert.deepEqual(mac.args, ['-a', '/Applications/DSH Wake Lamp.app'])
  assert.equal(mac.options.detached, true)

  const win = launchCommand('C:\\DSH\\DSH Wake Lamp.exe', 'win32')
  assert.equal(win.command, 'C:\\DSH\\DSH Wake Lamp.exe')
  assert.deepEqual(win.args, [])
  assert.equal(win.options.detached, true)
  assert.equal(win.options.windowsHide, false)
})

test('launches once on startup and skips when a client is already connected', async () => {
  const { manager, launched } = makeManager()
  assert.equal(manager.health().launch.lastError, null)
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 1)
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 1)

  const connected = makeManager({ hasClient: () => true })
  await connected.manager.ensureRunning('startup')
  assert.equal(connected.launched.length, 0)
})

test('a user quit suppresses startup launches but a new attention episode relaunches', async () => {
  const { manager, launched } = makeManager()
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 1)

  manager.onClientGoodbye()
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 1)

  manager.onAttentionChange(0, 1)
  await manager.task
  assert.equal(launched.length, 2)
  assert.equal(manager.health().launch.userClosed, false)
})

test('cooldown and hourly cap suppress repeated launches', async () => {
  const cooldown = makeManager({ config: makeConfig({ cooldownMs: 60_000 }) })
  await cooldown.manager.ensureRunning('startup')
  await cooldown.manager.ensureRunning('startup')
  assert.equal(cooldown.launched.length, 1)

  const capped = makeManager({ config: makeConfig({ maxAttemptsPerHour: 1 }) })
  await capped.manager.ensureRunning('startup')
  capped.manager.onAttentionChange(0, 1)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(capped.launched.length, 1)
})

test('installer failures are surfaced and do not block a later retry', async () => {
  const installer = makeInstaller(undefined, new Error('missing artifact'))
  const { manager, launched } = makeManager({ installer })
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 0)
  assert.match(manager.health().launch.lastError, /missing artifact/)

  installer.ensureInstalled = async function ensureInstalled() {
    this.calls += 1
    return { entryPath: '/tmp/retry.app' }
  }
  await manager.ensureRunning('attention')
  assert.equal(launched.length, 1)
})

test('installer failures count toward cooldown and hourly cap', async () => {
  const installer = makeInstaller(undefined, new Error('missing artifact'))
  const { manager, launched } = makeManager({
    config: makeConfig({ cooldownMs: 60_000 }),
    installer,
  })
  await manager.ensureRunning('attention')
  assert.equal(installer.calls, 1)
  assert.match(manager.health().launch.lastError, /missing artifact/)

  await manager.ensureRunning('attention')
  assert.equal(installer.calls, 1)
  assert.equal(launched.length, 0)
  assert.equal(manager.health().launch.attemptsLastHour, 1)
})

test('a new attention episode bypasses the startup cooldown after a user quit', async () => {
  const { manager, launched } = makeManager({ config: makeConfig({ cooldownMs: 60_000 }) })
  await manager.ensureRunning('startup')
  assert.equal(launched.length, 1)
  manager.onClientGoodbye()
  manager.onAttentionChange(0, 1)
  await manager.task
  assert.equal(launched.length, 2)
})

test('relaunch can be disabled by configuration', async () => {
  const { manager, launched } = makeManager({
    config: makeConfig({ relaunchOnNextAttention: false }),
  })
  await manager.ensureRunning('startup')
  manager.onClientGoodbye()
  manager.onAttentionChange(0, 1)
  await new Promise(resolve => setImmediate(resolve))
  assert.equal(launched.length, 1)
})
