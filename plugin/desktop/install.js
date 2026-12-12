import { execFile } from 'node:child_process'
import { createWriteStream } from 'node:fs'
import { readdir, readFile, rename, rm, stat, unlink, writeFile } from 'node:fs/promises'
import { join, relative, resolve, sep } from 'node:path'
import { randomUUID } from 'node:crypto'
import { Readable, Transform } from 'node:stream'
import { pipeline } from 'node:stream/promises'
import { promisify } from 'node:util'
import { ensurePrivateDir, writeJsonAtomic } from '../paths.js'
import {
  InstallerError,
  isRemoteUrlAllowed,
  loadLocalManifest,
  readRemoteManifest,
  resolveInside,
  selectPlatformEntry,
  sha256File,
  verifySha256,
} from '../manifest.js'

const execFileAsync = promisify(execFile)
const MAX_ARCHIVE_BYTES = 500 * 1024 * 1024
const LOCK_STALE_MS = 10 * 60 * 1000

function safeVersion(version) {
  return String(version).replace(/[^A-Za-z0-9._-]/g, '_').slice(0, 80) || 'unknown'
}

async function pathExists(path) {
  try {
    await stat(path)
    return true
  } catch {
    return false
  }
}

async function isDirectory(path) {
  try {
    return (await stat(path)).isDirectory()
  } catch {
    return false
  }
}

async function findEntry(root, platform) {
  const queue = [{ path: root, depth: 0 }]
  const candidates = []
  while (queue.length > 0) {
    const current = queue.shift()
    if (current.depth > 4) continue
    let entries
    try {
      entries = await readdir(current.path, { withFileTypes: true })
    } catch {
      continue
    }
    for (const entry of entries) {
      const child = join(current.path, entry.name)
      if (entry.isDirectory()) {
        if (platform === 'darwin' && entry.name.endsWith('.app')) {
          if (await isDirectory(join(child, 'Contents', 'MacOS'))) candidates.push(child)
        } else {
          queue.push({ path: child, depth: current.depth + 1 })
        }
      } else if (entry.isFile() && platform !== 'darwin' && entry.name.toLowerCase().endsWith('.exe')) {
        candidates.push(child)
      }
    }
  }
  if (candidates.length === 0) return undefined
  if (platform !== 'darwin') {
    const preferred = candidates.find(candidate => /wake.?lamp|dsh/i.test(candidate))
    return preferred ?? candidates[0]
  }
  return candidates[0]
}

export class Installer {
  constructor({
    config,
    platform = process.platform,
    logger = console,
    fetchImpl = fetch,
    now = Date.now,
    onStatus = () => {},
  }) {
    this.config = config
    this.platform = platform
    this.logger = logger
    this.fetchImpl = fetchImpl
    this.now = now
    this.onStatus = onStatus
    this.task = undefined
    this.disposed = false
    this.status = { state: 'idle', detail: 'Not checked yet', updatedAt: now() }
  }

  setStatus(state, detail, extra = {}) {
    this.status = { state, detail, updatedAt: this.now(), ...extra }
    try {
      this.onStatus(this.status)
    } catch {
      // Status observers must never break installation.
    }
  }

  async ensureInstalled() {
    if (this.task !== undefined) return this.task
    this.task = this.#ensureInstalled().finally(() => { this.task = undefined })
    return this.task
  }

  async #ensureInstalled() {
    if (this.disposed) throw new InstallerError('disposed', 'Installer was disposed')
    const external = this.config.executable
    if (external) {
      const entry = await this.#externalEntry(external)
      this.setStatus('external', `Using configured desktop executable at ${entry}`, { version: 'external' })
      return { version: 'external', entryPath: entry }
    }

    const installed = await this.#installedEntry()
    if (installed !== undefined) {
      this.setStatus('installed', `Using installed desktop ${installed.version}`, {
        version: installed.version,
        entryPath: installed.entryPath,
      })
      return installed
    }

