'use strict';
const assert = require('node:assert/strict');
const fs = require('node:fs');
const os = require('node:os');
const path = require('node:path');
const { execFileSync, spawnSync } = require('node:child_process');

const root = path.join(__dirname, '..');
const workflow = fs.readFileSync(path.join(root, '.github/workflows/build-apk.yml'), 'utf8');
const gradle = fs.readFileSync(path.join(root, 'android/app/build.gradle'), 'utf8');
const rules = fs.readFileSync(path.join(root, 'android/app/proguard-rules.pro'), 'utf8');
const panduan = fs.readFileSync(path.join(root, 'docs/panduan-teknis.md'), 'utf8');
const notesScript = path.join(root, 'scripts/generate-release-notes.sh');
const signingScript = path.join(root, 'scripts/prepare-release-signing.sh');
const iconVerifyScript = path.join(root, 'scripts/verify-apk-icon-resources.sh');
const signingSource = fs.readFileSync(signingScript, 'utf8');
const configSource = fs.readFileSync(path.join(root, 'www/js/01-config.js'), 'utf8');
const injectScript = path.join(root, 'scripts/inject-ai-token.mjs');

// Release mode stays optimized and signs with protected GitHub Actions inputs.
assert.match(gradle, /versionCode 100005/);
assert.match(gradle, /versionName "1\.6-release\.5\.1"/);
assert.match(gradle, /minifyEnabled true/);
assert.match(gradle, /shrinkResources true/);
assert.match(gradle, /proguard-android-optimize\.txt/);
assert.match(gradle, /signingConfig signingConfigs\.release/);
assert.match(rules, /@com\.getcapacitor\.annotation\.CapacitorPlugin/);
assert.match(rules, /@com\.getcapacitor\.PluginMethod/);

assert.match(workflow, /name: Build Release APK/);
assert.match(workflow, /uses: actions\/checkout@v7\.0\.1/);
assert.match(workflow, /uses: actions\/setup-node@v7\.2\.0/);
assert.match(workflow, /node-version: 20/);
assert.match(workflow, /workflow_dispatch:/);
assert.match(workflow, /branches: \[main, master\]/);
assert.match(workflow, /permissions:\n  contents: write/);
assert.match(workflow, /VERSION_CODE=\$\(\(100005 \+ RUN_NUMBER\)\)/);
assert.match(workflow, /assembleRelease/);
assert.doesNotMatch(workflow, /assembleDebug|apk\/debug\/app-debug\.apk|StokHP-debug/);
assert.match(workflow, /applicationId proyek berubah/);
assert.match(workflow, /uses: actions\/upload-artifact@v7\.0\.0/);
assert.match(workflow, /name: StokHP-\$\{\{ steps\.version\.outputs\.name \}\}/);
assert.match(workflow, /retention-days: 14/);
assert.match(workflow, /verify --verbose --print-certs/);
assert.match(workflow, /keytool -exportcert/);
assert.match(workflow, /EXPECTED_VERSION_CODE/);
assert.match(workflow, /EXPECTED_VERSION_NAME/);
assert.match(workflow, /STOKY_KEYSTORE_BASE64/);
assert.match(workflow, /STOKY_KEYSTORE_PASSWORD/);
assert.match(workflow, /STOKY_KEY_ALIAS/);
assert.match(workflow, /STOKY_KEY_PASSWORD/);
assert.match(workflow, /Siapkan signing key release dari GitHub Secrets/);
assert.match(signingSource, /Tidak ada APK debug yang akan dipublikasikan sebagai Release/);
assert.match(workflow, /uses: softprops\/action-gh-release@v3\.1\.0/);
assert.match(workflow, /RELEASE_TAG="v\$\{VERSION_NAME\}"/);
assert.match(workflow, /VERSION_NAME="1\.6\.\$\{RUN_NUMBER\}\.\$\{RUN_ATTEMPT\}"/);
assert.doesNotMatch(workflow, /release-\$\{RUN_ID\}|debug-build/);
assert.match(workflow, /files: \$\{\{ steps\.version\.outputs\.apk_file \}\}/);
assert.match(workflow, /prerelease: false/);
assert.match(workflow, /body_path: release-notes\.md/);
assert.doesNotMatch(workflow, /releases\/generate-notes|Full Changelog/);
assert.doesNotMatch(workflow, /dump xmltree "\$APK" res\/mipmap-anydpi-v26\/ic_launcher\.xml/);
assert.doesNotMatch(workflow, /dump xmltree "\$APK" res\/drawable-v24\/ic_launcher_foreground\.xml/);
assert.match(workflow, /bash scripts\/verify-apk-icon-resources\.sh/);

