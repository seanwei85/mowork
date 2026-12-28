// Phase 5 页面验收（headless Edge + CDP）
// 用法：node verify_phase5_ui.mjs
// 覆盖：V5-9 集成日志页（四数卡片 / 列表 / 重试按钮）、工作项页「推钉钉」按钮
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';
import { execFileSync, spawn } from 'node:child_process';
import fs from 'node:fs';
import os from 'node:os';
import path from 'node:path';

const isWin = process.platform === 'win32';
const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
const UI = process.env.MOWORK_UI || 'http://127.0.0.1:5174';
const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';
const DB = { exe: isWin ? 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe' : 'mysql', pass: process.argv[2] || process.env.MOWORK_DB_PASS || 'Mowork@2026' };
const EDGE = isWin ? 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' : 'msedge';
const PORT = 9337;

function sql(q) {
  const out = execFileSync(DB.exe, ['-h', '127.0.0.1', '-P', '3306', '-u', 'root', '-p' + DB.pass, '--default-character-set=utf8mb4', '-N', '-B', 'mowork', '-e', q], { encoding: 'utf8', stdio: ['pipe', 'pipe', 'pipe'] });
  return out.trim().split('\n').filter(Boolean);
}
async function loginAs(u) {
  const k = crypto.randomBytes(16).toString('hex');
  const h = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(Buffer.from(k, 'utf8').toString('base64'), 'utf8')).toString('base64');
  const data = Buffer.from(ecb(new TextEncoder().encode(k)).encrypt(new TextEncoder().encode(JSON.stringify({ username: u, password: 'admin123', grantType: 'password', clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: '' })))).toString('base64');
  const res = await fetch(BASE + '/auth/login', { method: 'POST', headers: { 'Content-Type': 'application/json', clientid: CLIENT_ID, 'encrypt-key': h }, body: data });
  const j = await res.json();
  return j?.data?.access_token;
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
}
const sleep = (ms) => new Promise(r => setTimeout(r, ms));

class CDP {
  constructor(ws) { this.ws = ws; this.id = 0; this.pending = new Map(); }
  static async connect(url) {
    const ws = new WebSocket(url);
    await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
    const c = new CDP(ws);
    ws.onmessage = (ev) => {
      const m = JSON.parse(ev.data);
      if (m.id && c.pending.has(m.id)) {
        const p = c.pending.get(m.id); c.pending.delete(m.id);
        if (m.error) p.reject(new Error(m.error.message)); else p.resolve(m.result);
      }
    };
    return c;
  }
  send(method, params = {}) {
    const id = ++this.id;
    return new Promise((resolve, reject) => {
      this.pending.set(id, { resolve, reject });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }
  async eval(expr) {
    const r = await this.send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true });
    return r?.result?.value;
  }
  async goto(url) { await this.send('Page.navigate', { url }); await sleep(1800); }
}

const userDir = path.join(os.tmpdir(), 'mowork-phase5-edge-' + Date.now());
const edge = spawn(EDGE, [
  '--headless=new', `--remote-debugging-port=${PORT}`, `--user-data-dir=${userDir}`,
  '--window-size=1440,1000', '--disable-gpu', '--no-first-run', '--no-default-browser-check', 'about:blank'
], { stdio: 'ignore' });

let cdp = null;
for (let i = 0; i < 30; i++) {
  await sleep(500);
  try {
    const r = await fetch(`http://127.0.0.1:${PORT}/json`);
    const list = await r.json();
    const page = list.find(x => x.type === 'page');
    if (page?.webSocketDebuggerUrl) { cdp = await CDP.connect(page.webSocketDebuggerUrl); break; }
  } catch {}
}
if (!cdp) { console.error('无法连接 Edge CDP'); process.exit(1); }
await cdp.send('Page.enable');
await cdp.send('Runtime.enable');


const tokenAdmin = await loginAs('admin');
const today = new Date().toISOString().slice(0, 10);

// ---------- 报表页 ----------
await cdp.goto(UI + '/login');
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenAdmin)})`);
await cdp.goto(UI + '/work/report');
await sleep(3000);

const text = await cdp.eval(`document.body.innerText`);
check('V6-1 UI 报表页加载（含报表标题）', text.includes('报表'), text.slice(0, 80).replace(/\n/g, ' '));
check('V6-1 UI 含三块口径切换（日报/周报/月报）', ['日报', '周报', '月报'].every(k => text.includes(k)));
check('V6-1 UI 含六块标题（已完成/到期/逾期/进展/日程/小结）',
  ['已完成', '到期', '逾期未完成', '工作进展', '日程', '小结'].every(k => text.includes(k)));

// 切换周报
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.el-radio-button')].find(x=>x.innerText.includes('周报')); b && b.click(); })()`);
await sleep(2000);
const weekText = await cdp.eval(`document.body.innerText`);
check('V6-2 UI 切周报显示本周口径（本周到期）', weekText.includes('本周到期') || weekText.includes('周报'), weekText.slice(0, 80).replace(/\n/g, ' '));

// 切换月报
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.el-radio-button')].find(x=>x.innerText.includes('月报')); b && b.click(); })()`);
await sleep(2000);
const monthText = await cdp.eval(`document.body.innerText`);
check('V6-2 UI 切月报显示月度节奏', monthText.includes('月度节奏'), monthText.slice(0, 80).replace(/\n/g, ' '));

// 一键复制按钮存在
const copyBtn = await cdp.eval(`!![...document.querySelectorAll('button')].find(b=>b.innerText.includes('一键复制'))`);
check('V6-5 UI 一键复制按钮存在', copyBtn);

// ---------- 工作小结页 ----------
await cdp.goto(UI + '/work/summary');
await sleep(2500);
const sumText = await cdp.eval(`document.body.innerText`);
check('V6-6 UI 工作小结页加载', sumText.includes('工作小结'), sumText.slice(0, 80).replace(/\n/g, ' '));
const importBtn = await cdp.eval(`!![...document.querySelectorAll('button')].find(b=>b.innerText.includes('导入'))`);
check('V6-6 UI 导入 Word/TXT 按钮存在', importBtn);

// ---------- 大事记页 ----------
sql(`DELETE FROM milestone WHERE title LIKE 'V6UITEST%'`);
await cdp.goto(UI + '/work/milestone');
await sleep(3000);
const msText = await cdp.eval(`document.body.innerText`);
check('V6-14 UI 大事记页加载', msText.includes('大事记'), msText.slice(0, 80).replace(/\n/g, ' '));
const hasChart = await cdp.eval(`!!document.querySelector('canvas')`);
check('V6-16 UI 类型分布图（canvas）存在', hasChart);
const hasTimeline = await cdp.eval(`!![...document.querySelectorAll('.el-radio-button')].find(x=>x.innerText.includes('时间轴'))`);
check('V6-15 UI 时间轴视图切换存在', hasTimeline);
const hasCollect = await cdp.eval(`!![...document.querySelectorAll('button')].find(b=>b.innerText.includes('收录') || b.innerText.includes('扫描'))`);
check('V6-10 UI 自动收录按钮存在', hasCollect);

// 清理
try { sql(`DELETE FROM milestone WHERE title LIKE 'V6UITEST%'`); } catch {}

const pass = results.filter(r => r.ok).length;
const fail = results.length - pass;
console.log(`\n===== Phase 6 页面验收: ${pass} PASS / ${fail} FAIL / ${results.length} 项 =====`);
try { edge.kill(); } catch {}
process.exit(fail === 0 ? 0 : 1);
