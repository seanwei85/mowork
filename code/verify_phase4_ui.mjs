// Phase 4 页面验收（headless Edge + CDP）
// 用法：node verify_phase4_ui.mjs '<dbPassword>'
// 覆盖：V4-1 五要素 / V4-2 KPI 下钻 / V4-3 天气卡与设置 / V4-4 提醒条 / V4-5 勾选 /
//       V4-6 跑马灯(滚动/悬浮暂停/当天关闭) / V4-7 抽屉链路 / V4-8 追加记录 /
//       V4-9 五档按钮 / V4-10 闭环置灰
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
const DB = { exe: isWin ? 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe' : 'mysql', pass: process.argv[2] || process.env.MOWORK_DB_PASS || '' };
const EDGE = isWin ? 'C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe' : 'msedge';
const PORT = 9336;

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

// ---------- CDP ----------
class CDP {
  constructor(ws) { this.ws = ws; this.id = 0; this.pending = new Map(); }
  static async connect(url) {
    const ws = new WebSocket(url);
    await new Promise((res, rej) => { ws.onopen = res; ws.onerror = rej; });
    const c = new CDP(ws);
    ws.onmessage = (ev) => {
      const m = JSON.parse(ev.data);
      if (m.id && c.pending.has(m.id)) { const p = c.pending.get(m.id); c.pending.delete(m.id); m.error ? p.rej(new Error(JSON.stringify(m.error))) : p.res(m.result); }
    };
    return c;
  }
  send(method, params = {}) {
    const id = ++this.id;
    return new Promise((res, rej) => {
      this.pending.set(id, { res, rej });
      this.ws.send(JSON.stringify({ id, method, params }));
    });
  }
  async eval(expr) {
    const r = await this.send('Runtime.evaluate', { expression: expr, returnByValue: true, awaitPromise: true });
    return r?.result?.value;
  }
  async goto(url) { await this.send('Page.navigate', { url }); await sleep(1800); }
}

// 启动 headless Edge
const userDir = path.join(os.tmpdir(), 'mowork-phase4-edge-' + Date.now());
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

// ---------- 准备：工作台脏数据清理 ----------
try { sql(`DELETE FROM broadcast WHERE title LIKE 'V4TEST%'`); } catch {}
try { sql(`DELETE FROM work_item WHERE title LIKE 'V4TEST%'`); } catch {}
try { sql(`DELETE FROM meeting WHERE code LIKE 'ME-V4TEST%'`); } catch {}

// ---------- 打开工作台 ----------
await cdp.goto(UI + '/login');
await cdp.eval(`localStorage.setItem('Admin-Token', ${JSON.stringify(tokenAdmin)})`);
await cdp.goto(UI + '/work/workspace');
await sleep(3000);

// V4-1 五要素
const text = await cdp.eval(`document.body.innerText`);
check('V4-1 页面含日期卡', /年.*月.*日/.test(text), text.slice(0, 40).replace(/\n/g, ' '));
check('V4-1 页面含实时时钟 HH:MM:SS', /\d{2}:\d{2}:\d{2}/.test(text), (text.match(/\d{2}:\d{2}:\d{2}/) || [''])[0]);
check('V4-1 四 KPI 卡片', ['今日待办', '未完成待办', '本周进展', '今日日程'].every(s => text.includes(s)));
check('V4-1 今天要做区块', text.includes('今天要做'));
check('V4-1 未闭环总览', text.includes('未闭环事项'));
check('V4-1 DCIM 告警卡', text.includes('DCIM 今日告警'));
check('V4-1 天气卡', text.includes('天气') || text.includes('°'), 'weather box');

// 时钟实时更新：等 1.2 秒看秒数是否变化
const t1 = await cdp.eval(`document.querySelector('#wsClock')?.innerText || ''`);
await sleep(1200);
const t2 = await cdp.eval(`document.querySelector('#wsClock')?.innerText || ''`);
check('V4-1 时钟实时更新', t1 !== t2 && t1 !== '', `${t1} → ${t2}`);

// ---------- V4-2 KPI 下钻 ----------
const kpiClick = await cdp.eval(`(function(){ const el=[...document.querySelectorAll('.kpi-card')].find(e=>e.innerText.includes('未完成待办')); el&&el.click(); return el?el.innerText:''; })()`);
await sleep(1500);
const afterKpi = await cdp.eval(`location.pathname + '?' + location.search`);
check('V4-2 KPI 下钻跳转工单中心带筛选', afterKpi.includes('/work/work-order') && afterKpi.includes('openOnly=true'), afterKpi);
const listText = await cdp.eval(`document.body.innerText`);
check('V4-2 下钻后页面为工单中心', listText.includes('工单中心') || listText.includes('未闭环'), afterKpi);

// 回工作台
await cdp.goto(UI + '/work/workspace');
await sleep(1500);

// ---------- V4-3 天气卡 + 设置 ----------
const weatherText = await cdp.eval(`(()=>{ const el=document.querySelector('.weather-box'); return el?el.innerText:''; })()`);
check('V4-3 天气卡显示温度/天气/风力/湿度', /\d+°/.test(weatherText) && weatherText.includes('湿度'), weatherText.slice(0, 60).replace(/\n/g, ' '));
// 打开天气设置
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('button')].find(x=>x.innerText.includes('天气设置')); if(b){b.click(); return true;} return false; })()`);
await sleep(600);
const setVisible = await cdp.eval(`!!document.querySelector('.weather-set')`);
check('V4-3 天气设置面板可打开', setVisible, '');
// 改城市为 北京 → 点「查坐标」拿到北京经纬度 → 点「应用」
await cdp.eval(`(function(){ const el=document.querySelector('.weather-set .el-input input'); if(!el) return false; const setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value').set; setter.call(el,'北京'); el.dispatchEvent(new Event('input',{bubbles:true})); return true; })()`);
await sleep(300);
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.weather-set button')].find(x=>x.innerText.includes('查坐标')); if(b){b.click(); return true;} return false; })()`);
await sleep(1500);
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.weather-set button')].find(x=>x.innerText.includes('应用')); if(b){b.click(); return true;} return false; })()`);
await sleep(2000);
const afterCity = await cdp.eval(`(()=>{ const el=document.querySelector('.weather-box'); return el?el.innerText:''; })()`);
check('V4-3 改城市天气更新为北京', afterCity.includes('北京'), afterCity.slice(0, 50).replace(/\n/g, ' '));
// 还原南京
sql(`UPDATE workspace_pref SET city='南京', lat=32.060000, lon=118.800000, refresh_min=30, weather_cache=NULL, weather_cached_at=NULL`);
await cdp.goto(UI + '/work/workspace'); await sleep(1200);

// ---------- V4-4 提前提醒条 ----------
const mId = Date.now() + Math.floor(Math.random() * 1000);
const mStart = new Date(Date.now() + 5 * 60 * 1000);
const f2 = (n) => String(n).padStart(2, '0');
const fmt = (d) => `${d.getFullYear()}-${f2(d.getMonth() + 1)}-${f2(d.getDate())} ${f2(d.getHours())}:${f2(d.getMinutes())}:00`;
sql(`INSERT INTO meeting (id, code, title, host_id, start_at, end_at, location, dd_sync, created_at, updated_at) VALUES (${mId}, 'ME-V4TEST-${mId}', 'V4TEST-提前提醒会', 2137164282071875585, '${fmt(mStart)}', '${fmt(new Date(mStart.getTime() + 30 * 60000))}', 'A栋 3F 会议室', 0, NOW(), NOW())`);
await cdp.goto(UI + '/work/workspace'); await sleep(1500);
const remText = await cdp.eval(`(()=>{ const el=document.querySelector('#wsReminder'); return el?el.innerText:''; })()`);
check('V4-4 提前提醒条出现（15 分钟内日程）', remText.includes('V4TEST-提前提醒会'), remText.slice(0, 80).replace(/\n/g, ' '));
sql(`DELETE FROM meeting WHERE id=${mId}`);

// ---------- V4-6 跑马灯：悬浮暂停 / 当天关闭 ----------
// 先发布一条广播
await fetch(BASE + '/mowork/broadcast', { method: 'POST', headers: { 'Content-Type': 'application/json', clientid: CLIENT_ID, Authorization: 'Bearer ' + tokenAdmin }, body: JSON.stringify({ title: 'V4TEST-跑马灯', content: '跑马灯测试内容', validDays: 1, pinned: 1 }) });
await cdp.goto(UI + '/work/workspace'); await sleep(1500);
const marquee = await cdp.eval(`(()=>{ const el=document.querySelector('#wsMarquee'); return el?el.innerText:''; })()`);
check('V4-6 跑马灯显示广播', marquee.includes('V4TEST-跑马灯'), marquee.slice(0, 60).replace(/\n/g, ' '));
// 悬浮暂停（真实鼠标移到跑马灯上）
const mqBox = await cdp.eval(`(()=>{ const e=document.querySelector('#wsMarquee'); if(!e) return null; const r=e.getBoundingClientRect(); return {x: r.left + r.width/2, y: r.top + r.height/2, left: r.left, bottom: r.bottom, top: r.top}; })()`);
if (mqBox) await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: mqBox.x, y: mqBox.y });
await sleep(300);
const pauseState = await cdp.eval(`!!document.querySelector('.marquee-track.paused')`);
check('V4-6 悬浮时跑马灯暂停', pauseState === true, `paused=${pauseState}`);
await cdp.send('Input.dispatchMouseEvent', { type: 'mouseMoved', x: 5, y: 5 });
await sleep(300);
const resumeState = await cdp.eval(`!!document.querySelector('.marquee-track.paused')`);
check('V4-6 移开后恢复滚动', resumeState === false, `paused=${resumeState}`);
// 当天关闭
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('#wsMarquee button')].find(x=>x.innerText.includes('今日关闭')); if(b){b.click(); return true;} return false; })()`);
await sleep(500);
const closed = await cdp.eval(`!document.querySelector('#wsMarquee')`);
check('V4-6 点今日关闭后跑马灯消失', closed === true, '');
const lsVal = await cdp.eval(`localStorage.getItem('mowork_marquee_closed')`);
check('V4-6 当天关闭写入 localStorage（次日恢复键）', !!lsVal, `key=${lsVal}`);
// 次日恢复：清掉 localStorage 键再刷新 → 跑马灯回来
await cdp.eval(`localStorage.removeItem('mowork_marquee_closed')`);
await cdp.goto(UI + '/work/workspace'); await sleep(1500);
const back = await cdp.eval(`!!document.querySelector('#wsMarquee')`);
check('V4-6 次日（清键）跑马灯恢复', back === true, '');
sql(`DELETE FROM broadcast WHERE title LIKE 'V4TEST%'`);

// ---------- V4-5 今天要做直接勾选 ----------
const title5 = `V4TEST-勾选-${Date.now()}`;
const r5 = await fetch(BASE + '/mowork/item', { method: 'POST', headers: { 'Content-Type': 'application/json', clientid: CLIENT_ID, Authorization: 'Bearer ' + tokenAdmin }, body: JSON.stringify({ type: 1, title: title5, assigneeId: '2137164282071875585', priority: 2, dueDate: new Date().toISOString().slice(0, 10) }) });
const id5 = (await r5.json()).data;
await cdp.goto(UI + '/work/workspace'); await sleep(1500);
// 找到该行并勾选
const checked = await cdp.eval(`(function(){ const rows=[...document.querySelectorAll('.todo-row')]; const row=rows.find(r=>r.innerText.includes(${JSON.stringify(title5)})); if(!row) return false; const cb=row.querySelector('.el-checkbox'); if(!cb) return false; cb.click(); return true; })()`);
check('V4-5 今天要做行可勾选', checked === true, '');
await sleep(1500);
const st5 = sql(`SELECT status FROM work_item WHERE id=${id5}`)[0];
check('V4-5 勾选后待办状态同步=已闭环(3)', st5 === '3', `status=${st5}`);
sql(`DELETE FROM work_item WHERE id=${id5}`);

// ---------- V4-7 详情抽屉 + 关联链路 ----------
await cdp.goto(UI + '/work/work-order'); await sleep(1800);
// 点 6001 那行的「详情」按钮（有站点/设备的）
const opened = await cdp.eval(`(function(){ const rows=[...document.querySelectorAll('.el-table__body-wrapper tr')]; const row=rows.find(r=>r.innerText.includes('WO-20261208-004')); if(!row) return 'no-row'; const b=[...row.querySelectorAll('button')].find(x=>x.innerText.includes('详情')); if(!b) return 'no-btn'; b.click(); return 'ok'; })()`);
check('V4-7 点列表行「详情」打开抽屉', opened === 'ok', opened);
await sleep(1500);
const drawerText = await cdp.eval(`(()=>{ const d=document.querySelector('.el-drawer__body'); return d?d.innerText:''; })()`);
check('V4-7 抽屉含关联链路（机房→设备→项目→事项）', drawerText.includes('关联链路') && drawerText.includes('机房') && drawerText.includes('设备') && drawerText.includes('事项'));
check('V4-7 抽屉含时间线（只追加）', drawerText.includes('时间线') && drawerText.includes('只追加'));
const chainNode = await cdp.eval(`(()=>{ const e=document.querySelector('.chain-row'); return e?e.innerText:''; })()`);
check('V4-7 链路节点含机房名/设备名', chainNode.includes('A栋') || chainNode.includes('CRAH'), chainNode.replace(/\n/g, ' ').slice(0, 70));

// ---------- V4-9 五档进展按钮存在 ----------
const progBtns = await cdp.eval(`[...document.querySelectorAll('.progress-btns button')].map(b=>b.innerText.trim())`);
check('V4-9 抽屉五档进展按钮齐全', ['推进', '协调', '等待', '受阻', '完成'].every(s => progBtns.includes(s)), progBtns.join(','));

// ---------- V4-8 追加记录 ----------
const recTitle = `V4TEST-追加记录-${Date.now()}`;
const recVal = await cdp.eval(`(function(){ const ta=document.querySelector('.record-input textarea, .record-input input'); if(!ta) return false; const setter=Object.getOwnPropertyDescriptor(window.HTMLInputElement.prototype,'value')?.set || Object.getOwnPropertyDescriptor(window.HTMLTextAreaElement.prototype,'value').set; setter.call(ta, ${JSON.stringify(recTitle)}); ta.dispatchEvent(new Event('input',{bubbles:true})); return true; })()`);
check('V4-8 追加记录输入框可填', recVal === true, '');
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.record-input button')].find(x=>x.innerText.includes('追加记录')); if(b){b.click(); return true;} return false; })()`);
await sleep(1500);
const recRows = sql(`SELECT note FROM record WHERE note LIKE 'V4TEST-追加记录-%' ORDER BY id DESC LIMIT 1`);
check('V4-8 追加记录已入库', recRows.length > 0, `note=${recRows[0] || ''}`);