// Token Worker AI: repo hanya menyimpan placeholder; nilai asli disuntikkan saat build dari GitHub Secret.
assert.match(configSource, /const AI_APP_TOKEN = '';/);
assert.doesNotMatch(configSource, /const AI_APP_TOKEN = '[^']+'/);
assert.match(workflow, /AI_APP_TOKEN_SECRET: \$\{\{ secrets\.AI_APP_TOKEN \}\}/);
assert.match(workflow, /node scripts\/inject-ai-token\.mjs www\/js\/01-config\.js/);
assert.match(workflow, /node scripts\/inject-ai-token\.mjs android\/app\/src\/main\/assets\/public\/js\/01-config\.js --verify/);
const injectPosition = workflow.indexOf('node scripts/inject-ai-token.mjs www/js/01-config.js');
const bundleVerifyPosition = workflow.indexOf('--verify');
const syncPosition = workflow.indexOf('name: Sync Capacitor Android');
assert.ok(injectPosition > 0 && injectPosition < syncPosition, 'token Worker AI harus disuntikkan sebelum cap sync agar ikut masuk APK');
assert.ok(bundleVerifyPosition > syncPosition, 'verifikasi token di aset ter-bundle dijalankan setelah cap sync');

const tokenTmp = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-ai-token-'));
try {
  const sample = path.join(tokenTmp, '01-config.js');
  fs.writeFileSync(sample, "const AI_ENDPOINT = 'https://contoh.invalid/analyze';\n      const AI_APP_TOKEN = '';\n");
  const injected = spawnSync(process.execPath, [injectScript, sample], { encoding: 'utf8', env: { ...process.env, AI_APP_TOKEN_SECRET: 'RahasiaUji123' } });
  assert.equal(injected.status, 0, injected.stderr);
  assert.doesNotMatch(injected.stdout + injected.stderr, /RahasiaUji123/);
  assert.match(fs.readFileSync(sample, 'utf8'), /const AI_APP_TOKEN = 'RahasiaUji123';/);
  const verified = spawnSync(process.execPath, [injectScript, sample, '--verify'], { encoding: 'utf8', env: { ...process.env, AI_APP_TOKEN_SECRET: 'RahasiaUji123' } });
  assert.equal(verified.status, 0, verified.stderr);
  assert.doesNotMatch(verified.stdout + verified.stderr, /RahasiaUji123/);
  const tanpaSecret = spawnSync(process.execPath, [injectScript, sample], { encoding: 'utf8', env: { ...process.env, AI_APP_TOKEN_SECRET: '' } });
  assert.equal(tanpaSecret.status, 0, tanpaSecret.stderr);
  assert.match(tanpaSecret.stdout, /PERINGATAN/);
} finally { fs.rmSync(tokenTmp, { recursive: true, force: true }); }
const iconScriptSource = fs.readFileSync(iconVerifyScript, 'utf8');
for (const resource of ['mipmap/ic_launcher', 'mipmap/ic_launcher_round', 'drawable/ic_launcher_foreground', 'drawable/ic_launcher_monochrome', 'color/ic_launcher_background']) assert.ok(iconScriptSource.includes(resource), `missing launcher resource check: ${resource}`);
const iconTmp = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-icon-resources-'));
try {
  const resourcesFile = path.join(iconTmp, 'aapt-resources.txt');
  const names = ['mipmap/ic_launcher', 'mipmap/ic_launcher_round', 'drawable/ic_launcher_foreground', 'drawable/ic_launcher_monochrome', 'color/ic_launcher_background'];
  fs.writeFileSync(resourcesFile, names.map((name, i) => `resource 0x7f0800${i} com.stoky.kyy:${name}: t=0x03`).join('\n') + '\n');
  const pass = spawnSync('bash', [iconVerifyScript, resourcesFile, 'com.stoky.kyy'], { encoding: 'utf8' });
  assert.equal(pass.status, 0, pass.stderr);
  fs.writeFileSync(resourcesFile, 'resource 0x7f080001 com.stoky.kyy:mipmap/ic_launcher: t=0x03\n');
  const fail = spawnSync('bash', [iconVerifyScript, resourcesFile, 'com.stoky.kyy'], { encoding: 'utf8' });
  assert.equal(fail.status, 1);
  assert.match(fail.stderr, /resource ikon APK tidak terpaket/);
} finally { fs.rmSync(iconTmp, { recursive: true, force: true }); }
const verifyPosition = workflow.indexOf('name: Verifikasi signature release, package, versi, izin, dan ikon APK');
const uploadPosition = workflow.indexOf('name: Upload Artifact APK release installable');
const releasePosition = workflow.indexOf('name: Buat GitHub Release resmi dan lampirkan APK release');
assert.ok(verifyPosition >= 0 && verifyPosition < uploadPosition, 'artifact must be uploaded only after full APK verification');
assert.ok(verifyPosition < releasePosition, 'GitHub Release must be created only after full APK verification');

