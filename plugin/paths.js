import { chmod, mkdir, readFile, rename, unlink, writeFile } from 'node:fs/promises'
import { dirname, join } from 'node:path'

/** Create a private directory (mode is ignored on Windows). */
export async function ensurePrivateDir(path) {
  await mkdir(path, { recursive: true, mode: 0o700 })
  try {
    await chmod(path, 0o700)
  } catch {
    // ACL-backed filesystems may reject chmod; the directory still exists.
  }
}

/** Write JSON through a sibling temp file and rename, so readers never see a partial file. */
export async function writeJsonAtomic(path, value, mode = 0o600) {
  await ensurePrivateDir(dirname(path))
  const temporary = `${path}.${process.pid}.${Date.now()}.tmp`
  const body = `${JSON.stringify(value, null, 2)}\n`
  try {
    await writeFile(temporary, body, { mode })
    try {
      await chmod(temporary, mode)
    } catch {
      // Best effort on platforms without POSIX modes.
    }
    await rename(temporary, path)
  } catch (error) {
    await unlink(temporary).catch(() => {})
    throw error
  }
}

export async function readJson(path) {
  return JSON.parse(await readFile(path, 'utf8'))
}

export async function removeFile(path) {
  try {
    await unlink(path)
  } catch (error) {
    if (error?.code !== 'ENOENT') throw error
  }
}

/**
 * Write the bridge discovery file. `extra` may carry diagnostic values such as
 * the install source; the desktop app only requires the documented fields.
 */
export async function writeBridgeFile(path, { port, token, pid = process.pid, updatedAt = Date.now(), ...extra }) {
  await writeJsonAtomic(path, {
    version: 1,
    host: '127.0.0.1',
    port,
    token,
    pid,
    updatedAt,
    ...extra,
  })
}

/**
 * Remove a discovery file only when it still belongs to this plugin instance.
 * A newer instance may have replaced it already; deleting that file would break
 * the desktop app's reconnection.
 */
export async function removeBridgeFileIfOwned(path, { token, pid = process.pid }) {
  try {
    const current = await readJson(path)
    if (current?.token !== token || current?.pid !== pid) return false
    await removeFile(path)
    return true
  } catch {
    return false
  }
}

export function bridgeFileForTests(directory) {
  return join(directory, 'bridge.json')
}

/** Refresh updatedAt only while the discovery file still belongs to this instance. */
export async function refreshBridgeFileIfOwned(path, { token, pid = process.pid, port }) {
  try {
    const current = await readJson(path)
    if (current?.token !== token || current?.pid !== pid) return false
  } catch {
    return false
  }
  await writeBridgeFile(path, { port, token, pid, updatedAt: Date.now() })
  return true
}