// ---------- V4-10 闭环后按钮置灰 ----------
// 新造一条工单（type=3，工单中心列表只看 type=3），点闭环 → 看按钮 disabled
const title10 = `V4TEST-闭环置灰-${Date.now()}`;
const r10 = await fetch(BASE + '/mowork/item', { method: 'POST', headers: { 'Content-Type': 'application/json', clientid: CLIENT_ID, Authorization: 'Bearer ' + tokenAdmin }, body: JSON.stringify({ type: 3, title: title10, assigneeId: '2137164282071875585', priority: 2, dueDate: new Date().toISOString().slice(0, 10) }) });
const id10 = (await r10.json()).data;
// 列表默认只显示前 10 条，用关键字搜索定位该条
await cdp.goto(UI + '/work/work-order?keyword=' + encodeURIComponent(title10)); await sleep(2000);
// 关掉可能残留的抽屉
await cdp.eval(`document.querySelector('.el-drawer__close-btn')?.click()`);
await sleep(400);
// 该行点「闭环」→ 确认弹窗 → 确定
const clickClose = await cdp.eval(`(function(){ const rows=[...document.querySelectorAll('.el-table__body-wrapper tr')]; const row=rows.find(r=>r.innerText.includes(${JSON.stringify(title10)})); if(!row) return 'no-row:' + rows.length; const b=[...row.querySelectorAll('button')].find(x=>x.innerText.includes('闭环')); if(!b) return 'no-btn'; if(b.disabled) return 'disabled'; b.click(); return 'ok'; })()`);
check('V4-10 闭环按钮可点', clickClose === 'ok', clickClose);
await sleep(700);
await cdp.eval(`(function(){ const b=[...document.querySelectorAll('.el-message-box__btns button')].find(x=>x.innerText.includes('确定')||x.innerText.includes('OK')); if(b){b.click(); return true;} return false; })()`);
await sleep(1500);
const st10 = sql(`SELECT status FROM work_item WHERE id=${id10}`)[0];
check('V4-10 闭环后状态=已闭环(3)', st10 === '3', `status=${st10}`);
// 刷新列表看该行按钮是否置灰（status=3 → 闭环按钮 v-if status!==3 不渲染）
await cdp.goto(UI + '/work/work-order?keyword=' + encodeURIComponent(title10)); await sleep(1800);
const rowState = await cdp.eval(`(function(){ const rows=[...document.querySelectorAll('.el-table__body-wrapper tr')]; const row=rows.find(r=>r.innerText.includes(${JSON.stringify(title10)})); if(!row) return 'no-row:' + rows.length; const btn=[...row.querySelectorAll('button')].find(x=>x.innerText.includes('闭环')); return JSON.stringify({ statusText: row.innerText.includes('已闭环'), hasCloseBtn: !!btn, disabled: btn?btn.disabled:null }); })()`);
let rowObj = null; try { rowObj = JSON.parse(rowState); } catch {}
check('V4-10 闭环后按钮置灰/不可再点', !!rowObj && (rowObj.hasCloseBtn === false || rowObj.disabled === true), rowState);
sql(`DELETE FROM work_item WHERE id=${id10}`);

// ---------- 收尾 ----------
await cdp.send('Browser.close').catch(() => {});
try { edge.kill(); } catch {}
try { fs.rmSync(userDir, { recursive: true, force: true }); } catch {}

const fail = results.filter(x => !x.ok);
console.log(`\n===== Phase 4 页面验收：${results.length - fail.length} PASS / ${fail.length} FAIL =====`);
if (fail.length) fail.forEach(f => console.log(' - ' + f.name + ' | ' + f.detail));
process.exit(fail.length ? 1 : 0);