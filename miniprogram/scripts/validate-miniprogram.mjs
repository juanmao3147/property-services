#!/usr/bin/env node
/**
 * 小区物业便民服务 · 小程序静态校验脚本
 * -------------------------------------------------
 * 不依赖任何 npm 包（Node 18+ 即可运行），不会执行 wx API。
 * 用法：
 *   node miniprogram/scripts/validate-miniprogram.mjs
 *
 * 校验内容：
 *  1. assets / app.json / 页面四件套 / 组件四件套齐全；
 *  2. 所有 JSON 可解析；
 *  3. 所有 JS（含 .mjs）通过 `node --check` 语法检查；
 *  4. app.json 中 pages 注册的页面均存在 .js/.json/.wxml/.wxss；
 *  5. tabBar 页面都在 pages 中，正常态 / 选中态 PNG 图标存在、为合法 PNG 且 ≤ 40KB；
 *  6. app.json / 页面 / 组件 usingComponents 引用的自定义组件四件套存在；
 *  7. 所有 WXML：标签配对、`wx:for` 必须带 `wx:key`、事件处理函数在同名 JS 中存在、`{{ }}` 配对；
 *  8. 所有 WXSS 花括号配对。
 *
 * 失败时打印错误并以 exit code 1 退出；CI 会执行本脚本。
 */
import fs from 'node:fs';
import path from 'node:path';
import { fileURLToPath } from 'node:url';
import { spawnSync } from 'node:child_process';

const HERE = path.dirname(fileURLToPath(import.meta.url));
const ROOT = path.resolve(HERE, '..');
const REL = (file) => path.relative(ROOT, file).split(path.sep).join('/');

const errors = [];
const warnings = [];
const stats = {
  json: 0,
  pages: 0,
  components: 0,
  js: 0,
  mjs: 0,
  wxml: 0,
  wxss: 0,
  tabIcons: 0,
};

const fail = (message) => errors.push(message);
const warn = (message) => warnings.push(message);

const SKIP_DIRS = new Set(['node_modules', 'miniprogram_npm', '.cache', 'upload', '.git']);

function walk(dir, filter, out = []) {
  for (const entry of fs.readdirSync(dir, { withFileTypes: true })) {
    if (entry.name === '.DS_Store') continue;
    const full = path.join(dir, entry.name);
    if (entry.isDirectory()) {
      if (SKIP_DIRS.has(entry.name)) continue;
      walk(full, filter, out);
    } else if (entry.isFile() && filter(full)) {
      out.push(full);
    }
  }
  return out;
}

function read(file) {
  return fs.readFileSync(file, 'utf8');
}

function lineAt(source, index) {
  return source.slice(0, index).split('\n').length;
}

/* ============================ 1. 必需文件 ============================ */

const REQUIRED = [
  'app.js',
  'app.json',
  'app.wxss',
  'project.config.json',
  'sitemap.json',
  'README.md',
  'config/index.js',
  'utils/request.js',
  'utils/auth.js',
  'utils/format.js',
  'utils/subscribe.js',
  'scripts/validate-miniprogram.mjs',
];

for (const rel of REQUIRED) {
  if (!fs.existsSync(path.join(ROOT, rel))) fail(`缺少必需文件：${rel}`);
}

/* ============================ 2. JSON ============================ */

let appJson = null;
let projectJson = null;
const jsonFiles = walk(ROOT, (file) => file.endsWith('.json'));

for (const file of jsonFiles) {
  stats.json += 1;
  try {
    const parsed = JSON.parse(read(file));
    if (file === path.join(ROOT, 'app.json')) appJson = parsed;
    if (file === path.join(ROOT, 'project.config.json')) projectJson = parsed;
  } catch (err) {
    fail(`JSON 解析失败 ${REL(file)}：${err.message}`);
  }
}

if (!appJson) fail('app.json 不存在或无法解析');
if (!projectJson) fail('project.config.json 不存在或无法解析');

if (projectJson) {
  if (projectJson.compileType !== 'miniprogram') {
    fail(`project.config.json：compileType 应为 "miniprogram"，当前为 ${JSON.stringify(projectJson.compileType)}`);
  }
  if (!projectJson.appid) fail('project.config.json：缺少 appid');
  if (!projectJson.setting || projectJson.setting.urlCheck !== false) {
    warn('project.config.json：建议 setting.urlCheck=false 以便本地 http 调试');
  }
  if (!projectJson.libVersion) warn('project.config.json：建议显式配置 libVersion（如 3.7.12）');
}

/* ============================ 3. 页面四件套 ============================ */

