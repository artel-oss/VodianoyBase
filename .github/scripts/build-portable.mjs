#!/usr/bin/env node
/*
 * Builds the portable Artel VodianoyBase bundle for the current operating system with a bundled Java runtime.
 *
 * Run after `mvn -DskipTests package`:
 *   node .github/scripts/build-portable.mjs [--version 1.10.2]
 *
 * Output: target/portable/dist/vodianoy-base-<version>-<windows|linux|macos>-<arch>.zip|.tar.gz and its .sha256.
 * jpackage can only build for the OS it runs on, so the release workflow runs this script on Windows, Linux and macOS.
 * The jar stays the small cross-platform artifact; the portable bundle is for machines without a JRE.
 */
import { spawnSync } from 'node:child_process';
import crypto from 'node:crypto';
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';

const ROOT = path.resolve(path.dirname(fileURLToPath(import.meta.url)), '..', '..');
const TARGET = path.join(ROOT, 'target');
const PORTABLE = path.join(TARGET, 'portable');
const INPUT = path.join(PORTABLE, 'input');
const DEST = path.join(PORTABLE, 'dest');
const DIST = path.join(PORTABLE, 'dist');

// Modules used by Spring Boot, Tomcat, Jackson, HikariCP, PostgreSQL JDBC, Logback and the i18n/DB drivers.
// The full JDK is not needed: no compiler, JShell, debugger, JavaFX, etc.
const MODULES = [
  'java.base', 'java.logging', 'java.sql', 'java.naming', 'java.management', 'java.instrument',
  'java.security.jgss', 'jdk.unsupported', 'jdk.crypto.ec', 'jdk.localedata', 'java.desktop',
  'java.xml', 'jdk.zipfs', 'jdk.charsets', 'java.prefs',
].join(',');

function fail(message) {
  console.error(`ERROR: ${message}`);
  process.exit(1);
}

function run(command, args) {
  console.log(`> ${command} ${args.join(' ')}`);
  const result = spawnSync(command, args, { cwd: ROOT, stdio: 'inherit' });
  if (result.error) fail(`Cannot run ${command}: ${result.error.message}`);
  if (result.status !== 0) fail(`${command} exited with code ${result.status}`);
}

function javaTool(name) {
  const exe = process.platform === 'win32' ? `${name}.exe` : name;
  if (process.env.JAVA_HOME) {
    const candidate = path.join(process.env.JAVA_HOME, 'bin', exe);
    if (fs.existsSync(candidate)) return candidate;
  }
  return exe;
}

function pomVersion() {
  const pom = fs.readFileSync(path.join(ROOT, 'pom.xml'), 'utf8');
  const match = /<artifactId>VodianoyBase<\/artifactId>\s*<version>([^<]+)<\/version>/.exec(pom);
  if (!match) fail('Cannot find the VodianoyBase version in pom.xml');
  return match[1].trim();
}

function argument(name) {
  const index = process.argv.indexOf(name);
  return index >= 0 && process.argv[index + 1] ? process.argv[index + 1] : null;
}

function psQuote(value) {
  return `'${value.replace(/'/g, "''")}'`;
}

function portableReadme(version, platform) {
  const runLine = platform === 'win'
    ? 'Start VodianoyBase.exe (keep the console window open while the application is running).'
    : platform === 'mac'
      ? 'Open VodianoyBase.app (right-click → Open the first time if Gatekeeper warns about an unsigned app).'
      : 'Run ./bin/VodianoyBase from this folder.';
  const portLine = platform === 'win'
    ? 'VodianoyBase.exe --server.port=9000'
    : platform === 'mac'
      ? 'VodianoyBase.app/Contents/MacOS/VodianoyBase --server.port=9000'
      : './bin/VodianoyBase --server.port=9000';
  const configPath = platform === 'win'
    ? '%LOCALAPPDATA%\\Artel\\VodianoyBase\\pgvc-environments.json'
    : platform === 'mac'
      ? '~/Library/Application Support/Artel/VodianoyBase/pgvc-environments.json'
      : '${XDG_CONFIG_HOME:-~/.config}/artel/vodianoy-base/pgvc-environments.json';
  return [
    `Artel VodianoyBase ${version} — portable`,
    '',
    'Java is bundled with this distribution: no JRE or JDK needs to be installed.',
    '',
    'Start',
    '  1. Extract the archive to any folder.',
    `  2. ${runLine}`,
    '  3. Artel VodianoyBase opens http://localhost:8765 in your default browser automatically.',
    '     If it did not open, enter the address manually.',
    '',
    `Configuration and settings are stored per user in ${configPath} and pgvc-settings.json next to it.`,
    'On first start, an older pgvc-environments.json or pgvc-settings.json from the current folder or the old',
    'portable folder is moved there only when the new file does not exist yet.',
    'Use --pgvc.environments-file=<path> to keep a custom/portable configuration file.',
    'The first start creates this file when it is missing. Keep it private: passwords are stored in plain text.',
    '',
    'Another port',
    `  ${portLine}`,
    '',
    'Stop',
    '  Close the console window (Windows) or terminate the VodianoyBase process.',
    '',
    'The usual self-contained vodianoy-base-<version>.jar is still published for machines with Java 17+.',
    'The portable bundle includes an OpenJDK runtime built by jpackage; see LICENSE and NOTICE.',
    '',
  ].join('\n');
}

