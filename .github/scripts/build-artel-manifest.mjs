#!/usr/bin/env node
/*
 * Emits artel-manifest.json for a published Artel VodianoyBase release (Artel Registry & Release Manifest Spec v1).
 * Run in the main release job for the jar + Windows/Linux bundles, then in the separate macOS workflow to merge the
 * macOS bundle into the already published manifest:
 *
 *   node .github/scripts/build-artel-manifest.mjs --version 1.10.7 --tag v1.10.7 \
 *     --release-dir target/release-assets --notes-file .github/release/v1.10.7.md --platforms windows,linux,jar
 *   node .github/scripts/build-artel-manifest.mjs --version 1.10.7 --tag v1.10.7 \
 *     --release-dir target/release-assets --platforms macos \
 *     --merge-existing target/release-assets/artel-manifest.json
 *
 * The manifest is uploaded to the GitHub Release next to the artifacts. It contains the display name
 * "Artel VodianoyBase", the registry id "vodianoy-base", every downloadable artifact and its SHA-256/size.
 */
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const ID = 'vodianoy-base';
const DISPLAY_NAME = 'Artel VodianoyBase';
const REPO = 'artel-oss/VodianoyBase';

function fail(message) {
  console.error(`ERROR: ${message}`);
  process.exit(1);
}

function argument(name) {
  const index = process.argv.indexOf(name);
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : null;
}

function sha256(file) {
  return crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
}

function checkChecksum(file, digest) {
  const checksumFile = `${file}.sha256`;
  if (!fs.existsSync(checksumFile)) return;
  const expected = fs.readFileSync(checksumFile, 'utf8').trim().split(/\s+/)[0].toLowerCase();
  if (!/^[0-9a-f]{64}$/.test(expected)) fail(`Invalid SHA-256 file: ${checksumFile}`);
  if (expected !== digest) fail(`SHA-256 mismatch for ${path.basename(file)}`);
}

function main() {
  const version = argument('--version');
  if (!version) fail('--version is required');
  if (!/^\d+\.\d+\.\d+(?:-[0-9A-Za-z.-]+)?$/.test(version)) fail(`Invalid version: ${version}`);
  const tag = argument('--tag') || `v${version}`;
  if (tag !== `v${version}`) fail(`Tag ${tag} does not match version ${version}`);
  const releaseDir = path.resolve(argument('--release-dir') || path.join(ROOT, 'target', 'release-assets'));
  if (!fs.existsSync(releaseDir)) fail(`Release directory not found: ${releaseDir}`);
  const notesFile = argument('--notes-file');
  const notes = notesFile ? fs.readFileSync(path.resolve(ROOT, notesFile), 'utf8').trim() : '';
  const mergeExistingArg = argument('--merge-existing');
  const existing = mergeExistingArg
    ? JSON.parse(fs.readFileSync(path.resolve(ROOT, mergeExistingArg), 'utf8'))
    : null;
  if (existing) {
    if (existing.id !== ID || existing.name !== DISPLAY_NAME || existing.repo !== REPO) {
      fail('Existing manifest has a different id/name/repo');
    }
    if (existing.version !== version) fail(`Existing manifest version ${existing.version} does not match ${version}`);
    if (!Array.isArray(existing.artifacts)) fail('Existing manifest has no artifacts array');
  }

  const specs = [
    {
      key: 'windows', os: 'windows', arch: 'x64', type: 'zip',
      file: `${ID}-${version}-windows-x64.zip`,
      entry: 'VodianoyBase/VodianoyBase.exe',
    },
    {
      key: 'linux', os: 'linux', arch: 'x64', type: 'tar.gz',
      file: `${ID}-${version}-linux-x64.tar.gz`,
      entry: 'VodianoyBase/bin/VodianoyBase',
    },
    {
      key: 'macos', os: 'macos', arch: 'arm64', type: 'tar.gz',
      file: `${ID}-${version}-macos-arm64.tar.gz`,
      entry: 'VodianoyBase.app/Contents/MacOS/VodianoyBase',
    },
    {
      key: 'jar', os: 'any', arch: 'any', type: 'jar',
      file: `${ID}-${version}.jar`,
      entry: `${ID}-${version}.jar`,
    },
  ];

  const allKeys = specs.map((spec) => spec.key);
  const requestedKeys = (argument('--platforms') || allKeys.join(','))
      .split(',').map((key) => key.trim()).filter(Boolean);
  for (const key of requestedKeys) {
    if (!allKeys.includes(key)) fail(`Unknown platform: ${key}`);
  }
  if (requestedKeys.length === 0) fail('--platforms must list at least one artifact');

  // Keep the other artifacts when the macOS workflow later adds its archive to a manifest that was
  // already published by the main release job. A fresh manifest starts with an empty map.
  const byKey = new Map();
  if (existing) {
    for (const artifact of existing.artifacts) {
      const spec = specs.find((item) => item.os === artifact.os && item.arch === artifact.arch && item.type === artifact.type);
      if (spec) byKey.set(spec.key, artifact);
    }
  }
  for (const spec of specs.filter((item) => requestedKeys.includes(item.key))) {
    const file = path.join(releaseDir, spec.file);
    if (!fs.existsSync(file)) fail(`Missing release artifact: ${spec.file}`);
    const size = fs.statSync(file).size;
    if (size === 0) fail(`Empty release artifact: ${spec.file}`);
    const digest = sha256(file);
    checkChecksum(file, digest);
    byKey.set(spec.key, {
      os: spec.os,
      arch: spec.arch,
      type: spec.type,
      url: `https://github.com/${REPO}/releases/download/${tag}/${spec.file}`,
      sha256: digest,
      size,
      entry: spec.entry,
    });
  }
  const artifacts = specs.map((spec) => byKey.get(spec.key)).filter(Boolean);

  const manifest = existing
    ? { ...existing, artifacts }
    : {
        id: ID,
        name: DISPLAY_NAME,
        tagline: 'Git-like version control for PostgreSQL schemas',
        repo: REPO,
        runtime: 'bundled-jvm',
        preserve_files: ['pgvc-environments.json'],
        default_args: [],
        health_url: 'http://127.0.0.1:8765',
        version,
        released_at: new Date().toISOString().replace(/\.\d{3}Z$/, 'Z'),
        notes,
        artifacts,
      };
  const output = path.join(releaseDir, 'artel-manifest.json');
  fs.writeFileSync(output, `${JSON.stringify(manifest, null, 2)}\n`, 'utf8');
  console.log(`artel-manifest.json written: ${output}`);
  for (const artifact of artifacts) {
    console.log(`  ${artifact.os}/${artifact.arch} ${artifact.type} ${artifact.size} bytes ${artifact.sha256}`);
  }
}

main();