const pages = appJson && Array.isArray(appJson.pages) ? appJson.pages : [];
const pageSet = new Set();

if (!pages.length) fail('app.json：pages 为空');

for (const page of pages) {
  if (typeof page !== 'string' || !page) {
    fail(`app.json：pages 中存在非法页面路径：${JSON.stringify(page)}`);
    continue;
  }
  if (page.startsWith('/')) fail(`app.json：pages 路径不应以 / 开头：${page}`);
  if (pageSet.has(page)) fail(`app.json：pages 中页面重复：${page}`);
  pageSet.add(page);
  for (const ext of ['.js', '.json', '.wxml', '.wxss']) {
    const file = path.join(ROOT, page + ext);
    if (!fs.existsSync(file)) fail(`页面四件套缺失：${page}${ext}`);
  }
}
stats.pages = pages.length;

/* ============================ 4. tabBar ============================ */

function pngInfo(file) {
  const buf = fs.readFileSync(file);
  const sig = Buffer.from([0x89, 0x50, 0x4e, 0x47, 0x0d, 0x0a, 0x1a, 0x0a]);
  if (buf.length < 24 || !buf.subarray(0, 8).equals(sig)) return null;
  return { width: buf.readUInt32BE(16), height: buf.readUInt32BE(20), bytes: buf.length };
}

const tabBar = appJson && appJson.tabBar;
if (!tabBar || !Array.isArray(tabBar.list)) {
  fail('app.json：缺少 tabBar.list');
} else {
  if (tabBar.list.length < 2 || tabBar.list.length > 5) {
    fail(`app.json：tabBar.list 应为 2–5 项，当前 ${tabBar.list.length} 项`);
  }
  const seenTab = new Set();
  for (const item of tabBar.list) {
    if (!item || !item.pagePath) {
      fail('app.json：tabBar.list 存在缺少 pagePath 的项');
      continue;
    }
    if (!pageSet.has(item.pagePath)) fail(`app.json：tabBar 页面未在 pages 注册：${item.pagePath}`);
    if (seenTab.has(item.pagePath)) fail(`app.json：tabBar 页面重复：${item.pagePath}`);
    seenTab.add(item.pagePath);
    if (!item.text) warn(`app.json：tabBar 项 ${item.pagePath} 缺少 text`);
    for (const key of ['iconPath', 'selectedIconPath']) {
      const icon = item[key];
      if (!icon) {
        fail(`app.json：tabBar ${item.pagePath} 缺少 ${key}`);
        continue;
      }
      const iconFile = path.join(ROOT, icon);
      if (!fs.existsSync(iconFile)) {
        fail(`app.json：tabBar 图标不存在：${icon}`);
        continue;
      }
      if (!icon.endsWith('.png')) {
        warn(`tabBar 图标建议使用 PNG：${icon}`);
        continue;
      }
      const info = pngInfo(iconFile);
      if (!info) {
        fail(`tabBar 图标不是合法 PNG：${icon}`);
        continue;
      }
      if (info.bytes > 40 * 1024) fail(`tabBar 图标超过 40KB 限制：${icon}（${info.bytes} bytes）`);
      if (info.width !== 81 || info.height !== 81) {
        warn(`tabBar 图标推荐 81×81：${icon} 当前 ${info.width}×${info.height}`);
      }
      stats.tabIcons += 1;
    }
  }
}

/* ============================ 5. 自定义组件 ============================ */

const componentBases = new Set();

function checkUsingComponents(jsonFile, json) {
  if (!json || !json.usingComponents || typeof json.usingComponents !== 'object') return;
  for (const [name, spec] of Object.entries(json.usingComponents)) {
    if (typeof spec !== 'string' || !spec) {
      fail(`${REL(jsonFile)}：usingComponents.${name} 路径非法`);
      continue;
    }
    if (spec.startsWith('plugin://')) continue;
    const base = spec.startsWith('/')
      ? path.join(ROOT, spec.slice(1))
      : path.resolve(path.dirname(jsonFile), spec);
    let ok = true;
    for (const ext of ['.js', '.json', '.wxml', '.wxss']) {
      if (!fs.existsSync(base + ext)) {
        fail(`组件 ${name}（${spec}，声明于 ${REL(jsonFile)}）缺少 ${ext}`);
        ok = false;
      }
    }
    if (!ok) continue;
    componentBases.add(base);
    let compJson = null;
    try {
      compJson = JSON.parse(read(base + '.json'));
    } catch (err) {
      // JSON 解析错误已在全局 JSON 检查中报告
      continue;
    }
    if (compJson.component !== true) {
      fail(`组件 ${REL(base + '.json')}：缺少 "component": true`);
    }
    checkUsingComponents(base + '.json', compJson);
  }
}

