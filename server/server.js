'use strict';

/**
 * HKWL 校园助手课表分享服务
 * 零依赖 Node 脚本，默认挂在 https://school.hkwl1.cn/campus/ 下（可用 PATH_PREFIX 改前缀）。
 *
 *   POST /campus/api/timetable        body = 课表 JSON   -> {"code":"xxxxxxxx","url":"..."}
 *   GET  /campus/api/timetable/{code}                     -> 课表 JSON
 *   GET  /campus/{code}                                   -> 浏览器预览页
 *
 * 数据落盘在 DATA_DIR/<code>.json，不写数据库，方便备份和手动删。
 */

const http = require('http');
const fs = require('fs');
const path = require('path');
const crypto = require('crypto');

const PORT = Number(process.env.PORT || 3001);
const DATA_DIR = process.env.DATA_DIR || '/var/lib/hkwl-school';
const BASE_URL = (process.env.BASE_URL || 'https://school.hkwl1.cn').replace(/\/+$/, '');
const PREFIX = (process.env.PATH_PREFIX || '/campus').replace(/\/+$/, '');

// 去掉 0/O、1/l/I 这些手输容易看错的字符，剩 56 个
const ALPHABET = 'abcdefghijkmnpqrstuvwxyzABCDEFGHJKLMNPQRSTUVWXYZ23456789';
const CODE_LEN = 8;
const MAX_BODY = 64 * 1024;

fs.mkdirSync(DATA_DIR, { recursive: true });

function newCode() {
  let out = '';
  for (let i = 0; i < CODE_LEN; i++) out += ALPHABET[crypto.randomInt(ALPHABET.length)];
  return out;
}

function isValidCode(code) {
  if (typeof code !== 'string' || code.length !== CODE_LEN) return false;
  for (const ch of code) if (!ALPHABET.includes(ch)) return false;
  return true;
}

function fileOf(code) {
  return path.join(DATA_DIR, code + '.json');
}

function readBody(req) {
  return new Promise((resolve, reject) => {
    let size = 0;
    const chunks = [];
    req.on('data', (c) => {
      size += c.length;
      if (size > MAX_BODY) {
        req.destroy();
        reject(new Error('body too large'));
        return;
      }
      chunks.push(c);
    });
    req.on('end', () => resolve(Buffer.concat(chunks).toString('utf8')));
    req.on('error', reject);
  });
}

function send(res, status, body, type) {
  res.writeHead(status, {
    'Content-Type': type || 'application/json; charset=utf-8',
    'Access-Control-Allow-Origin': '*',
    'Access-Control-Allow-Methods': 'GET,POST,OPTIONS',
    'Access-Control-Allow-Headers': 'Content-Type',
    'Cache-Control': 'no-store'
  });
  res.end(body);
}

function esc(s) {
  return String(s).replace(/[&<>"']/g, (c) => ({
    '&': '&amp;',
    '<': '&lt;',
    '>': '&gt;',
    '"': '&quot;',
    "'": '&#39;'
  }[c]));
}

const DAY_NAMES = ['周一', '周二', '周三', '周四', '周五', '周六', '周日'];

