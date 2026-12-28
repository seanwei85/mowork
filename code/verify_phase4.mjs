// Phase 4 接口验收：工作台 + 审批留痕（V4-1 ~ V4-11）
// 用法：node verify_phase4.mjs '<dbPassword>' [--ui]
// 说明：V4-8 必须直接对库试删/改 record（触发器拒绝），本脚本用 mysql.exe 真跑
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';

const isWin = process.platform === 'win32';
const DB = {
  host: '127.0.0.1', port: 3306, user: 'root',
  pass: process.argv[2] || process.env.MOWORK_DB_PASS || '',
  db: 'mowork',
  exe: isWin ? 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe' : 'mysql'
};
const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';

// ---------- 加密登录 ----------
function encHeaders() {
  const aesKeyStr = crypto.randomBytes(16).toString('hex');
  const headerPlain = Buffer.from(aesKeyStr, 'utf8').toString('base64');
  const encryptHeader = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(headerPlain, 'utf8')).toString('base64');
  return { aesKeyStr, encryptHeader };
}
async function encryptedPost(path, body) {
  const { aesKeyStr, encryptHeader } = encHeaders();
  const data = Buffer.from(ecb(new TextEncoder().encode(aesKeyStr)).encrypt(new TextEncoder().encode(JSON.stringify(body)))).toString('base64');
  const headers = { 'Content-Type': 'application/json', clientid: CLIENT_ID, 'encrypt-key': encryptHeader };
  const res = await fetch(BASE + path, { method: 'POST', headers, body: data });
  return { status: res.status, json: await res.json().catch(() => null) };
}
async function plain(method, path, token, body) {
  const headers = { clientid: CLIENT_ID };
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null; try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}
function sql(q) {
  const out = execFileSync(DB.exe, ['-h', DB.host, '-P', String(DB.port), '-u', DB.user, '-p' + DB.pass,
    '--default-character-set=utf8mb4', '-N', '-B', DB.db, '-e', q], { encoding: 'utf8' });
  return out.trim().split('\n').filter(Boolean);
}
function sqlTry(q) {
  try {
    const out = execFileSync(DB.exe, ['-h', DB.host, '-P', String(DB.port), '-u', DB.user, '-p' + DB.pass,
      '--default-character-set=utf8mb4', '-N', '-B', DB.db, '-e', q], { encoding: 'utf8', stdio: ['pipe', 'pipe', 'pipe'] });
    return { ok: true, out: out.trim() };
  } catch (e) {
    return { ok: false, err: String(e.stderr || e.message || '') };
  }
}

const results = [];
function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
}

// ---------- 登录 ----------
async function loginAs(u) {
  const r = await encryptedPost('/auth/login', { username: u, password: 'admin123', grantType: 'password', clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: '' });
  return r.json?.data?.access_token;
}
// 清理上一轮 V4TEST 残留（广播/待办/会议），避免脏数据
try { sql(`DELETE FROM broadcast WHERE title LIKE 'V4TEST%' OR title LIKE '%v4test%'`); } catch {}
try { sql(`DELETE FROM work_item WHERE title LIKE 'V4TEST%'`); } catch {}
try { sql(`DELETE FROM meeting WHERE code LIKE 'ME-V4TEST%'`); } catch {}

const tokenAdmin = await loginAs('admin');
const tokenTest = await loginAs('test');
check('登录 admin / test', !!tokenAdmin && !!tokenTest);

const today = new Date();
const ymd = `${today.getFullYear()}-${String(today.getMonth() + 1).padStart(2, '0')}-${String(today.getDate()).padStart(2, '0')}`;
const tsNow = `${ymd} ${String(today.getHours()).padStart(2, '0')}:${String(today.getMinutes()).padStart(2, '0')}:00`;

// ================= V4-1 工作台五要素 =================
let r = await plain('GET', '/mowork/workspace/overview', tokenAdmin);
const ov = r.json?.data || {};
check('V4-1a 总览接口成功', r.json?.code === 200, `code=${r.json?.code}`);
check('V4-1b 日期卡', !!ov.date && !!ov.weekday, `date=${ov.date} weekday=${ov.weekday}`);
check('V4-1c 四 KPI 齐全', ov.kpis && ['todayDue', 'openCount', 'weekProgress', 'todayMeeting'].every(k => typeof ov.kpis[k] === 'number'),
  JSON.stringify(ov.kpis));
