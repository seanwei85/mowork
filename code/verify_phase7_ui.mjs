// Phase 7 页面验收（headless Edge + CDP）
// 用法：node verify_phase5_ui.mjs
// 覆盖：V7-1 工作台 DCIM 占位卡、V7-2 跳转 DCIM 异常接入空态页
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

// 确保起点：开关 false（未接入 → 占位）
sql(`UPDATE sys_config SET config_value='false' WHERE config_key='mowork.dcim.enabled'`);

// ---------- V7-1 工作台占位卡 ----------
await cdp.goto(UI + '/login');
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenAdmin)})`);
await cdp.goto(UI + '/work/workspace');
await sleep(3500);

const wsText = await cdp.eval(`document.body.innerText`);
check('V7-1 UI 工作台加载（含告警卡标题）', wsText.includes('DCIM 今日告警'), wsText.slice(0, 80).replace(/\n/g, ' '));
check('V7-1 UI 显示「DCIM 未接入」占位', wsText.includes('DCIM 未接入'), wsText.slice(0, 120).replace(/\n/g, ' '));
const hasJumpBtn = await cdp.eval(`!![...document.querySelectorAll('button,a,span')].find(b=>b.innerText && b.innerText.includes('前往 DCIM 异常接入'))`);
check('V7-1 UI 占位卡有「前往 DCIM 异常接入」入口', hasJumpBtn);

// ---------- V7-2 点占位卡跳转 DCIM 异常接入空态页 ----------
await cdp.eval(`(function(){
  const el=document.querySelector('.dcim-placeholder');
  if (el) el.click();
})()`);
await sleep(3000);
const url1 = await cdp.eval(`location.pathname`);
check('V7-2 UI 跳转到 /work/alarm（DCIM 异常接入页）', String(url1).includes('/work/alarm'), String(url1));
const alarmText = await cdp.eval(`document.body.innerText`);
check('V7-2 UI 空态页有说明文字（DCIM 未接入）', alarmText.includes('DCIM 未接入'), alarmText.slice(0, 120).replace(/\n/g, ' '));
check('V7-2 UI 空态页有提示（接入后同步写入/口径说明）',
  alarmText.includes('Phase 8') || alarmText.includes('每 5 分钟') || alarmText.includes('未闭环'),
  alarmText.slice(0, 160).replace(/\n/g, ' '));
const hasRefresh = await cdp.eval(`!![...document.querySelectorAll('button')].find(b=>b.innerText && b.innerText.includes('刷新'))`);
check('V7-2 UI 空态页有刷新状态按钮', hasRefresh);

// 清理/还原：开关保持 false
sql(`UPDATE sys_config SET config_value='false' WHERE config_key='mowork.dcim.enabled'`);

const pass = results.filter(r => r.ok).length;
const fail = results.length - pass;
console.log(`\n===== Phase 7 页面验收: ${pass} PASS / ${fail} FAIL / ${results.length} 项 =====`);
try { edge.kill(); } catch {}
process.exit(fail === 0 ? 0 : 1);
