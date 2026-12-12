import test from 'node:test'
import assert from 'node:assert/strict'
import { TestState } from '../test-state.js'

test('test scenarios expose stable per-task snapshots', () => {
  const state = new TestState({ now: () => 1_000, completionHoldMs: 10_000 })
  assert.equal(state.active, false)

  state.set('running2')
  const running = state.snapshot()
  assert.equal(running.runningCount, 2)
  assert.equal(running.tasks.length, 2)
  assert.deepEqual(running.tasks.map(task => task.state), ['running', 'running'])

  state.set('attention')
  const attention = state.snapshot()
  assert.equal(attention.attentionCount, 1)
  assert.deepEqual(attention.tasks.map(task => task.state), ['attention', 'running'])

  state.set('completed')
  const completed = state.snapshot()
  assert.equal(completed.completion.remainingMs, 10_000)
  assert.equal(completed.tasks[0].state, 'completed')

  state.set('mixed')
  assert.deepEqual(state.snapshot().tasks.map(task => task.state), ['attention', 'running', 'completed'])

  state.clear()
  assert.equal(state.active, false)
  assert.equal(state.snapshot(), null)
  assert.throws(() => state.set('nope'), /Unknown test scenario/)
})