    await ensurePrivateDir(this.config.managedRoot)
    const lock = await this.#acquireLock()
    try {
      const again = await this.#installedEntry()
      if (again !== undefined) return again
      this.setStatus('installing', 'Preparing desktop artifact')
      const { manifest, artifactPath, version } = await this.#resolveArtifact()
      const target = await this.#installArchive(artifactPath, version, manifest)
      this.setStatus('installed', `Installed desktop ${version}`, { version, entryPath: target.entryPath })
      return target
    } catch (error) {
      const code = error instanceof InstallerError ? error.code : 'install-failed'
      this.setStatus(code === 'missing-source' ? 'missing-source' : 'failed', error.message, {
        hint: error.hint,
      })
      throw error
    } finally {
      await this.#releaseLock(lock)
    }
  }

  async #externalEntry(path) {
    if (!(await pathExists(path))) {
      throw new InstallerError('missing-executable', `Configured desktop executable does not exist: ${path}`)
    }
    const info = await stat(path)
    if (!info.isDirectory()) return path
    if (this.platform === 'darwin' && path.endsWith('.app') && (await isDirectory(join(path, 'Contents', 'MacOS')))) {
      return path
    }
    const entry = await findEntry(path, this.platform)
    if (entry === undefined) {
      throw new InstallerError('missing-executable', `No runnable desktop found under ${path}`)
    }
    return entry
  }

  async #installedEntry() {
    const currentPath = join(this.config.managedRoot, 'current.json')
    try {
      const current = JSON.parse(await readFile(currentPath, 'utf8'))
      const entryPath = current?.entryPath
      if (typeof entryPath === 'string' && entryPath.length > 0 && (await pathExists(entryPath))) {
        return { version: String(current.version ?? 'unknown'), entryPath }
      }
    } catch {
      // No usable metadata; fall through to the version directory scan.
    }

    try {
      const entries = await readdir(this.config.managedRoot, { withFileTypes: true })
      const versions = entries.filter(entry => entry.isDirectory() && !entry.name.startsWith('.')).map(entry => entry.name)
      for (const version of versions.sort().reverse()) {
        const entryPath = await findEntry(join(this.config.managedRoot, version), this.platform)
        if (entryPath !== undefined) {
          await writeJsonAtomic(currentPath, { version, entryPath, installedAt: this.now() })
          return { version, entryPath }
        }
      }
    } catch {
      // Managed root does not exist yet.
    }
    return undefined
  }

  async #resolveArtifact() {
    if (this.config.source === 'remote') {
      if (this.config.manifestUrl.length === 0) {
        throw new InstallerError('manifest-invalid', 'install.manifestUrl is required when install.source is remote')
      }
      const { manifest } = await readRemoteManifest(this.config.manifestUrl, {
        allowInsecureLocalhost: this.config.allowInsecureLocalhost,
        fetchImpl: this.fetchImpl,
      })
      const entry = selectPlatformEntry(manifest, this.config.platformKey)
      if (typeof entry.url !== 'string' || entry.url.length === 0) {
        throw new InstallerError('manifest-invalid', 'Remote platform entry is missing url')
      }
      const artifactUrl = new URL(entry.url, this.config.manifestUrl).toString()
      if (!isRemoteUrlAllowed(artifactUrl, { allowInsecureLocalhost: this.config.allowInsecureLocalhost })) {
        throw new InstallerError('insecure-url', 'Desktop artifact URL must use HTTPS')
      }
      const artifactPath = await this.#download(artifactUrl, entry.sha256)
      return { manifest, artifactPath, version: manifest.version }
    }

    const { manifest } = await loadLocalManifest(this.config.localRoot)
    const entry = selectPlatformEntry(manifest, this.config.platformKey)
    if (typeof entry.path !== 'string' || entry.path.length === 0) {
      throw new InstallerError('manifest-invalid', 'Local platform entry is missing path')
    }
    const artifactPath = resolveInside(this.config.localRoot, entry.path)
    if (!(await pathExists(artifactPath))) {
      throw new InstallerError('missing-source', `Local desktop artifact not found: ${artifactPath}`, {
        hint: 'Run the desktop build and scripts/publish-desktop-artifacts.sh first.',
      })
    }
    await verifySha256(artifactPath, entry.sha256)
    return { manifest, artifactPath, version: manifest.version }
  }

  async #download(url, expectedSha) {
    this.setStatus('downloading', `Downloading desktop artifact from ${url}`)
    let response
    try {
      response = await this.fetchImpl(url, { signal: AbortSignal.timeout(5 * 60_000) })
    } catch (error) {
      throw new InstallerError('download-failed', `Failed to download desktop artifact: ${error.message}`)
    }
    if (!response.ok) {
      throw new InstallerError('download-failed', `Desktop artifact returned HTTP ${response.status}`)
    }
    const declared = Number(response.headers.get('content-length') ?? 0)
    if (declared > MAX_ARCHIVE_BYTES) {
      throw new InstallerError('artifact-too-large', `Desktop artifact exceeds ${MAX_ARCHIVE_BYTES} bytes`)
    }
    const temporary = join(this.config.managedRoot, `.download-${randomUUID()}.tar.gz`)
    await ensurePrivateDir(this.config.managedRoot)
    let received = 0
    const limiter = new Transform({
      transform(chunk, _encoding, callback) {
        received += chunk.length
        if (received > MAX_ARCHIVE_BYTES) {
          callback(new InstallerError('artifact-too-large', `Desktop artifact exceeds ${MAX_ARCHIVE_BYTES} bytes`))
          return
        }
        callback(null, chunk)
      },
    })
    try {
      if (response.body === null) throw new Error('empty response body')
      await pipeline(Readable.fromWeb(response.body), limiter, createWriteStream(temporary, { mode: 0o600 }))
      await verifySha256(temporary, expectedSha)
      return temporary
    } catch (error) {
      await unlink(temporary).catch(() => {})
      throw error instanceof InstallerError
        ? error
        : new InstallerError('download-failed', `Failed to store desktop artifact: ${error.message}`)
    }
  }

  async #installArchive(archive, version, manifest) {
    this.setStatus('installing', `Installing desktop ${version}`)
    const staging = join(this.config.managedRoot, `.staging-${randomUUID()}`)
    await ensurePrivateDir(staging)
    try {
      const entries = await this.#listArchive(archive)
      const safe = this.#validateEntries(entries)
      if (safe.length === 0) throw new InstallerError('archive-empty', 'Desktop archive is empty')
      await execFileAsync('tar', ['-xzf', archive, '-C', staging], { maxBuffer: 32 * 1024 * 1024 })
      const entryPath = await findEntry(staging, this.platform)
      if (entryPath === undefined) {
        throw new InstallerError('archive-invalid', `Desktop archive has no runnable entry for ${this.platform}`)
      }
      const targetRoot = join(this.config.managedRoot, safeVersion(version))
      if (await pathExists(targetRoot)) {
        await rm(staging, { recursive: true, force: true })
      } else {
        await ensurePrivateDir(this.config.managedRoot)
        await rename(staging, targetRoot)
      }
      const finalEntry = await findEntry(targetRoot, this.platform)
      const resolvedEntry = finalEntry ?? resolveInside(targetRoot, relative(staging, entryPath))
      if (!(await pathExists(resolvedEntry))) {
        throw new InstallerError('archive-invalid', 'Installed desktop entry is missing')
      }
      const metadata = {
        version,
        entryPath: resolvedEntry,
        installedAt: this.now(),
        source: this.config.source,
        manifestVersion: manifest.version,
      }
      await writeJsonAtomic(join(this.config.managedRoot, 'current.json'), metadata)
      if (this.platform === 'darwin' && resolvedEntry.endsWith('.app')) {
        await execFileAsync('xattr', ['-dr', 'com.apple.quarantine', resolvedEntry]).catch(() => {})
      }
      return { version, entryPath: resolvedEntry }
    } catch (error) {
      await rm(staging, { recursive: true, force: true }).catch(() => {})
      if (archive.includes('.download-')) await unlink(archive).catch(() => {})
      throw error
    }
  }

  async #listArchive(archive) {
    let stdout
    try {
      ;({ stdout } = await execFileAsync('tar', ['-tzf', archive], { maxBuffer: 32 * 1024 * 1024 }))
    } catch (error) {
      throw new InstallerError('archive-invalid', `Desktop artifact is not a readable tar.gz: ${error.message}`)
    }
    return stdout.split('\n').map(line => line.trim()).filter(line => line.length > 0)
  }

  #validateEntries(entries) {
    const safe = []
    for (const entry of entries) {
      const normalized = entry.replace(/\\/g, '/')
      if (normalized.startsWith('/') || /^[A-Za-z]:/.test(normalized)) {
        throw new InstallerError('unsafe-archive', `Archive contains an absolute path: ${entry}`)
      }
      const parts = normalized.split('/')
      if (parts.includes('..')) {
        throw new InstallerError('unsafe-archive', `Archive contains a parent traversal: ${entry}`)
      }
      safe.push(normalized)
    }
    return safe
  }

  async #acquireLock() {
    const lockPath = join(this.config.managedRoot, '.install.lock')
    await ensurePrivateDir(this.config.managedRoot)
    try {
      await writeFile(lockPath, `${process.pid}\n${this.now()}\n`, { flag: 'wx', mode: 0o600 })
      return lockPath
    } catch (error) {
      if (error?.code !== 'EEXIST') throw error
      const info = await stat(lockPath).catch(() => undefined)
      if (info !== undefined && this.now() - info.mtimeMs < LOCK_STALE_MS) {
        throw new InstallerError('install-locked', 'Another desktop installation is already running')
      }
      await unlink(lockPath).catch(() => {})
      await writeFile(lockPath, `${process.pid}\n${this.now()}\n`, { flag: 'wx', mode: 0o600 })
      return lockPath
    }
  }

  async #releaseLock(lockPath) {
    if (lockPath !== undefined) await unlink(lockPath).catch(() => {})
  }

  health() {
    return { ...this.status }
  }

  dispose() {
    this.disposed = true
  }
}

export { findEntry, safeVersion }