assert.match(panduan, /APK \\?\*\*release bertanda tangan release/);
assert.match(panduan, /Settings → Secrets and variables → Actions/);
assert.match(panduan, /bukan hanya tautan Full Changelog/);
assert.match(panduan, /uninstall menghapus seluruh data lokal/);
assert.match(panduan, /tidak ada fallback debug/);
assert.match(panduan, /HTML\/JavaScript di dalam WebView tidak diobfuscate oleh R8/);

// Exercise the notes generator against a real temporary git history.
function git(cwd, ...args) { return execFileSync('git', args, { cwd, encoding: 'utf8' }).trim(); }
function runNotes(repo, version) {
  const target = git(repo, 'rev-parse', 'HEAD');
  const result = spawnSync('bash', [notesScript], {
    cwd: repo,
    encoding: 'utf8',
    env: { ...process.env, RELEASE_TAG: `v${version}`, TARGET_COMMIT: target,
      VERSION_NAME: version, APK_FILE: `StokHP-${version}.apk`, RELEASE_NOTES_FILE: 'release-notes.md' }
  });
  assert.equal(result.status, 0, result.stderr);
  return fs.readFileSync(path.join(repo, 'release-notes.md'), 'utf8');
}
const notesTmp = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-release-notes-'));
try {
  const repo = path.join(notesTmp, 'history'); fs.mkdirSync(repo); git(repo, 'init', '-q');
  git(repo, 'config', 'user.email', 'test@example.invalid'); git(repo, 'config', 'user.name', 'Release Test');
  fs.mkdirSync(path.join(repo, 'docs'), { recursive: true }); fs.writeFileSync(path.join(repo, 'docs/base.txt'), 'base');
  git(repo, 'add', '.'); git(repo, 'commit', '-qm', 'baseline'); git(repo, 'tag', 'v1.0');
  for (const f of ['www/js/06-receipt-ocr.js', 'www/js/05-export-settings.js', 'www/index.html', 'www/css/styles.css', 'android-native/ShortcutPlugin.java']) {
    const dest = path.join(repo, f); fs.mkdirSync(path.dirname(dest), { recursive: true }); fs.writeFileSync(dest, '// changed');
  }
  git(repo, 'add', '.'); git(repo, 'commit', '-qm', 'Update app sources');
  const generated = runNotes(repo, '1.6.6.1');
  assert.match(generated, /Impor nota kini mencocokkan barang dengan Stok/);
  assert.match(generated, /Pintasan layar utama diminta lewat launcher Android/);
  assert.match(generated, /Tampilan Home dan Pengaturan dirapikan/);
  assert.match(generated, /StokHP-1\.6\.6\.1\.apk/);
  assert.match(generated, /Tanda tangan: release/);
  assert.doesNotMatch(generated, /Full Changelog|github\.com\/.*compare|^\s*\[[^\]]+\]\(/m);

  const first = path.join(notesTmp, 'first'); fs.mkdirSync(first); git(first, 'init', '-q');
  git(first, 'config', 'user.email', 'test@example.invalid'); git(first, 'config', 'user.name', 'Release Test');
  fs.writeFileSync(path.join(first, 'README.md'), 'first'); git(first, 'add', '.'); git(first, 'commit', '-qm', 'first source');
  const fallback = runNotes(first, '1.0.0');
  assert.match(fallback, /rincian perubahan sejak versi sebelumnya belum tersedia/i);
  assert.doesNotMatch(fallback, /Full Changelog/);

  const commits = path.join(notesTmp, 'commit-title'); fs.mkdirSync(commits); git(commits, 'init', '-q');
  git(commits, 'config', 'user.email', 'test@example.invalid'); git(commits, 'config', 'user.name', 'Release Test');
  fs.mkdirSync(path.join(commits, 'docs'), { recursive: true }); fs.writeFileSync(path.join(commits, 'docs/base.md'), 'base');
  git(commits, 'add', '.'); git(commits, 'commit', '-qm', 'baseline'); git(commits, 'tag', 'v1.0');
  fs.writeFileSync(path.join(commits, 'docs/base.md'), 'updated'); git(commits, 'add', '.'); git(commits, 'commit', '-qm', 'Pintasan layar utama Android');
  const commitSummary = runNotes(commits, '1.1.0');
  assert.match(commitSummary, /Pintasan layar utama diminta lewat launcher Android/);
} finally { fs.rmSync(notesTmp, { recursive: true, force: true }); }