function zipFolder(folder, archive) {
  const command = `$ErrorActionPreference = 'Stop'; Compress-Archive -Path ${psQuote(folder)} -DestinationPath ${psQuote(archive)} -Force`;
  run('powershell.exe', ['-NoLogo', '-NoProfile', '-NonInteractive', '-Command', command]);
}

function checksum(file) {
  const digest = crypto.createHash('sha256').update(fs.readFileSync(file)).digest('hex');
  const line = `${digest}  ${path.basename(file)}\n`;
  fs.writeFileSync(`${file}.sha256`, line);
  console.log(line.trim());
}

function main() {
  const platform = process.platform === 'win32' ? 'win' : process.platform === 'darwin' ? 'mac' : 'linux';
  const expectedPlatform = process.platform === 'win32' ? 'windows' : process.platform === 'darwin' ? 'macos' : 'linux';
  const arch = process.arch === 'arm64' ? 'arm64' : process.arch === 'x64' ? 'x64' : process.arch;
  const version = argument('--version') || pomVersion();
  if (version !== pomVersion()) fail(`--version ${version} does not match pom.xml (${pomVersion()})`);
  if (!/^\d+\.\d+\.\d+([.-][0-9A-Za-z.-]+)?$/.test(version)) fail(`Invalid application version: ${version}`);
  if (platform === 'linux' && !['x64', 'arm64'].includes(arch)) fail(`Unsupported Linux architecture: ${arch}`);
  const jar = path.join(TARGET, `vodianoy-base-${version}.jar`);
  if (!fs.existsSync(jar)) fail(`${jar} not found; run "mvn -B -ntp -DskipTests package" first`);
  const jpackage = javaTool('jpackage');
  if (spawnSync(jpackage, ['--version'], { stdio: 'ignore' }).status !== 0) {
    fail(`jpackage is not available at ${jpackage}; use a full JDK 17+`);
  }

  fs.rmSync(PORTABLE, { recursive: true, force: true });
  fs.mkdirSync(INPUT, { recursive: true });
  fs.mkdirSync(DIST, { recursive: true });
  fs.copyFileSync(jar, path.join(INPUT, path.basename(jar)));

  const args = [
    '--type', 'app-image',
    '--name', 'VodianoyBase',
    '--app-version', version,
    '--input', INPUT,
    '--main-jar', path.basename(jar),
    '--main-class', 'org.springframework.boot.loader.launch.JarLauncher',
    '--dest', DEST,
    '--add-modules', MODULES,
    '--java-options', '-Dfile.encoding=UTF-8',
    '--java-options', '-Dpgvc.open-browser=true',
  ];
  if (process.platform === 'win32') {
    // A visible console gives the user the startup log and a clear way to stop the local server.
    args.push('--win-console');
  }
  run(jpackage, args);

  const entries = fs.readdirSync(DEST).filter((name) => fs.statSync(path.join(DEST, name)).isDirectory());
  if (entries.length !== 1) fail(`Expected one jpackage app-image folder in ${DEST}, found: ${entries.join(', ') || '(none)'}`);
  const appEntry = entries[0];
  const appDir = path.join(DEST, appEntry);
  fs.copyFileSync(path.join(ROOT, 'LICENSE'), path.join(appDir, 'LICENSE'));
  fs.copyFileSync(path.join(ROOT, 'NOTICE'), path.join(appDir, 'NOTICE'));
  fs.writeFileSync(path.join(appDir, 'README-PORTABLE.txt'), portableReadme(version, platform), 'utf8');

  const archiveName = `vodianoy-base-${version}-${expectedPlatform}-${arch}.${platform === 'win' ? 'zip' : 'tar.gz'}`;
  const archive = path.join(DIST, archiveName);
  if (platform === 'win') {
    zipFolder(appDir, archive);
  } else {
    run('tar', ['-czf', archive, '-C', DEST, appEntry]);
  }
  if (!fs.existsSync(archive) || fs.statSync(archive).size === 0) fail(`Archive was not created: ${archive}`);
  checksum(archive);
  const mb = (fs.statSync(archive).size / 1024 / 1024).toFixed(1);
  console.log(`\nPortable bundle: ${archive} (${mb} MB)`);
}

main();
