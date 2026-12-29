// Phase 9 §13 页面验收（headless Edge + CDP）
// 用法：MOWORK_DB_PASS='<dbPassword>' node verify_phase9_ui.mjs
// 覆盖：数据与设置页面（备份导出/恢复、CSV、自动备份、提醒方式、清空二次确认）
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';
import { spawn } from 'node:child_process';
import os from 'node:os';
import path from 'node:path';

const isWin = process.platform === 'win32';
const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
const UI = process.env.MOWORK_UI || 'http://127.0.0.1:5174';
const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';
const EDGE = isWin ? 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' : 'msedge';
const PORT = 9339;

async function loginAs(u, pass = 'admin123') {
  const k = crypto.randomBytes(16).toString('hex');
  const h = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(Buffer.from(k, 'utf8').toString('base64'), 'utf8')).toString('base64');
  const data = Buffer.from(ecb(new TextEncoder().encode(k)).encrypt(new TextEncoder().encode(JSON.stringify({ username: u, password: pass, grantType: 'password', clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: '' })))).toString('base64');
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

const userDir = path.join(os.tmpdir(), 'mowork-p9ui-edge-' + Date.now());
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
const tokenTest1 = await loginAs('test1');

// 1) admin 打开数据与设置页
await cdp.goto(UI + '/login');
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenAdmin)})`);
await cdp.goto(UI + '/settings/data');
await sleep(3500);
const path1 = await cdp.eval(`location.pathname`);
check('UI-1 admin 打开 /settings/data 成功', String(path1).includes('/settings/data'), String(path1));
const text = await cdp.eval(`document.body.innerText`);
check('UI-2 页面含「备份与恢复」区块', text.includes('备份与恢复'));
check('UI-3 页面含「导出 / 导入业务模块 CSV」区块', text.includes('业务模块 CSV') || text.includes('CSV'));
check('UI-4 页面含「自动备份」与「提醒方式设置」区块', text.includes('自动备份') && text.includes('提醒方式设置'));
check('UI-5 页面含「清空数据 / 清除示例数据」区块', text.includes('清空数据') || text.includes('清除示例数据'));

// 2) 自动备份配置已加载（select 值从服务端回填）
const autoState = await cdp.eval(`(function(){
  const sw = document.querySelector('#settings-autobackup .el-switch');
  return sw ? sw.className : '';
})()`);
check('UI-6 自动备份开关控件已渲染', !!autoState, String(autoState).slice(0, 60));

// 3) 立即备份一次 → 备份历史出现一条（再删掉恢复干净）
const clickedRun = await cdp.eval(`(function(){
  const btn = [...document.querySelectorAll('button')].find(b => b.innerText && b.innerText.includes('立即备份一次'));
  if (btn) { btn.click(); return true; } return false;
})()`);
check('UI-7 找到并点击「立即备份一次」按钮', clickedRun === true);
await sleep(2500);
const histText = await cdp.eval(`document.querySelector('#settings-autobackup')?.innerText || ''`);
check('UI-8 备份历史表格出现新备份（含「手动」标签）', histText.includes('手动') && (histText.includes('恢复到此次') || histText.includes('删除')), histText.replace(/\n/g, ' ').slice(0, 120));
// 清掉刚生成的备份（点「删除」并确认）
const delClicked = await cdp.eval(`(function(){
  const rowBtns = [...document.querySelectorAll('#settings-autobackup .el-table__body-wrapper button, #settings-autobackup tbody button')];
  const del = rowBtns.find(b => b.innerText && b.innerText.includes('删除'));
  if (del) { del.click(); return true; } return false;
})()`);
await sleep(600);
if (delClicked) {
  await cdp.eval(`(function(){
    const ok = [...document.querySelectorAll('.el-message-box__btns button')].find(b => b.innerText && b.innerText.includes('确定'));
    if (ok) ok.click();
  })()`);
  await sleep(1200);
}
const histAfter = await cdp.eval(`document.querySelector('#settings-autobackup')?.innerText || ''`);
check('UI-9 备份历史可删除（删除后无「恢复到此次」行或列表回到空态）', !histAfter.includes('恢复到此次') || histAfter.includes('暂无备份历史'), histAfter.replace(/\n/g, ' ').slice(0, 120));

// 4) 提醒方式：切一个开关 + 保存 → 服务端回读一致
const notifyToggled = await cdp.eval(`(function(){
  const sws = [...document.querySelectorAll('#settings-notify .el-switch')];
  if (sws.length >= 1) { sws[0].click(); return sws.length; } return 0;
})()`);
check('UI-10 提醒方式三个开关已渲染', Number(notifyToggled) === 3, `switches=${notifyToggled}`);
await sleep(300);
await cdp.eval(`(function(){
  const btn = [...document.querySelectorAll('button')].find(b => b.innerText && b.innerText.includes('保存提醒设置'));
  if (btn) btn.click();
})()`);
await sleep(1500);
const afterNotify = await fetch(BASE + '/mowork/settings/notify', { headers: { Authorization: 'Bearer ' + tokenAdmin, clientid: CLIENT_ID } }).then(r => r.json());
check('UI-11 保存后接口回读 popup=false（开关状态已持久化）', afterNotify?.data?.popup === false, JSON.stringify(afterNotify?.data));
// 还原提醒方式为全开
await cdp.eval(`(function(){ const sws=[...document.querySelectorAll('#settings-notify .el-switch')]; if(sws.length) sws[0].click(); })()`);
await sleep(300);
await cdp.eval(`(function(){ const btn=[...document.querySelectorAll('button')].find(b=>b.innerText&&b.innerText.includes('保存提醒设置')); if(btn) btn.click(); })()`);
await sleep(1200);

// 5) 清空按钮存在 + 点击弹出二次确认（不真清空：点「取消」）
const clearClicked = await cdp.eval(`(function(){
  const btn = [...document.querySelectorAll('button')].find(b => b.innerText && b.innerText.includes('清空业务数据'));
  if (btn) { btn.click(); return true; } return false;
})()`);
check('UI-12 找到并点击「清空业务数据」', clearClicked === true);
await sleep(700);
const dialogText = await cdp.eval(`document.querySelector('.el-message-box')?.innerText || ''`);
check('UI-13 弹出二次确认框（含「不可恢复」提示）', dialogText.includes('不可恢复') || dialogText.includes('二次确认'), dialogText.replace(/\n/g, ' ').slice(0, 60));
await cdp.eval(`(function(){ const c=[...document.querySelectorAll('.el-message-box__btns button')].find(b=>b.innerText&&b.innerText.includes('取消')); if(c) c.click(); })()`);
await sleep(400);

// 6) 只读成员（test1）能打开页面但不能看到管理按钮 → 接口层已有 403 断言，这里验页面仍加载
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenTest1)})`);
await cdp.goto(UI + '/settings/data');
await sleep(3000);
const t2path = await cdp.eval(`location.pathname`);
const t2text = await cdp.eval(`document.body.innerText`);
check('UI-14 只读成员 test1 也能打开 /settings/data（view 权限）', String(t2path).includes('/settings/data') && t2text.includes('备份与恢复'), String(t2path));

const pass = results.filter(r => r.ok).length;
const fail = results.length - pass;
console.log(`\n===== Phase 9 §13 页面验收: ${pass} PASS / ${fail} FAIL / ${results.length} 项 =====`);
try { edge.kill(); } catch {}
process.exit(fail === 0 ? 0 : 1);