function renderPage(data, code) {
  const periods = Array.isArray(data.periods) ? data.periods : [];
  const lessons = Array.isArray(data.lessons) ? data.lessons : [];

  let totalLessons = 0;

  const daysHtml = DAY_NAMES.map((name, i) => {
    const dayNo = i + 1;
    const rows = periods
      .map((p, idx) => {
        const found = lessons.filter((l) => l.day === dayNo && l.period === idx + 1);
        if (found.length === 0) return '';
        const parts = found
          .map((l) => {
            const name = String(l.name || '').trim();
            if (!name) return '';
            if (l.week === 1) return `${name}（单）`;
            if (l.week === 2) return `${name}（双）`;
            return name;
          })
          .filter(Boolean);
        const title = parts.join(' / ');
        if (!title) return '';
        totalLessons++;
        return `<div class="row"><span class="t">${esc(p.start)}–${esc(p.end)}</span><span class="n">${esc(title)}</span><span class="pl">${esc(p.label || '')}</span></div>`;
      })
      .join('');

    return `<section class="day">
      <h2>${name}</h2>
      ${rows || '<div class="empty">无课</div>'}
    </section>`;
  }).join('');

  const sharedAt = data.sharedAt ? new Date(data.sharedAt) : null;
  const stamp = sharedAt && !isNaN(sharedAt.getTime())
    ? `${sharedAt.getFullYear()}-${String(sharedAt.getMonth() + 1).padStart(2, '0')}-${String(sharedAt.getDate()).padStart(2, '0')} ${String(sharedAt.getHours()).padStart(2, '0')}:${String(sharedAt.getMinutes()).padStart(2, '0')}`
    : '';

  return `<!DOCTYPE html>
<html lang="zh-CN">
<head>
<meta charset="utf-8">
<meta name="viewport" content="width=device-width, initial-scale=1">
<title>课表 ${esc(code)} · HKWL 校园助手</title>
<style>
  :root{
    --bg:#f5f7fb;--surface:#fff;--line:#e8ecf3;--text:#14181f;--muted:#98a0ae;--accent:#3ba5f5;--deep:#12408c;
  }
  @media (prefers-color-scheme: dark){
    :root{--bg:#0d1015;--surface:#161b23;--line:#252b36;--text:#edf0f5;--muted:#6d7686;--accent:#56b4f7;--deep:#7ec6ff;}
  }
  *{box-sizing:border-box}
  body{margin:0;padding:20px 16px 40px;background:var(--bg);color:var(--text);
       font-family:-apple-system,BlinkMacSystemFont,"Segoe UI","PingFang SC","Microsoft YaHei",sans-serif;}
  .wrap{max-width:680px;margin:0 auto}
  header{margin-bottom:18px}
  h1{font-size:20px;margin:0 0 6px}
  .sub{font-size:12px;color:var(--muted);line-height:1.6}
  .code{display:inline-block;margin-top:10px;padding:7px 12px;border-radius:10px;
        background:var(--surface);border:1px solid var(--line);
        font-family:ui-monospace,Menlo,Consolas,monospace;font-size:15px;letter-spacing:.08em;color:var(--deep)}
  .day{background:var(--surface);border-radius:16px;padding:6px 0 8px;margin-bottom:12px}
  h2{font-size:13px;color:var(--muted);margin:0;padding:12px 16px 8px;font-weight:600}
  .row{display:flex;align-items:center;gap:10px;padding:9px 16px;border-top:1px solid var(--line)}
  .t{font-size:11px;color:var(--muted);width:96px;flex:none;font-variant-numeric:tabular-nums}
  .n{font-size:14px;flex:1}
  .pl{font-size:11px;color:var(--muted)}
  .empty{padding:10px 16px;color:var(--muted);font-size:12px;border-top:1px solid var(--line)}
  footer{margin-top:20px;font-size:12px;color:var(--muted);line-height:1.8}
  .tag{display:inline-block;padding:3px 8px;border-radius:8px;background:var(--surface);
       border:1px solid var(--line);font-size:11px;margin-right:6px}
</style>
</head>
<body>
<div class="wrap">
  <header>
    <h1>课表分享</h1>
    <div class="sub">${totalLessons} 节课 · ${stamp ? '生成于 ' + esc(stamp) : '来自 HKWL 校园助手'}</div>
    <div class="code">${esc(code)}</div>
  </header>
  ${daysHtml}
  <footer>
    <span class="tag">导入方式</span>在 App「HKWL 校园助手」→ 课表 → 导入课表，扫描二维码或输入上面的编号即可。
    <br>本页只读，纯静态展示，不含任何账号信息。
  </footer>
</div>
</body>
</html>`;
}