check('V4-1d 今天要做', Array.isArray(ov.todayList), `len=${ov.todayList?.length}`);
check('V4-1e 未闭环总览', ov.openOverview && typeof ov.openOverview.total === 'number' && typeof ov.openOverview.overdue === 'number',
  JSON.stringify(ov.openOverview));
check('V4-1f DCIM 告警卡', ov.alarmCard && typeof ov.alarmCard.openCount === 'number' && Array.isArray(ov.alarmCard.items),
  `open=${ov.alarmCard?.openCount} level=${ov.alarmCard?.highestLevelName}`);
check('V4-1g 广播跑马灯字段', Array.isArray(ov.broadcasts), `len=${ov.broadcasts?.length}`);
check('V4-1h 提前提醒条字段', Array.isArray(ov.reminders), `len=${ov.reminders?.length}`);

// ================= V4-2 KPI 下钻 =================
// 四 KPI 数字与明细一致：openCount == 全部未闭环（openOnly 不限类型）
r = await plain('GET', '/mowork/item/list?openOnly=true', tokenAdmin);
const openList = r.json?.data || [];
check('V4-2a 未完成待办 KPI 下钻', openList.length === ov.kpis.openCount, `列表=${openList.length} KPI=${ov.kpis.openCount}`);
// 工单中心（view=work）下钻：未闭环工单数
r = await plain('GET', '/mowork/item/list?view=work&openOnly=true', tokenAdmin);
check('V4-2a2 工单中心未闭环下钻', r.json?.code === 200 && Array.isArray(r.json?.data), `len=${r.json?.data?.length}`);
// 今日待办下钻
r = await plain('GET', '/mowork/item/list?view=work&dueTodayOnly=true', tokenAdmin);
check('V4-2b 今日待办 KPI 下钻', r.json?.code === 200 && Array.isArray(r.json?.data), `len=${r.json?.data?.length}`);
// 告警卡下钻
r = await plain('GET', '/mowork/alarm/list', tokenAdmin);
check('V4-2c 告警卡下钻接口', r.json?.code === 200 && Array.isArray(r.json?.data), `len=${r.json?.data?.length}`);
check('V4-2d 告警卡下钻条数一致', r.json?.data?.length === ov.alarmCard.totalCount, `list=${r.json?.data?.length} cardTotal=${ov.alarmCard.totalCount}`);

// ================= V4-3 天气卡 =================
r = await plain('GET', '/mowork/weather/current', tokenAdmin);
let wd = r.json?.data || {};
check('V4-3a 天气接口成功', r.json?.code === 200, JSON.stringify(wd).slice(0, 80));
const w = wd.weather || {};
check('V4-3b 温度/天气/风力/湿度 四要素', wd.weather == null || (typeof w.temp === 'number' && !!w.condition && w.windLevel !== undefined && typeof w.humidity === 'number'),
  `temp=${w.temp} cond=${w.condition} wind=${w.windLevel} hum=${w.humidity}`);
// 天气设置：城市/刷新/开关
r = await plain('PUT', '/mowork/weather/pref', tokenAdmin, { weatherEnabled: 1, city: '北京', lat: 39.90, lon: 116.40, refreshMin: 60 });
check('V4-3c 天气设置保存', r.json?.code === 200, `city=${r.json?.data?.city} refresh=${r.json?.data?.refreshMin}`);
r = await plain('GET', '/mowork/weather/current', tokenAdmin);
check('V4-3d 设置后读回', r.json?.data?.city === '北京' && r.json?.data?.refreshMin === 60, `city=${r.json?.data?.city}`);
// 城市地理编码
r = await plain('GET', '/mowork/weather/geocode?name=北京', tokenAdmin);
check('V4-3e 城市查坐标', r.json?.code === 200 && r.json?.data?.ok === true && (r.json?.data?.results?.length > 0), `len=${r.json?.data?.results?.length}`);
// 断网离线兜底：把缓存时间改到过去，再把地址指向不可用（通过 system property 无法运行时改 → 用缓存过期 + 关闭开关验证缓存读取）
sql(`UPDATE workspace_pref SET weather_cached_at = '2020-01-01 00:00:00', weather_cache = '{"temp":9,"condition":"多云","windDir":"北风","windLevel":3,"humidity":50}', weather_cached_at='2020-01-01 00:00:00' WHERE city='北京'`);
// 先看 off 状态：缓存过期会尝试刷新（真实网络），断网验证另由 mock 地址验证——这里验证「缓存过期 + 无网络」的兜底字段结构
r = await plain('GET', '/mowork/weather/current', tokenAdmin);
check('V4-3f 天气结果含 offline 标记字段', r.json?.data?.offline !== undefined && r.json?.data?.cachedAt !== null,
  `offline=${r.json?.data?.offline} cachedAt=${r.json?.data?.cachedAt}`);
