import test from 'node:test'
import assert from 'node:assert/strict'
import {
  defaultBridgeFile,
  defaultLocalRoot,
  defaultManagedRoot,
  normalizeConfig,
} from '../config.js'

test('uses the wake-lamp namespace under DSH_HOME', () => {
  const env = { DSH_HOME: '/tmp/wakelamp-home' }

  assert.equal(defaultBridgeFile(env), '/tmp/wakelamp-home/dsh-wakelamp/bridge.json')
  assert.equal(defaultManagedRoot(env), '/tmp/wakelamp-home/dsh-wakelamp/app')
  assert.equal(defaultLocalRoot(env), '/tmp/wakelamp-home/dsh-wakelamp/dist')

  const config = normalizeConfig({}, env)
  assert.equal(config.bridgeFile, '/tmp/wakelamp-home/dsh-wakelamp/bridge.json')
  assert.equal(config.install.localRoot, '/tmp/wakelamp-home/dsh-wakelamp/dist')
  assert.equal(config.install.managedRoot, '/tmp/wakelamp-home/dsh-wakelamp/app')
})