// Missing signing secrets must fail clearly before a build, never fall back to debug.
const missingTmp = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-signing-missing-'));
try {
  const missing = spawnSync('bash', [signingScript], { encoding: 'utf8', env: {
    ...process.env, RUNNER_TEMP: missingTmp, GITHUB_ENV: path.join(missingTmp, 'github-env'),
    STOKY_KEYSTORE_BASE64: '', STOKY_KEYSTORE_PASSWORD: '', STOKY_KEY_ALIAS: '', STOKY_KEY_PASSWORD: ''
  }});
  assert.equal(missing.status, 2);
  assert.match(missing.stderr, /STOKY_KEYSTORE_BASE64/);
  assert.match(missing.stderr, /Tidak ada APK debug/);
  assert.doesNotMatch(missing.stderr, /assembleDebug/);
  assert.equal(fs.existsSync(path.join(missingTmp, 'github-env')), false);
} finally { fs.rmSync(missingTmp, { recursive: true, force: true }); }

// Keystore decoding still uses a throwaway test key; this key is never built or published.
// keytool needs a JDK (provided by actions/setup-java in CI), so the check is skipped with a clear
// message on machines without one instead of failing the whole suite. In CI it stays mandatory.
const hasKeytool = spawnSync('keytool', ['-help'], { stdio: 'ignore' }).error === undefined;
if (!hasKeytool) {
  console.log('Uji signing keystore dilewati: keytool/JDK tidak tersedia di mesin ini (validasi tetap dijalankan di CI).');
  if (process.env.GITHUB_ACTIONS === 'true') throw new Error('keytool wajib tersedia di runner GitHub Actions: periksa langkah actions/setup-java.');
}
const validTmp = fs.mkdtempSync(path.join(os.tmpdir(), 'stoky-signing-valid-'));
try {
  if (hasKeytool) {
    const sourceKey = path.join(validTmp, 'test-only.jks');
    execFileSync('keytool', ['-genkeypair', '-noprompt', '-keystore', sourceKey, '-storepass', 'TempTestPass123', '-keypass', 'TempTestPass123', '-alias', 'test-only', '-dname', 'CN=Stoky Test Only', '-keyalg', 'RSA', '-validity', '1'], { stdio: 'ignore' });
    const encoded = execFileSync('base64', ['-w0', sourceKey], { encoding: 'utf8' });
    const envFile = path.join(validTmp, 'github-env');
    const prepared = spawnSync('bash', [signingScript], { encoding: 'utf8', env: {
      ...process.env, RUNNER_TEMP: validTmp, GITHUB_ENV: envFile,
      STOKY_KEYSTORE_BASE64: encoded, STOKY_KEYSTORE_PASSWORD: 'TempTestPass123',
      STOKY_KEY_ALIAS: 'test-only', STOKY_KEY_PASSWORD: 'TempTestPass123'
    }});
    assert.equal(prepared.status, 0, prepared.stderr);
    assert.doesNotMatch(prepared.stdout + prepared.stderr, /TempTestPass123|test-only\.jks/);
    const created = fs.readFileSync(envFile, 'utf8').match(/^STOKY_KEYSTORE_FILE=(.+)$/m);
    assert.ok(created);
    assert.ok(fs.statSync(created[1]).size > 0);
    assert.equal(fs.statSync(created[1]).mode & 0o777, 0o600);
  }
} finally { fs.rmSync(validTmp, { recursive: true, force: true }); }

console.log('Uji Release lulus: signing release wajib, APK non-debug tervalidasi, body catatan Indonesia langsung, fallback aman, dan secret tidak ditampilkan.');