function homePage() {
  return `<!DOCTYPE html>
<html lang="zh-CN"><head><meta charset="utf-8">
<meta name="viewport" content="width=device-width,initial-scale=1">
<title>HKWL 校园助手 · 课表分享</title>
<style>body{font-family:-apple-system,"PingFang SC",sans-serif;background:#f5f7fb;color:#14181f;
padding:40px 20px;line-height:1.8}main{max-width:560px;margin:0 auto}h1{font-size:22px}
code{background:#fff;border:1px solid #e8ecf3;border-radius:8px;padding:2px 6px}</style>
</head><body><main>
<h1>HKWL 校园助手 · 课表分享</h1>
<p>这是课表分享服务。每个课表会得到一个 8 位编号，通过 <code>/${'{code}'}</code> 访问预览页。</p>
<p>App 里点「分享课表」会拿到二维码和链接，同学扫码或用编号导入。</p>
</main></body></html>`;
}

const server = http.createServer(async (req, res) => {
  let pathname = '/';
  try {
    pathname = decodeURIComponent(new URL(req.url, 'http://local').pathname);
  } catch (_) {
    return send(res, 400, JSON.stringify({ error: 'bad url' }));
  }

  // 去掉 /campus 之类的前缀，后面的逻辑都按根路径处理
  if (PREFIX) {
    if (pathname === PREFIX) pathname = '/';
    else if (pathname.startsWith(PREFIX + '/')) pathname = pathname.slice(PREFIX.length);
  }

  if (req.method === 'OPTIONS') return send(res, 204, '');

  // 上传课表
  if (req.method === 'POST' && pathname === '/api/timetable') {
    let raw;
    try {
      raw = await readBody(req);
    } catch (_) {
      return send(res, 413, JSON.stringify({ error: 'payload too large' }));
    }

    let data;
    try {
      data = JSON.parse(raw);
    } catch (_) {
      return send(res, 400, JSON.stringify({ error: 'invalid json' }));
    }

    if (!data || !Array.isArray(data.periods) || data.periods.length === 0) {
      return send(res, 400, JSON.stringify({ error: 'timetable must contain periods' }));
    }
    if (!Array.isArray(data.lessons)) data.lessons = [];

    let code = null;
    for (let i = 0; i < 8; i++) {
      const candidate = newCode();
      if (!fs.existsSync(fileOf(candidate))) {
        code = candidate;
        break;
      }
    }
    if (!code) return send(res, 500, JSON.stringify({ error: 'code collision' }));

    data.sharedAt = new Date().toISOString();
    fs.writeFileSync(fileOf(code), JSON.stringify(data), 'utf8');

    return send(res, 200, JSON.stringify({ code, url: `${BASE_URL}${PREFIX}/${code}` }));
  }

  // 拉取课表
  if (req.method === 'GET' && pathname.startsWith('/api/timetable/')) {
    const code = pathname.slice('/api/timetable/'.length);
    if (!isValidCode(code)) return send(res, 400, JSON.stringify({ error: 'invalid code' }));
    const file = fileOf(code);
    if (!fs.existsSync(file)) return send(res, 404, JSON.stringify({ error: 'not found' }));
    return send(res, 200, fs.readFileSync(file, 'utf8'));
  }

  if (req.method === 'GET' && pathname === '/') {
    return send(res, 200, homePage(), 'text/html; charset=utf-8');
  }

  // 预览页
  if (req.method === 'GET') {
    const code = pathname.replace(/^\/+/, '');
    if (isValidCode(code)) {
      const file = fileOf(code);
      if (fs.existsSync(file)) {
        let data = {};
        try {
          data = JSON.parse(fs.readFileSync(file, 'utf8'));
        } catch (_) {
          return send(res, 500, 'data broken', 'text/plain; charset=utf-8');
        }
        return send(res, 200, renderPage(data, code), 'text/html; charset=utf-8');
      }
    }
  }

  return send(res, 404, JSON.stringify({ error: 'not found' }));
});

server.listen(PORT, '127.0.0.1', () => {
  console.log(`[hkwl-school] listening on 127.0.0.1:${PORT}, data=${DATA_DIR}, base=${BASE_URL}${PREFIX}`);
});
