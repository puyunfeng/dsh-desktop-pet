import { createHash } from 'node:crypto'
import { createReadStream } from 'node:fs'
import { readFile } from 'node:fs/promises'
import { isAbsolute, relative, resolve, sep } from 'node:path'

export class InstallerError extends Error {
  constructor(code, message, { hint } = {}) {
    super(message)
    this.name = 'InstallerError'
    this.code = code
    this.hint = hint
  }
}

export function isRemoteUrlAllowed(url, { allowInsecureLocalhost = false } = {}) {
  let parsed
  try {
    parsed = new URL(url)
  } catch {
    return false
  }
  if (parsed.protocol === 'https:') return true
  if (parsed.protocol === 'http:' && allowInsecureLocalhost) {
    return parsed.hostname === '127.0.0.1' || parsed.hostname === 'localhost' || parsed.hostname === '::1'
  }
  return false
}

export function resolveInside(root, candidate) {
  const absoluteRoot = resolve(root)
  const absoluteCandidate = resolve(absoluteRoot, candidate)
  const rel = relative(absoluteRoot, absoluteCandidate)
  if (rel === '' || (!rel.startsWith('..') && !rel.includes(`..${sep}`) && !isAbsolute(rel))) {
    return absoluteCandidate
  }
  throw new InstallerError('invalid-path', `Archive or manifest path escapes its root: ${candidate}`)
}

export async function sha256File(path) {
  const hash = createHash('sha256')
  await new Promise((resolvePromise, reject) => {
    const stream = createReadStream(path)
    stream.on('data', chunk => hash.update(chunk))
    stream.once('error', reject)
    stream.once('end', resolvePromise)
  })
  return hash.digest('hex')
}

export async function verifySha256(path, expected) {
  if (typeof expected !== 'string' || !/^[a-f0-9]{64}$/i.test(expected)) {
    throw new InstallerError('manifest-invalid', 'Manifest sha256 must be a 64 character hex digest')
  }
  const actual = await sha256File(path)
  if (actual.toLowerCase() !== expected.toLowerCase()) {
    throw new InstallerError('checksum-mismatch', `Artifact sha256 mismatch (expected ${expected}, got ${actual})`)
  }
}

export function safeTarEntries(entries) {
  const safe = []
  for (const entry of entries) {
    const normalized = entry.replace(/\\/g, '/')
    if (normalized.length === 0) continue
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

export async function loadLocalManifest(localRoot) {
  const manifestPath = resolveInside(localRoot, 'manifest.json')
  let body
  try {
    body = await readFile(manifestPath, 'utf8')
  } catch (error) {
    if (error?.code === 'ENOENT') {
      throw new InstallerError('missing-source', `No local desktop manifest at ${manifestPath}`, {
        hint: 'Build the desktop app and run scripts/publish-desktop-artifacts.sh, or set install.source=remote.',
      })
    }
    throw error
  }
  return { manifest: parseManifest(body), manifestPath }
}

export function parseManifest(body) {
  let value
  try {
    value = typeof body === 'string' ? JSON.parse(body) : body
  } catch {
    throw new InstallerError('manifest-invalid', 'Desktop manifest is not valid JSON')
  }
  if (value === null || typeof value !== 'object' || Array.isArray(value)) {
    throw new InstallerError('manifest-invalid', 'Desktop manifest must be an object')
  }
  if (typeof value.version !== 'string' || value.version.length === 0) {
    throw new InstallerError('manifest-invalid', 'Desktop manifest is missing version')
  }
  if (value.platforms === null || typeof value.platforms !== 'object' || Array.isArray(value.platforms)) {
    throw new InstallerError('manifest-invalid', 'Desktop manifest is missing platforms')
  }
  return value
}

export function selectPlatformEntry(manifest, platformKey) {
  const entry = manifest.platforms?.[platformKey]
  if (entry === null || typeof entry !== 'object' || Array.isArray(entry)) {
    throw new InstallerError('platform-missing', `Desktop manifest has no entry for ${platformKey}`, {
      hint: `Available platforms: ${Object.keys(manifest.platforms ?? {}).join(', ') || 'none'}`,
    })
  }
  if (entry.kind !== undefined && entry.kind !== 'tar.gz') {
    throw new InstallerError('manifest-invalid', `Unsupported artifact kind: ${entry.kind}`)
  }
  if (typeof entry.sha256 !== 'string') {
    throw new InstallerError('manifest-invalid', 'Desktop manifest entry is missing sha256')
  }
  return entry
}

export async function readRemoteManifest(manifestUrl, { allowInsecureLocalhost = false, fetchImpl = fetch } = {}) {
  if (!isRemoteUrlAllowed(manifestUrl, { allowInsecureLocalhost })) {
    throw new InstallerError('insecure-url', 'Remote manifest URL must use HTTPS', {
      hint: 'Set install.allowInsecureLocalhost only for local tests.',
    })
  }
  let response
  try {
    response = await fetchImpl(manifestUrl, { signal: AbortSignal.timeout(30_000) })
  } catch (error) {
    throw new InstallerError('download-failed', `Failed to fetch desktop manifest: ${error.message}`)
  }
  if (!response.ok) {
    throw new InstallerError('download-failed', `Desktop manifest returned HTTP ${response.status}`)
  }
  const body = await response.text()
  if (body.length > 1_000_000) {
    throw new InstallerError('manifest-invalid', 'Desktop manifest is too large')
  }
  return { manifest: parseManifest(body), manifestPath: manifestUrl }
}
