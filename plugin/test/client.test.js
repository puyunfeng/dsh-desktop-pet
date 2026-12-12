import test from 'node:test'
import assert from 'node:assert/strict'

function loadFactory() {
  let definition
  globalThis.window = {
    __ModuleLoader__: {
      load(value) { definition = value },
    },
    location: { href: 'dsh-app://app/settings/plugins', assign() {} },
  }
  return import('../client.js').then(() => definition)
}

test('plugin detail action links to the admin console only for this bundle', async () => {
  const definition = await loadFactory()
  assert.equal(definition.id, '@local/dsh-wakelamp-bridge')

  const React = {
    createElement(type, props, ...children) {
      return { type, props, children }
    },
  }
  const registered = []
  const module = definition.factory(name => {
    assert.equal(name, 'react')
    return React
  })
  assert.deepEqual(module.inject, ['slots'])
  module.apply({
    slots: {
      inject(name, callback) {
        assert.equal(name, 'plugins.detail.actions')
        callback()
      },
      register(options, component) {
        registered.push({ options, component })
      },
    },
  })

  assert.equal(registered.length, 1)
  assert.equal(registered[0].options.name, 'plugins.detail.actions')
  const component = registered[0].component
  const assigned = []
  globalThis.window.location.assign = url => assigned.push(url)
  const element = component({ subject: { kind: 'bundle', pkg: { name: '@local/dsh-wakelamp-bridge' } } })
  assert.equal(element.type, 'button')
  element.props.onClick({ preventDefault() {} })
  assert.deepEqual(assigned, ['dsh-app://app/dsh-wakelamp/admin'])
  assert.equal(component({ subject: { kind: 'bundle', pkg: { name: 'other' } } }), null)
  assert.equal(component({ subject: { kind: 'item', id: 'other' } }), null)
})