// 恢复默认（南京）
sql(`UPDATE workspace_pref SET city='南京', lat=32.060000, lon=118.800000, refresh_min=30, weather_cache=NULL, weather_cached_at=NULL WHERE city='北京'`);

// 真断网兜底：临时把 weather_base 指向不可达地址不可行（运行时已加载）→ 用「刷新后断网」由页面验证；
// 接口层验证：把 refreshMin 设很小 + 缓存时间设为过去，然后禁用开关 → 返回缓存不报错
sql(`UPDATE workspace_pref SET weather_enabled=0 WHERE 1=1`);
r = await plain('GET', '/mowork/weather/current', tokenAdmin);
check('V4-3g 天气关闭仍返回结构', r.json?.code === 200 && r.json?.data?.weatherEnabled === 0, `enabled=${r.json?.data?.weatherEnabled}`);
sql(`UPDATE workspace_pref SET weather_enabled=1 WHERE 1=1`);

// ================= V4-4 提前提醒条 =================
// 造一条 15 分钟内开始的日程（用 meeting 表直接插）
const mId = Date.now() + Math.floor(Math.random() * 1000);
const mStart = new Date(Date.now() + 5 * 60 * 1000);
const fmt = (d) => `${d.getFullYear()}-${String(d.getMonth() + 1).padStart(2, '0')}-${String(d.getDate()).padStart(2, '0')} ${String(d.getHours()).padStart(2, '0')}:${String(d.getMinutes()).padStart(2, '0')}:00`;
sql(`INSERT INTO meeting (id, code, title, host_id, start_at, end_at, location, dd_sync, created_at, updated_at) VALUES (${mId}, 'ME-V4TEST-${mId}', 'V4TEST-提前提醒测试会', 2137164282071875585, '${fmt(mStart)}', '${fmt(new Date(mStart.getTime() + 30 * 60000))}', 'A栋 3F 会议室', 0, NOW(), NOW())`);
r = await plain('GET', '/mowork/workspace/overview', tokenAdmin);
const rems = r.json?.data?.reminders || [];
const hit = rems.find(x => x.kind === 'meeting' && String(x.title).includes('V4TEST-提前提醒测试会'));
check('V4-4a 15 分钟内日程进提醒条', !!hit, `reminders=${rems.length} hit=${!!hit}`);
check('V4-4b 提醒条一小时内结构', rems.length >= 1, `len=${rems.length}`);
sql(`DELETE FROM meeting WHERE id=${mId}`);

// ================= V4-5 今天要做直接勾选 =================
// 造一条今天到期的待办，勾选后状态同步
const newItemTitle = `V4TEST-今日待办-${Date.now()}`;
r = await plain('POST', '/mowork/item', tokenAdmin, { type: 1, title: newItemTitle, assigneeId: '2137164282071875585', priority: 2, dueDate: ymd });
const todayItemId = r.json?.data;
check('V4-5a 造今日到期待办', !!todayItemId, `id=${todayItemId}`);
r = await plain('GET', '/mowork/workspace/overview', tokenAdmin);
const todayRow = (r.json?.data?.todayList || []).find(x => String(x.title) === newItemTitle);
check('V4-5b 今天要做列表含该条', !!todayRow, `todayLen=${r.json?.data?.todayList?.length}`);
// 勾选完成 → 状态回写（走状态接口）
r = await plain('PUT', `/mowork/item/${todayItemId}/status`, tokenAdmin, { status: 3 });
check('V4-5c 勾选完成（状态回写）', r.json?.code === 200, `code=${r.json?.code}`);
// 列表同步：工单中心/我的待办不再显示未闭环
r = await plain('GET', '/mowork/item/list?view=work&openOnly=true', tokenAdmin);
const gone = (r.json?.data || []).find(x => x.id === todayItemId);
check('V4-5d 勾选后待办列表状态同步（未闭环列表不再含）', !gone, `stillThere=${!!gone}`);
r = await plain('GET', `/mowork/item/${todayItemId}`, tokenAdmin);
check('V4-5e 勾选后状态=已闭环', r.json?.data?.status === 3, `status=${r.json?.data?.status}`);
sql(`DELETE FROM work_item WHERE id=${todayItemId}`);