checkUsingComponents(path.join(ROOT, 'app.json'), appJson);

const pageJsonFiles = pages.map((p) => path.join(ROOT, p + '.json')).filter((f) => fs.existsSync(f));
for (const file of pageJsonFiles) {
  try {
    checkUsingComponents(file, JSON.parse(read(file)));
  } catch (err) {
    // 已在 JSON 总检查中报告
  }
}
for (const base of Array.from(componentBases)) {
  try {
    checkUsingComponents(base + '.json', JSON.parse(read(base + '.json')));
  } catch (err) {
    // ignore
  }
}
stats.components = componentBases.size;

/* ============================ 6. JS 语法（node --check） ============================ */

const jsFiles = walk(ROOT, (file) => file.endsWith('.js'));
const mjsFiles = walk(ROOT, (file) => file.endsWith('.mjs'));

for (const file of jsFiles.concat(mjsFiles)) {
  if (file.endsWith('.mjs')) stats.mjs += 1;
  else stats.js += 1;
  const res = spawnSync(process.execPath, ['--check', file], { encoding: 'utf8' });
  if (res.status !== 0) {
    const detail = String(res.stderr || res.stdout || '')
      .trim()
      .split('\n')
      .slice(0, 4)
      .join(' | ');
    fail(`JS 语法错误 ${REL(file)}：${detail}`);
  }
}

/* ============================ 7. WXSS ============================ */

