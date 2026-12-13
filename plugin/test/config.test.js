import test from 'node:test'
import assert from 'node:assert/strict'
import { join } from 'node:path'
import { tmpdir } from 'node:os'
import {
  defaultBridgeFile,
  defaultLocalRoot,
  defaultManagedRoot,
  normalizeConfig,
} from '../config.js'

test('uses the wake-lamp namespace under DSH_HOME', () => {
  const home = join(tmpdir(), 'wakelamp-home')
  const env = { DSH_HOME: home }

  assert.equal(defaultBridgeFile(env), join(home, 'dsh-wakelamp', 'bridge.json'))
  assert.equal(defaultManagedRoot(env), join(home, 'dsh-wakelamp', 'app'))
  assert.equal(defaultLocalRoot(env), join(home, 'dsh-wakelamp', 'dist'))

  const config = normalizeConfig({}, env)
  assert.equal(config.bridgeFile, join(home, 'dsh-wakelamp', 'bridge.json'))
  assert.equal(config.install.localRoot, join(home, 'dsh-wakelamp', 'dist'))
  assert.equal(config.install.managedRoot, join(home, 'dsh-wakelamp', 'app'))
})

test('DSH_WAKELAMP_BRIDGE_FILE takes precedence over DSH_HOME', () => {
  const override = join(tmpdir(), 'wakelamp-override', 'bridge.json')
  const env = {
    DSH_HOME: join(tmpdir(), 'wakelamp-home'),
    DSH_WAKELAMP_BRIDGE_FILE: override,
  }

  assert.equal(defaultBridgeFile(env), override)
  assert.equal(normalizeConfig({}, env).bridgeFile, override)
})