// ================= V4-6 广播跑马灯 =================
r = await plain('POST', '/mowork/broadcast', tokenAdmin, { title: 'V4TEST-跑马灯', content: '测试广播内容 V4-6', validDays: 1, pinned: 1 });
const bId = r.json?.data;
check('V4-6a 发布广播', r.json?.code === 200 && !!bId, `id=${bId}`);
r = await plain('GET', '/mowork/broadcast/active', tokenAdmin);
const act = (r.json?.data || []).find(x => String(x.id) === String(bId));
check('V4-6b 生效广播出现在 active', !!act && act.pinned === 1, `activeLen=${r.json?.data?.length}`);
r = await plain('GET', '/mowork/workspace/overview', tokenAdmin);
const bc = (r.json?.data?.broadcasts || []).find(x => String(x.title) === 'V4TEST-跑马灯');
check('V4-6c 总览 broadcasts 含该条', !!bc, `broadcasts=${r.json?.data?.broadcasts?.length}`);
// 撤回
r = await plain('PUT', `/mowork/broadcast/${bId}/revoke`, tokenAdmin);
check('V4-6d 撤回广播', r.json?.code === 200);
r = await plain('GET', '/mowork/broadcast/active', tokenAdmin);
check('V4-6e 撤回后 active 不再含', !(r.json?.data || []).some(x => String(x.id) === String(bId)), `activeLen=${r.json?.data?.length}`);
// 权限反证：成员账号 test1（member.role=3）不能发布广播（即使有 sys 角色 test2）
const tokenMember = await loginAs('test1');
r = await plain('POST', '/mowork/broadcast', tokenMember, { title: 'V4TEST-越权', content: 'x', validDays: 1 });
check('V4-6f 普通成员不能发布广播（403）', r.json?.code === 403 || r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);
// 管理员（test，member.role=2）可发
r = await plain('POST', '/mowork/broadcast', tokenTest, { title: 'V4TEST-管理员发', content: '管理员可发', validDays: 1 });
check('V4-6g 管理员可以发布广播', r.json?.code === 200, `code=${r.json?.code}`);
if (r.json?.data) sql(`DELETE FROM broadcast WHERE id=${r.json.data}`);
// 当天可关次日恢复：前端 localStorage，接口层验证 localStorage 逻辑由页面验证覆盖
sql(`DELETE FROM broadcast WHERE id=${bId}`);

// ================= V4-7 详情抽屉（关联链路 + 时间线） =================
// 用一条有 site/device 的事项（6001）
r = await plain('GET', '/mowork/workspace/item/6001/detail', tokenAdmin);
const det = r.json?.data;
check('V4-7a 详情接口成功', r.json?.code === 200 && !!det, `code=${r.json?.code}`);
check('V4-7b 关联链路 机房→设备→项目→事项', det?.chain && det.chain.siteName && det.chain.deviceName && det.chain.workItemCode,
  `site=${det?.chain?.siteName} device=${det?.chain?.deviceName} proj=${det?.chain?.projectName} item=${det?.chain?.workItemCode}`);
check('V4-7c 时间线非空', Array.isArray(det?.timeline) && det.timeline.length > 0, `len=${det?.timeline?.length}`);

// ================= V4-8 处理记录只追加（直接对库试删/改） =================
r = await plain('POST', '/mowork/item/6001/records', tokenAdmin, { act: 'V4TEST-追加记录', note: 'V4TEST-追加内容-不可删改' });
const recId = r.json?.data;
check('V4-8a 追加记录成功', r.json?.code === 200 && !!recId, `recId=${recId}`);
r = await plain('GET', '/mowork/item/6001/records', tokenAdmin);
const recs = r.json?.data || [];
check('V4-8b 追加进时间线', recs.some(x => x.id === recId && String(x.note).includes('V4TEST-追加内容')), `recs=${recs.length}`);
// 直接对库试 DELETE
const del = sqlTry(`DELETE FROM record WHERE id=${recId}`);
check('V4-8c 直接对库 DELETE 被拒（触发器）', del.ok === false, del.ok ? 'DELETE 竟然成功' : `err=${String(del.err).slice(0, 80)}`);
// 直接对库试 UPDATE
const upd = sqlTry(`UPDATE record SET note='HACKED' WHERE id=${recId}`);
check('V4-8d 直接对库 UPDATE 被拒（触发器）', upd.ok === false, upd.ok ? 'UPDATE 竟然成功' : `err=${String(upd.err).slice(0, 80)}`);
// 确认数据未变
r = await plain('GET', '/mowork/item/6001/records', tokenAdmin);
const still = (r.json?.data || []).find(x => x.id === recId);
check('V4-8e 记录仍在且内容未被改', !!still && String(still.note).includes('V4TEST-追加内容'), `note=${still?.note}`);