const wxssFiles = walk(ROOT, (file) => file.endsWith('.wxss'));
for (const file of wxssFiles) {
  stats.wxss += 1;
  const source = read(file).replace(/\/\*[\s\S]*?\*\//g, '');
  const open = (source.match(/{/g) || []).length;
  const close = (source.match(/}/g) || []).length;
  if (open !== close) fail(`WXSS 花括号不配对 ${REL(file)}：{ ${open} 个，} ${close} 个`);
}

/* ============================ 8. WXML ============================ */

const JS_METHOD_CACHE = new Map();

function collectJsMethods(jsFile) {
  if (JS_METHOD_CACHE.has(jsFile)) return JS_METHOD_CACHE.get(jsFile);
  const names = new Set();
  if (fs.existsSync(jsFile)) {
    const js = read(jsFile);
    // 对象方法简写 / 类方法：name(...) { 或 async name(...) {
    const re1 = /(?:^|[\s,{])(?:async\s+)?([A-Za-z_$][\w$]*)\s*\(/g;
    let m;
    while ((m = re1.exec(js))) names.add(m[1]);
    // name: function (...) / name: async function
    const re2 = /([A-Za-z_$][\w$]*)\s*:\s*(?:async\s+)?function\b/g;
    while ((m = re2.exec(js))) names.add(m[1]);
    // name: (...) => / name: async (...) =>
    const re3 = /([A-Za-z_$][\w$]*)\s*:\s*(?:async\s*)?\([^)]*\)\s*=>/g;
    while ((m = re3.exec(js))) names.add(m[1]);
  }
  JS_METHOD_CACHE.set(jsFile, names);
  return names;
}

function scanWxmlTags(source) {
  // 注释替换为等长空白，保留行号
  const s = source.replace(/<!--[\s\S]*?-->/g, (m) => m.replace(/[^\n]/g, ' '));
  const tags = [];
  let i = 0;
  while (i < s.length) {
    const lt = s.indexOf('<', i);
    if (lt === -1) break;
    let j = lt + 1;
    let closing = false;
    if (s[j] === '/') {
      closing = true;
      j += 1;
    }
    if (!/[A-Za-z]/.test(s[j] || '')) {
      i = lt + 1;
      continue;
    }
    let name = '';
    while (j < s.length && /[A-Za-z0-9_-]/.test(s[j])) {
      name += s[j];
      j += 1;
    }
    let quote = '';
    let attrs = '';
    let selfClosing = false;
    let foundEnd = false;
    while (j < s.length) {
      const c = s[j];
      if (quote) {
        if (c === quote) quote = '';
        attrs += c;
        j += 1;
        continue;
      }
      if (c === '"' || c === "'") {
        quote = c;
        attrs += c;
        j += 1;
        continue;
      }
      if (c === '/' && s[j + 1] === '>') {
        selfClosing = true;
        j += 2;
        foundEnd = true;
        break;
      }
      if (c === '>') {
        j += 1;
        foundEnd = true;
        break;
      }
      attrs += c;
      j += 1;
    }
    if (!foundEnd) {
      fail(`WXML 标签未正确结束：<${name}>（${REL(currentWxmlFile)}:${lineAt(s, lt)}）`);
      break;
    }
    tags.push({ name, closing, selfClosing, attrs, index: lt });
    i = j;
  }
  return tags;
}

let currentWxmlFile = '';
const wxmlFiles = walk(ROOT, (file) => file.endsWith('.wxml'));

for (const file of wxmlFiles) {
  currentWxmlFile = file;
  stats.wxml += 1;
  const source = read(file);
  const rel = REL(file);
  const tags = scanWxmlTags(source);

  // 8.1 标签配对
  const stack = [];
  for (const tag of tags) {
    if (tag.closing) {
      const top = stack.pop();
      if (!top) {
        fail(`WXML 多余的闭合标签 </${tag.name}>（${rel}:${lineAt(source, tag.index)}）`);
      } else if (top.name !== tag.name) {
        fail(
          `WXML 标签不匹配：<${top.name}>（${rel}:${lineAt(source, top.index)}）与 </${tag.name}>（${rel}:${lineAt(source, tag.index)}）`
        );
      }
    } else if (!tag.selfClosing) {
      stack.push(tag);
    }
  }
  for (const open of stack) {
    fail(`WXML 标签未闭合：<${open.name}>（${rel}:${lineAt(source, open.index)}）`);
  }

  // 8.2 wx:for 必须带 wx:key
  for (const tag of tags) {
    if (tag.closing) continue;
    if (/\bwx:for\s*=/.test(tag.attrs) && !/\bwx:key\s*=/.test(tag.attrs)) {
      fail(`WXML wx:for 缺少 wx:key：<${tag.name}>（${rel}:${lineAt(source, tag.index)}）`);
    }
  }

  // 8.3 事件处理函数必须存在于同名 JS
  const jsFile = file.replace(/\.wxml$/, '.js');
  const methods = collectJsMethods(jsFile);
  const eventRe = /\b(?:bind|catch|capture-bind|capture-catch|mut-bind):?([a-zA-Z]+)\s*=\s*"([^"]+)"/g;
  let eventMatch;
  while ((eventMatch = eventRe.exec(source))) {
    const handler = eventMatch[2].trim();
    if (!handler || handler.includes('{{')) continue;
    if (!/^[A-Za-z_$][\w$]*$/.test(handler)) {
      warn(`WXML 事件处理函数名不是简单标识符：${handler}（${rel}）`);
      continue;
    }
    if (!methods.has(handler)) {
      fail(
        `WXML 事件处理函数不存在：${handler}（${rel}，${jsFile ? REL(jsFile) : '缺少 JS'}）`
      );
    }
  }

  // 8.4 {{ }} 配对
  const openMustache = (source.match(/\{\{/g) || []).length;
  const closeMustache = (source.match(/\}\}/g) || []).length;
  if (openMustache !== closeMustache) {
    fail(`WXML 插值花括号不配对：{{ ${openMustache} 个，}} ${closeMustache} 个（${rel}）`);
  }
}

/* ============================ 9. 输出统计 ============================ */

const color = (code, text) => (process.stdout.isTTY ? `\x1b[${code}m${text}\x1b[0m` : text);

console.log('');
console.log(color(1, '🧭 小区物业便民服务 · 小程序静态校验'));
console.log(`   根目录：${ROOT}`);
console.log(
  `   统计：页面 ${stats.pages} · 组件 ${stats.components} · JSON ${stats.json} · JS ${stats.js + stats.mjs} · WXML ${stats.wxml} · WXSS ${stats.wxss} · tab 图标 ${stats.tabIcons}`
);

if (warnings.length) {
  console.log('');
  console.log(color(33, `⚠️  警告（${warnings.length}）：`));
  for (const message of warnings) console.log(`   - ${message}`);
}

if (errors.length) {
  console.log('');
  console.error(color(31, `✗ 校验失败，共 ${errors.length} 个错误：`));
  for (const message of errors) console.error(`   - ${message}`);
  console.error('');
  process.exit(1);
}

console.log('');
console.log(color(32, '✓ JSON 解析、JS 语法（node --check）、页面四件套、tabBar 图标、组件引用、WXML 标签/键/事件、WXSS 花括号 全部通过'));
console.log(color(32, `✅ 校验通过（${stats.pages} 个页面，${stats.components} 个组件，${stats.tabIcons} 个 tab 图标）`));
console.log('');
