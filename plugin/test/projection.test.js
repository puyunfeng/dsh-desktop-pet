import test from 'node:test'
import assert from 'node:assert/strict'
import { StateProjection } from '../projection.js'

let clock = 1_000
const now = () => clock

function event(seq, type, data = {}, time = clock) {
  return { seq, type, data, time }
}

function makeProjection(options = {}) {
  clock = 1_000
  return new StateProjection({ now, completionHoldMs: 5_000, ...options })
}

test('counts root turns and completes with a green window', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  assert.equal(p.apply('root', event(1, 'turn/start')), true)
  assert.equal(p.snapshot().runningCount, 1)
  assert.equal(p.snapshot().completion, null)

  clock = 2_000
  p.apply('root', event(2, 'turn/end', { reason: { kind: 'completed' } }))
  const snapshot = p.snapshot()
  assert.equal(snapshot.runningCount, 0)
  assert.deepEqual(snapshot.completion, { at: 2_000, remainingMs: 5_000 })

  clock = 7_000
  assert.equal(p.snapshot().completion, null)
})

test('excludes subagent turns from the running count', () => {
  const p = makeProjection()
  p.registerSession('child', { origin: 'subagent' })
  p.apply('child', event(1, 'turn/start'))
  assert.equal(p.snapshot().runningCount, 0)
})

test('tracks approvals and clears them on a decision', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  p.apply('root', event(1, 'turn/start'))
  p.apply('root', event(2, 'approval/asked', { id: 'a1' }))
  assert.equal(p.snapshot().attentionCount, 1)
  p.apply('root', event(3, 'approval/decided', { id: 'a1' }))
  assert.equal(p.snapshot().attentionCount, 0)
})

test('deduplicates a question observed by tool call and waterfall', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  p.apply('root', event(1, 'turn/start'))
  p.apply('root', event(2, 'tool/call', { name: 'ask_user_question', callId: 'c1' }))
  const token = p.beginQuestion('root')
  assert.equal(p.snapshot().attentionCount, 1)

  p.endQuestion(token)
  assert.equal(p.snapshot().attentionCount, 1)

  p.apply('root', event(3, 'tool/result', { message: { source: { callId: 'c1' } } }))
  assert.equal(p.snapshot().attentionCount, 0)
})

test('turn end clears attention and only completed turns create green', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  p.apply('root', event(1, 'turn/start'))
  p.apply('root', event(2, 'approval/asked', { id: 'a1' }))
  p.apply('root', event(3, 'turn/end', { reason: { kind: 'error', error: { message: 'boom' } } }))
  const snapshot = p.snapshot()
  assert.equal(snapshot.attentionCount, 0)
  assert.equal(snapshot.completion, null)
})

test('ignores duplicate sequence numbers', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  p.apply('root', event(5, 'turn/start'))
  p.apply('root', event(5, 'turn/end', { reason: { kind: 'completed' } }))
  assert.equal(p.snapshot().runningCount, 1)
  assert.equal(p.snapshot().completion, null)
})

test('bootstraps running state and pending approvals', () => {
  const p = makeProjection()
  const events = [
    event(1, 'turn/start'),
    event(2, 'approval/asked', { id: 'a1' }),
    event(3, 'approval/decided', { id: 'a2' }),
    event(4, 'approval/asked', { id: 'a2' }),
  ]
  p.bootstrapSession({ id: 'root', origin: undefined }, events, { running: true })
  assert.equal(p.snapshot().runningCount, 1)
  assert.equal(p.snapshot().attentionCount, 1)
})

test('attention callback only fires on count transitions', () => {
  const transitions = []
  const p = makeProjection({ onAttentionChange: (previous, next) => transitions.push([previous, next]) })
  p.registerSession('root', {})
  p.beginQuestion('root')
  p.beginQuestion('root')
  p.apply('root', event(1, 'approval/asked', { id: 'a1' }))
  assert.deepEqual(transitions, [[0, 1]])
  p.apply('root', event(2, 'turn/end', { reason: { kind: 'aborted', reason: { kind: 'user' } } }))
  assert.deepEqual(transitions, [[0, 1], [1, 0]])
})

test('concurrent questions in one session stay pending until every token ends', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  const first = p.beginQuestion('root')
  const second = p.beginQuestion('root')
  assert.equal(p.snapshot().attentionCount, 1)
  p.endQuestion(first)
  assert.equal(p.snapshot().attentionCount, 1)
  p.endQuestion(second)
  assert.equal(p.snapshot().attentionCount, 0)
})

test('unknown sessions still contribute global attention for a question', () => {
  const p = makeProjection()
  const token = p.beginQuestion(undefined)
  assert.equal(p.snapshot().attentionCount, 1)
  p.endQuestion(token)
  assert.equal(p.snapshot().attentionCount, 0)
})

test('exposes one task entry per running, attention, or recently completed session', () => {
  const p = makeProjection()
  p.registerSession('one', {})
  p.registerSession('two', {})
  p.apply('one', event(1, 'turn/start'))
  p.apply('two', event(1, 'turn/start'))
  assert.deepEqual(p.snapshot().tasks.map(task => [task.id, task.state]), [
    ['one', 'running'],
    ['two', 'running'],
  ])

  p.apply('two', event(2, 'approval/asked', { id: 'a1' }))
  assert.deepEqual(p.snapshot().tasks.map(task => [task.id, task.state]), [
    ['one', 'running'],
    ['two', 'attention'],
  ])

  clock = 2_000
  p.apply('one', event(2, 'turn/end', { reason: { kind: 'completed' } }))
  const tasks = p.snapshot().tasks
  assert.deepEqual(tasks.map(task => [task.id, task.state]), [
    ['one', 'completed'],
    ['two', 'attention'],
  ])
  assert.equal(tasks[0].remainingMs, 5_000)

  clock = 7_000
  assert.deepEqual(p.snapshot().tasks.map(task => [task.id, task.state]), [
    ['two', 'attention'],
  ])
})

test('tracks a per-task title from registration and session/title events', () => {
  const p = makeProjection()
  p.registerSession('root', { title: '项目 A' })
  p.apply('root', event(1, 'turn/start'))
  assert.equal(p.snapshot().tasks[0].title, '项目 A')

  p.apply('root', event(2, 'session/title', { title: '修复悬浮标题' }))
  assert.equal(p.snapshot().tasks[0].title, '修复悬浮标题')

  p.bootstrapSession({ id: 'boot', title: '启动时标题' }, [], { running: true })
  assert.equal(p.snapshot().tasks.find(task => task.id === 'boot').title, '启动时标题')
})

test('subagent running turns are not tasks but subagent attention is', () => {
  const p = makeProjection()
  p.registerSession('child', { origin: 'subagent' })
  p.apply('child', event(1, 'turn/start'))
  assert.deepEqual(p.snapshot().tasks, [])
  p.apply('child', event(2, 'approval/asked', { id: 'a1' }))
  assert.deepEqual(p.snapshot().tasks.map(task => [task.id, task.state]), [['child', 'attention']])
})

test('removing a session clears its attention and running state', () => {
  const p = makeProjection()
  p.registerSession('root', {})
  p.apply('root', event(1, 'turn/start'))
  p.apply('root', event(2, 'approval/asked', { id: 'a1' }))
  p.removeSession('root')
  const snapshot = p.snapshot()
  assert.equal(snapshot.runningCount, 0)
  assert.equal(snapshot.attentionCount, 0)
})