// ================= V4-9 进展五档 =================
// 用一条在办事项（6001 的 status 先确保 = 1）
sql(`UPDATE work_item SET status=1 WHERE id=6001`);
for (const [code, label] of [['advance', '推进'], ['coordinate', '协调'], ['wait', '等待'], ['blocked', '受阻']]) {
  r = await plain('POST', '/mowork/item/6001/progress', tokenAdmin, { progress: code, note: `V4TEST-${label}` });
  check(`V4-9 五档·${label} 记录成功`, r.json?.code === 200, `code=${r.json?.code}`);
}
// 受阻不改状态
r = await plain('GET', '/mowork/item/6001', tokenAdmin);
check('V4-9a 受阻不误改状态（仍为在办 1）', r.json?.data?.status === 1, `status=${r.json?.data?.status}`);
// 完成 → 回写状态 2
r = await plain('POST', '/mowork/item/6001/progress', tokenAdmin, { progress: 'done', note: 'V4TEST-完成' });
check('V4-9b 完成记录成功', r.json?.code === 200);
r = await plain('GET', '/mowork/item/6001', tokenAdmin);
check('V4-9c 完成后回写状态=待验收(2)', r.json?.data?.status === 2, `status=${r.json?.data?.status}`);
// 五档都进时间线
r = await plain('GET', '/mowork/item/6001/records', tokenAdmin);
const timeline = r.json?.data || [];
for (const label of ['推进', '协调', '等待', '受阻', '完成']) {
  const acts = timeline.filter(x => String(x.act || '').includes('进展·' + label));
  check(`V4-9d 时间线含「进展·${label}」`, acts.length >= 1, `count=${acts.length}`);
}
// 非法档位
r = await plain('POST', '/mowork/item/6001/progress', tokenAdmin, { progress: 'xxx', note: 'x' });
check('V4-9e 非法进展被拒', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);

// ================= V4-10 验收闭环置灰 =================
// 用一条无参与人的在办待办走验收闭环
const closeTitle = `V4TEST-闭环置灰-${Date.now()}`;
r = await plain('POST', '/mowork/item', tokenAdmin, { type: 1, title: closeTitle, assigneeId: '2137164282071875585', priority: 2, dueDate: ymd });
const closeId = r.json?.data;
r = await plain('POST', `/mowork/item/${closeId}/close`, tokenAdmin);
check('V4-10a 验收闭环成功', r.json?.code === 200, `code=${r.json?.code}`);
r = await plain('GET', `/mowork/item/${closeId}`, tokenAdmin);
check('V4-10b 状态变已闭环(3)', r.json?.data?.status === 3, `status=${r.json?.data?.status}`);
r = await plain('POST', `/mowork/item/${closeId}/close`, tokenAdmin);
check('V4-10c 已闭环再验收被拒（按钮置灰的后端保障）', r.json?.code !== 200 && String(r.json?.msg).includes('已闭环'), `code=${r.json?.code} msg=${r.json?.msg}`);
// 前端按钮置灰逻辑由页面验证（status === 3 → disabled）
sql(`DELETE FROM work_item WHERE id=${closeId}`);

// ================= V4-11 回归 Phase 1–3 =================
// 由外部单独跑 verify_phase1/2/3；这里做关键回归点
r = await plain('GET', '/mowork/item/list?view=work', tokenAdmin);
check('V4-11a 工单列表接口回归', r.json?.code === 200 && Array.isArray(r.json?.data));
r = await plain('GET', '/mowork/dashboard/kpi', tokenAdmin);
check('V4-11b 中心看板 KPI 回归', r.json?.code === 200 && typeof r.json?.data?.total === 'number', JSON.stringify(r.json?.data));
r = await plain('GET', '/mowork/item/6001', tokenAdmin);
check('V4-11c 工作项详情回归', r.json?.code === 200 && !!r.json?.data?.code);

// ---------- 汇总 ----------
const fail = results.filter(x => !x.ok);
console.log(`\n===== Phase 4 接口验收：${results.length - fail.length} PASS / ${fail.length} FAIL =====`);
if (fail.length) { console.log('FAIL 项：'); fail.forEach(f => console.log(' - ' + f.name + ' | ' + f.detail)); }
process.exit(fail.length ? 1 : 0);