import test from 'node:test'
import assert from 'node:assert/strict'
import { execFile } from 'node:child_process'
import { chmod, mkdir, mkdtemp, readFile, rm, writeFile } from 'node:fs/promises'
import { tmpdir } from 'node:os'
import { join } from 'node:path'
import { promisify } from 'node:util'
import { createServer } from 'node:http'
import { Installer, findEntry } from '../desktop/install.js'
import { safeTarEntries, sha256File } from '../manifest.js'

const execFileAsync = promisify(execFile)

async function makeMacArtifact(root) {
  const app = join(root, 'DSH Wake Lamp.app')
  const macos = join(app, 'Contents', 'MacOS')
  await mkdir(macos, { recursive: true })
  const executable = join(macos, 'DSH Wake Lamp')
  await writeFile(executable, '#!/bin/sh\nexit 0\n', { mode: 0o755 })
  await chmod(executable, 0o755)
  await writeFile(join(app, 'Contents', 'Info.plist'), '<plist/>')
}

async function makeWindowsArtifact(root) {
  const directory = join(root, 'DSH Wake Lamp')
  await mkdir(directory, { recursive: true })
  await writeFile(join(directory, 'DSH Wake Lamp.exe'), 'fake exe')
}

async function makeArchive(artifactRoot, archivePath) {
  await mkdir(join(archivePath, '..'), { recursive: true })
  await execFileAsync('tar', ['-czf', archivePath, '-C', artifactRoot, '.'])
  return sha256File(archivePath)
}

async function makeLocalSource(directory, platformKey, artifactBuilder) {
  const artifactRoot = join(directory, 'artifact')
  await mkdir(artifactRoot, { recursive: true })
  await artifactBuilder(artifactRoot)
  const archiveName = 'desktop.tar.gz'
  const archiveDir = join(directory, 'dist', platformKey)
  await mkdir(archiveDir, { recursive: true })
  const archivePath = join(archiveDir, archiveName)
  const sha256 = await makeArchive(artifactRoot, archivePath)
  await writeFile(join(directory, 'dist', 'manifest.json'), JSON.stringify({
    version: '1.0.0',
    platforms: { [platformKey]: { path: `${platformKey}/${archiveName}`, sha256, kind: 'tar.gz' } },
  }))
  return { localRoot: join(directory, 'dist'), sha256, archivePath }
}

function installerConfig({ localRoot, managedRoot, platformKey = 'macos-arm64' }) {
  return {
    source: 'local',
    localRoot,
    managedRoot,
    platformKey,
    manifestUrl: '',
    executable: '',
    allowInsecureLocalhost: false,
  }
}

test('installs a local macOS artifact atomically and reuses it', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-install-'))
  const managedRoot = join(directory, 'managed')
  try {
    const source = await makeLocalSource(directory, 'macos-arm64', makeMacArtifact)
    const installer = new Installer({
      config: installerConfig({ localRoot: source.localRoot, managedRoot }),
      platform: 'darwin',
    })
    const first = await installer.ensureInstalled()
    assert.ok(first.entryPath.endsWith('.app'))
    assert.equal(await readFile(join(first.entryPath, 'Contents', 'Info.plist'), 'utf8'), '<plist/>')
    assert.equal(installer.health().state, 'installed')

    const current = JSON.parse(await readFile(join(managedRoot, 'current.json'), 'utf8'))
    assert.equal(current.version, '1.0.0')
    assert.equal(current.entryPath, first.entryPath)

    await rm(source.localRoot, { recursive: true, force: true })
    const second = await installer.ensureInstalled()
    assert.equal(second.entryPath, first.entryPath)
  } finally {
    await rm(directory, { recursive: true, force: true })
  }
})

test('reports missing local artifacts without throwing a generic error', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-missing-'))
  try {
    const installer = new Installer({
      config: installerConfig({ localRoot: join(directory, 'dist'), managedRoot: join(directory, 'managed') }),
      platform: 'darwin',
    })
    await assert.rejects(installer.ensureInstalled(), error => error.code === 'missing-source')
    assert.equal(installer.health().state, 'missing-source')
  } finally {
    await rm(directory, { recursive: true, force: true })
  }
})

test('rejects a checksum mismatch', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-sha-'))
  try {
    const source = await makeLocalSource(directory, 'macos-arm64', makeMacArtifact)
    const manifestPath = join(source.localRoot, 'manifest.json')
    const manifest = JSON.parse(await readFile(manifestPath, 'utf8'))
    manifest.platforms['macos-arm64'].sha256 = '0'.repeat(64)
    await writeFile(manifestPath, JSON.stringify(manifest))

    const installer = new Installer({
      config: installerConfig({ localRoot: source.localRoot, managedRoot: join(directory, 'managed') }),
      platform: 'darwin',
    })
    await assert.rejects(installer.ensureInstalled(), error => error.code === 'checksum-mismatch')
    assert.equal(installer.health().state, 'failed')
  } finally {
    await rm(directory, { recursive: true, force: true })
  }
})

test('finds a Windows exe and rejects unsafe archive entries', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-win-'))
  try {
    await makeWindowsArtifact(directory)
    const entry = await findEntry(directory, 'win32')
    assert.ok(entry?.endsWith('DSH Wake Lamp.exe'))
    assert.throws(() => safeTarEntries(['../evil']), error => error.code === 'unsafe-archive')
    assert.throws(() => safeTarEntries(['/tmp/evil']), error => error.code === 'unsafe-archive')
    assert.deepEqual(safeTarEntries(['a/b.txt', 'a/']), ['a/b.txt', 'a/'])
  } finally {
    await rm(directory, { recursive: true, force: true })
  }
})

test('downloads a remote artifact over loopback HTTP and verifies its checksum', async () => {
  const directory = await mkdtemp(join(tmpdir(), 'dsh-wakelamp-remote-'))
  const managedRoot = join(directory, 'managed')
  let server
  try {
    const source = await makeLocalSource(directory, 'macos-arm64', makeMacArtifact)
    const archive = await readFile(source.archivePath)
    server = createServer((req, res) => {
      if (req.url === '/manifest.json') {
        const body = JSON.stringify({
          version: '1.0.0',
          platforms: {
            'macos-arm64': { url: '/desktop.tar.gz', sha256: source.sha256, kind: 'tar.gz' },
          },
        })
        res.writeHead(200, { 'Content-Type': 'application/json' })
        res.end(body)
        return
      }
      if (req.url === '/desktop.tar.gz') {
        res.writeHead(200, { 'Content-Type': 'application/gzip', 'Content-Length': archive.length })
        res.end(archive)
        return
      }
      res.writeHead(404)
      res.end()
    })
    await new Promise(resolve => server.listen(0, '127.0.0.1', resolve))
    const port = server.address().port
    const installer = new Installer({
      config: {
        ...installerConfig({ localRoot: '', managedRoot }),
        source: 'remote',
        manifestUrl: `http://127.0.0.1:${port}/manifest.json`,
        allowInsecureLocalhost: true,
      },
      platform: 'darwin',
    })
    const result = await installer.ensureInstalled()
    assert.ok(result.entryPath.endsWith('.app'))
    assert.equal(installer.health().state, 'installed')
  } finally {
    if (server !== undefined) await new Promise(resolve => server.close(resolve))
    await rm(directory, { recursive: true, force: true })
  }
})
