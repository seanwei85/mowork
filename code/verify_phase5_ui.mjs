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

// 造一条 fail 日志用于验证重试按钮可用
try {
  sql(`DELETE FROM integration_log WHERE err_code='V5UITEST_FAIL'`);
  sql(`INSERT INTO integration_log (id, channel, biz_type, biz_id, biz_code, receiver, result, err_code, err_msg, created_at, retry_count) SELECT COALESCE(MAX(id),0)+1,'todo','work_item',0,'V5UITEST','WnfKEbiiVbwUuqL65yuGCHgiEiE','fail','V5UITEST_FAIL','UI 验收模拟失败', NOW(), 0 FROM integration_log`);
} catch (e) { console.log('造 fail 日志失败: ' + e.message); }

// ---------- 打开集成日志页 ----------
await cdp.goto(UI + '/login');
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenAdmin)})`);
await cdp.goto(UI + '/work/integration');
await sleep(3000);

const text = await cdp.eval(`document.body.innerText`);
check('V5-9 UI 页面标题「钉钉集成日志」', text.includes('钉钉集成日志'), text.slice(0, 60).replace(/\n/g, ' '));
check('V5-9 UI 四数卡片：本月调用', text.includes('本月调用'));
check('V5-9 UI 四数卡片：成功率', text.includes('成功率'));
check('V5-9 UI 四数卡片：失败', text.includes('失败'));
check('V5-9 UI 四数卡片：合并', text.includes('合并'));

// 表格有行
const rowCount = await cdp.eval(`document.querySelectorAll('.el-table__body tr').length`);
check('V5-9 UI 日志列表有数据行', rowCount > 0, `rows=${rowCount}`);

// 表头字段
const headers = await cdp.eval(`[...document.querySelectorAll('.el-table__header th')].map(e=>e.innerText.trim()).join('|')`);
check('V5-9 UI 表头含 时间/渠道/业务/接收人/结果', ['时间', '渠道', '业务', '接收人', '结果'].every(h => headers.includes(h)), headers);

// 造的那条 fail 行存在且「重试」按钮可点
const retryBtn = await cdp.eval(`(function(){
  const rows=[...document.querySelectorAll('.el-table__body tr')];
  const r=rows.find(x=>x.innerText.includes('V5UITEST_FAIL')||x.innerText.includes('UI 验收模拟失败'));
  if(!r) return {found:false};
  const btn=[...r.querySelectorAll('button')].find(b=>b.innerText.includes('重试'));
  return {found:true, btn:!!btn, disabled: btn? btn.disabled : null};
})()`);
check('V5-9 UI 失败行存在', retryBtn && retryBtn.found, JSON.stringify(retryBtn));
check('V5-9 UI 失败行「重试」按钮可点', retryBtn && retryBtn.btn && retryBtn.disabled === false, JSON.stringify(retryBtn));

// 点重试 → 弹提示
if (retryBtn && retryBtn.found && retryBtn.btn) {
  await cdp.eval(`(function(){
    const rows=[...document.querySelectorAll('.el-table__body tr')];
    const r=rows.find(x=>x.innerText.includes('V5UITEST_FAIL')||x.innerText.includes('UI 验收模拟失败'));
    const btn=[...r.querySelectorAll('button')].find(b=>b.innerText.includes('重试'));
    btn && btn.click();
  })()`);
  await sleep(2000);
  const msg = await cdp.eval(`(function(){ const m=document.querySelector('.el-message'); return m?m.innerText:''; })()`);
  check('V5-9 UI 点重试后出提示', !!msg, msg.slice(0, 60));
}

// ---------- 工作项页「推钉钉」按钮 ----------
// 造一条 V5UITEST 工作项
sql(`DELETE FROM work_item WHERE title LIKE 'V5UITEST%'`);
sql(`INSERT INTO work_item (id, code, type, title, priority, status, assignee_id, created_by, due_date, is_repeat, deleted, created_at, updated_at) VALUES (880001,'TK-V5UITEST-001',3,'V5UITEST 推钉钉按钮验证',1,1,2137164282071875585,2137164282071875585,'2026-12-31',0,0,NOW(),NOW())`);
await cdp.goto(UI + '/work/work-order?keyword=' + encodeURIComponent('V5UITEST') + '&_t=' + Date.now());
await sleep(2500);
const pushBtn = await cdp.eval(`(function(){
  const rows=[...document.querySelectorAll('.el-table__body tr')];
  const r=rows.find(x=>x.innerText.includes('V5UITEST'));
  if(!r) return {found:false};
  const btn=[...r.querySelectorAll('button')].find(b=>b.innerText.includes('推钉钉'));
  return {found:true, btn:!!btn};
})()`);
check('工作项行存在', pushBtn && pushBtn.found, JSON.stringify(pushBtn));
check('工作项「推钉钉」按钮存在（mowork:item:push 权限）', pushBtn && pushBtn.btn, JSON.stringify(pushBtn));

// 清理
try { sql(`DELETE FROM work_item WHERE id=880001`); } catch {}
try { sql(`DELETE FROM integration_log WHERE err_code='V5UITEST_FAIL'`); } catch {}

const pass = results.filter(r => r.ok).length;
const fail = results.length - pass;
console.log(`\n===== Phase 5 页面验收: ${pass} PASS / ${fail} FAIL / ${results.length} 项 =====`);
try { edge.kill(); } catch {}
process.exit(fail === 0 ? 0 : 1);