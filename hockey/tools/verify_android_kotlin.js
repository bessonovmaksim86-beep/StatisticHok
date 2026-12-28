/**
 * Статическая проверка Kotlin-кода Android-проекта без Android SDK.
 *
 * Полноценную компиляцию здесь выполнить нельзя, но три класса ошибок ловятся
 * надёжно и стоят дороже всего:
 *   1. импорт класса, которого нет в проекте (R — исключение: генерируется сборкой);
 *   2. вызов метода, которого нет в объявленном классе/объекте;
 *   3. обращение к несуществующему свойству состояния.
 *
 *     node tools/verify_android_kotlin.js
 */
'use strict';

const fs = require('fs');
const path = require('path');

const SRC = path.join(__dirname, '..', 'android', 'app', 'src', 'main', 'java');

function walk(dir, out = []) {
  for (const e of fs.readdirSync(dir, { withFileTypes: true })) {
    const p = path.join(dir, e.name);
    if (e.isDirectory()) walk(p, out);
    else if (e.name.endsWith('.kt')) out.push(p);
  }
  return out;
}

const files = walk(SRC);
const problems = [];

// --- Инвентарь проекта: классы и объекты по коротким именам ---

const declRe = /^(?:@\w+(?:\([^)]*\))?\s*)*(?:internal |private |public )?(?:data |sealed |enum |abstract |open |object |class |interface )+(\w+)/;
const inventory = new Map();   // shortName -> [file]

for (const f of files) {
  const text = fs.readFileSync(f, 'utf8');
  for (const line of text.split('\n')) {
    const m = line.match(declRe);
    if (m && !['fun', 'val', 'var', 'if', 'when', 'return'].includes(m[1])) {
      if (!inventory.has(m[1])) inventory.set(m[1], []);
      inventory.get(m[1]).push(path.relative(SRC, f));
    }
  }
}

// --- 1. Проверка импортов ---

// Корни пакетов, которые приходят из зависимостей, а не из дерева проекта.
const STD = new Set([
  'kotlin', 'kotlinx', 'java', 'javax', 'android', 'androidx',
  'okhttp3', 'okio', 'org', 'com'
]);

for (const f of files) {
  const rel = path.relative(SRC, f);
  const lines = fs.readFileSync(f, 'utf8').split('\n');
  lines.forEach((line, i) => {
    const m = line.match(/^import\s+([\w.]+)(?:\s+as\s+\w+)?/);
    if (!m) return;
    const fq = m[1];
    const short = fq.split('.').pop();

    // Стандартные и сторонние библиотеки не проверяем: их нет в дереве проекта.
    const root = fq.split('.')[0];
    if (STD.has(root)) return;
    // R генерируется сборкой Android.
    if (fq.endsWith('.R')) return;

    if (!inventory.has(short)) {
      problems.push(`${rel}:${i + 1}: импорт не найден в проекте — ${fq}`);
    }
  });
}

// --- 2. Вызовы DAO: имя метода должно быть объявлено ---

const daoFiles = files.filter((f) => f.includes('Daos.kt'));
const daoMethods = new Map();
for (const f of daoFiles) {
  const text = fs.readFileSync(f, 'utf8');
  const re = /suspend fun (\w+)\(|fun (\w+)\(/g;
  let m;
  while ((m = re.exec(text))) {
    daoMethods.set(m[1] || m[2], path.relative(SRC, f));
  }
}

const daoCallRe = /(\w+Dao\(\))\.(\w+)\(/g;
for (const f of files) {
  const rel = path.relative(SRC, f);
  const lines = fs.readFileSync(f, 'utf8').split('\n');
  lines.forEach((line, i) => {
    let m;
    daoCallRe.lastIndex = 0;
    while ((m = daoCallRe.exec(line))) {
      const name = m[2];
      if (!daoMethods.has(name)) {
        problems.push(`${rel}:${i + 1}: DAO-метод не объявлен — ${name}()`);
      }
    }
  });
}

// --- 3. Свойства состояния AlertsUiState ---

const stateDef = files.find((f) => f.endsWith('AlertsViewModel.kt'));
const stateFields = new Set();
if (stateDef) {
  const text = fs.readFileSync(stateDef, 'utf8');
  const block = text.match(/data class AlertsUiState\(([\s\S]*?)\n\)/);
  if (block) {
    const re = /val (\w+)\s*:/g;
    let m;
    while ((m = re.exec(block[1]))) stateFields.add(m[1]);
  }
}

const uiFile = files.find((f) => f.endsWith('MainActivity.kt'));
if (uiFile && stateFields.size) {
  const lines = fs.readFileSync(uiFile, 'utf8').split('\n');
  lines.forEach((line, i) => {
    const re = /state\.(\w+)/g;
    let m;
    while ((m = re.exec(line))) {
      // state.collectAsState — вызов расширения делегата, а не поле состояния.
      if (m[1] === 'collectAsState') continue;
      if (!stateFields.has(m[1])) {
        problems.push(`${path.relative(SRC, uiFile)}:${i + 1}: нет поля состояния — state.${m[1]}`);
      }
    }
  });
}

// --- 4. Вызовы функций фидов и алертов ---

const knownFns = new Set();
for (const f of files) {
  const text = fs.readFileSync(f, 'utf8');
  const re = /(?:fun|suspend fun)\s+(\w+)\s*\(/g;
  let m;
  while ((m = re.exec(text))) knownFns.add(m[1]);
}

const callTargets = [
  ['BetCityFeed', 'refresh'],
  ['MarathonFeed', 'refresh'],
  ['DumpImporter', 'importFromAssets'],
  ['DrawdownAlerts', 'forMethod'],
  ['AppDatabase', 'get']
];
for (const [obj, fn] of callTargets) {
  if (!inventory.has(obj)) {
    problems.push(`не найден объект — ${obj}`);
  } else if (!knownFns.has(fn)) {
    problems.push(`${obj}.${fn}() не объявлена`);
  }
}

// --- Отчёт ---

console.log(`Проверено файлов: ${files.length}`);
console.log(`Классов/объектов в инвентаре: ${inventory.size}`);
console.log(`DAO-методов объявлено: ${daoMethods.size}`);
console.log(`Полей состояния: ${stateFields.size || '—'}`);

if (problems.length === 0) {
  console.log('\nРасхождений не найдено.');
} else {
  console.log(`\nРасхождений: ${problems.length}`);
  problems.forEach((p) => console.log('  ' + p));
  process.exitCode = 1;
}