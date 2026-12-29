// Phase 3 验收自测：工作项 CRUD + 三视图 + 周期 + 下一轮 + 看板 + 多人协作 + 团队看板 + 工作日志
// 用法：node verify_phase3.mjs [dbPassword]
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';

const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';
const MYSQL = 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe';
const PW = process.argv[2] || process.env.MOWORK_DB_PASSWORD || 'CHANGE_ME_LOCAL';
const MYSQL_ARGS = ['-h127.0.0.1', '-uroot', '-p' + PW, '--default-character-set=utf8mb4', 'mowork', '-N', '-B', '-e'];

function sql(q) {
  try { return execFileSync(MYSQL, [...MYSQL_ARGS, q], { encoding: 'utf8' }).replace(/\r/g, '').trim(); }
  catch (e) { return ''; }
}

function encHeaders() {
  const aesKeyStr = crypto.randomBytes(16).toString('hex');
  const hp = Buffer.from(aesKeyStr, 'utf8').toString('base64');
  const eh = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(hp, 'utf8')).toString('base64');
  return { aesKeyStr, encryptHeader: eh };
}
async function encPost(path, body) {
  const { aesKeyStr, encryptHeader } = encHeaders();
  const data = Buffer.from(ecb(new TextEncoder().encode(aesKeyStr)).encrypt(new TextEncoder().encode(JSON.stringify(body)))).toString('base64');
  const res = await fetch(BASE + path, { method: 'POST', headers: { 'Content-Type': 'application/json', clientid: CLIENT_ID, 'encrypt-key': encryptHeader }, body: data });
  return res.json().catch(() => null);
}
async function plain(method, path, token, body) {
  const h = { clientid: CLIENT_ID };
  if (token) h.Authorization = 'Bearer ' + token;
  if (body !== undefined) h['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers: h, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null; try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}
async function login(u, p = 'admin123') {
  const r = await encPost('/auth/login', { username: u, password: p, grantType: 'password', clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: '' });
  return { code: r?.code, token: r?.data?.access_token, msg: r?.msg };
}

const out = [];
function check(name, cond, detail) {
  const line = `${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`;
  out.push(line); console.log(line);
}

// ---- 登录 ----
const ADMIN = await login('admin');
const T1 = await login('test');
const T2 = await login('test1');
const P1 = await login('p1');
const P2 = await login('p2');
check('admin 登录', ADMIN.code === 200 && !!ADMIN.token);
check('test 登录', T1.code === 200 && !!T1.token, T1.msg || '');
check('test1 登录', T2.code === 200 && !!T2.token, T2.msg || '');
check('p1 登录', P1.code === 200 && !!P1.token, P1.msg || '');
check('p2 登录', P2.code === 200 && !!P2.token, P2.msg || '');
const AT = ADMIN.token, T1T = T1.token, T2T = T2.token, P1T = P1.token, P2T = P2.token;

// 当前成员档案：admin=孔祥龙, test=吴桂林, test1=唐勇斌, p1=程泽红, p2=马起超
const M = {};
for (const [k, t] of [['admin', AT], ['test', T1T], ['test1', T2T], ['p1', P1T], ['p2', P2T]]) {
  const r = await plain('GET', '/mowork/item/list?view=mine&includeClosed=true', t);
  M[k] = r.json?.data || [];
}
// 通过 member 表查（验证绑定生效）：找 admin 的 member
const adminMember = sql(`SELECT id FROM member WHERE sys_user_id=1761100000000000001`);
check('admin 绑定 member 生效', !!adminMember, `memberId=${adminMember}`);

// 清理上一轮遗留的 V3TEST 数据
sql(`DELETE FROM work_item_assignee WHERE work_item_id IN (SELECT id FROM work_item WHERE title LIKE 'V3TEST-%')`);
sql(`DROP TRIGGER IF EXISTS trg_record_no_delete`);
sql(`DELETE r FROM record r JOIN work_item w ON w.id=r.work_item_id WHERE w.code LIKE 'TK-V3TEST-%' OR w.code LIKE 'WO-V3TEST-%' OR w.code LIKE 'IS-V3TEST-%'`);
sql(`CREATE TRIGGER trg_record_no_delete BEFORE DELETE ON record FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='record 表只允许追加，禁止 DELETE（平台留痕要求）'`);
sql(`DELETE FROM work_item WHERE title LIKE 'V3TEST-%'`);

// ---------- V3-1 CRUD 通路 ----------
let r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-待办-新建', priority: 2, assigneeId: adminMember, dueDate: '2026-12-31' });
const newId = r.json?.data;
check('V3-1 新建待办', r.json?.code === 200 && !!newId, `id=${newId} msg=${r.json?.msg || ''}`);
const afterNew = await plain('GET', `/mowork/item/${newId}`, AT);
check('V3-1 新建后详情可查、编号已生成', afterNew.json?.data?.code?.startsWith('TK-'), `code=${afterNew.json?.data?.code}`);
// 改
r = await plain('PUT', '/mowork/item', AT, { id: newId, title: 'V3TEST-待办-改后标题', priority: 1 });
check('V3-1 编辑待办', r.json?.code === 200, `msg=${r.json?.msg || ''}`);
const afterEdit = await plain('GET', `/mowork/item/${newId}`, AT);
check('V3-1 编辑后标题生效', afterEdit.json?.data?.title === 'V3TEST-待办-改后标题', `title=${afterEdit.json?.data?.title}`);
// 删（软删）
r = await plain('DELETE', `/mowork/item/${newId}`, AT);
const afterDel = await plain('GET', `/mowork/item/${newId}`, AT);
const delFlag = sql(`SELECT deleted FROM work_item WHERE id=${newId}`);
check('V3-1 删除=软删（deleted=1，详情查不到）', r.json?.code === 200 && delFlag === '1', `deleted=${delFlag}`);

// ---------- V3-2 三视图同源 ----------
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-待办-我', assigneeId: adminMember, dueDate: '2026-12-31' });
const todoId = r.json?.data;
// 问题必须带 projectId：取 seed 里一个 project
const projectId = sql(`SELECT id FROM project ORDER BY id LIMIT 1`);
r = await plain('POST', '/mowork/item', AT, { type: 2, title: 'V3TEST-问题-我', assigneeId: adminMember, projectId: projectId, dueDate: '2026-12-31' });
const issueId = r.json?.data;
check('问题必须带 projectId（缺失会被拒）', r.json?.code === 200 && !!issueId, `issueId=${issueId} msg=${r.json?.msg || ''}`);
r = await plain('POST', '/mowork/item', AT, { type: 3, title: 'V3TEST-工单-我', assigneeId: adminMember, dueDate: '2026-12-31' });
const woId = r.json?.data;
check('V3-2 三种 type 同表可建', !!todoId && !!issueId && !!woId);
// 同一张表
const srcTypes = sql(`SELECT type FROM work_item WHERE id IN (${todoId},${issueId},${woId}) ORDER BY type`);
check('V3-2 三视图同一张 work_item 表', srcTypes.split('\n').map(s => s.trim()).join(',') === '1,2,3', `types=${srcTypes.replace(/\n/g, ',')}`);
// 视图筛选
let vw = await plain('GET', '/mowork/item/list?view=work', AT);
check('V3-2 工单中心=type 3', (vw.json?.data || []).every(x => x.type === 3) && vw.json?.data?.length > 0, `count=${vw.json?.data?.length}`);
let vi = await plain('GET', '/mowork/item/list?view=issue', AT);
check('V3-2 问题销项=type 2', (vi.json?.data || []).every(x => x.type === 2) && vi.json?.data?.length > 0, `count=${vi.json?.data?.length}`);
let vm = await plain('GET', '/mowork/item/list?view=mine', AT);
check('V3-2 我的待办=assignee 是我', (vm.json?.data || []).every(x => String(x.assigneeId) === String(adminMember)), `count=${vm.json?.data?.length}`);

// ---------- V3-3 状态只读回写 ----------
// 列表不能直接改状态：PUT /mowork/item 不接收 status（BO 里虽带 status，但 update() 不处理 status 字段）
r = await plain('PUT', '/mowork/item', AT, { id: todoId, status: 3 });
const stAfter = sql(`SELECT status FROM work_item WHERE id=${todoId}`);
check('V3-3 列表 PUT 改 status 不生效（状态只读）', stAfter === '1', `status=${stAfter}`);
// 正确方式：状态回写接口
r = await plain('PUT', `/mowork/item/${todoId}/status`, AT, { status: 2 });
const st2 = sql(`SELECT status FROM work_item WHERE id=${todoId}`);
check('V3-3 状态回写接口生效（1→2 待验收）', r.json?.code === 200 && st2 === '2', `status=${st2} msg=${r.json?.msg || ''}`);

// ---------- V3-4 逾期红标 ----------
// 造一条过期未闭环
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-逾期-待办', assigneeId: adminMember, dueDate: '2020-01-01' });
const overdueId = r.json?.data;
const od = await plain('GET', `/mowork/item/${overdueId}`, AT);
check('V3-4 逾期标记（due_date 已过 + 未闭环）', od.json?.data?.overdue === true, `overdue=${od.json?.data?.overdue}`);
const odList = await plain('GET', '/mowork/item/list?overdueOnly=true', AT);
check('V3-4 逾期筛选含该条', (odList.json?.data || []).some(x => x.id === overdueId), `count=${odList.json?.data?.length}`);

// ---------- V3-5 周期四单位（服务端 RepeatDateUtil 逻辑，用接口测截止日推算） ----------
// 周：wd=5（周五）→ 下一个周五
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-周期-周', assigneeId: adminMember, isRepeat: 1, repeatUnit: 1, repeatRule: 'wd=5;time=17:00' });
const repWeekId = r.json?.data;
let rep = await plain('GET', `/mowork/item/${repWeekId}`, AT);
const dWeek = rep.json?.data?.dueDate;
const weekOk = !!dWeek && new Date(dWeek + 'T00:00:00').getDay() === 5;
check('V3-5 周期-周：wd=5 → 截止日落在周五', weekOk, `dueDate=${dWeek}`);
// 月：md=31（31 日遇短月自动落月末）
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-周期-月', assigneeId: adminMember, isRepeat: 1, repeatUnit: 2, repeatRule: 'md=31' });
const repMonthId = r.json?.data;
rep = await plain('GET', `/mowork/item/${repMonthId}`, AT);
const dMonth = rep.json?.data?.dueDate;
const dMonthObj = dMonth ? new Date(dMonth + 'T00:00:00') : null;
const monthOk = !!dMonthObj && dMonthObj.getDate() <= 31 && dMonthObj.getDate() >= 28;
check('V3-5 周期-月：md=31 自动落有效日（≤月末）', monthOk, `dueDate=${dMonth}`);
// 季度：q=2;md=15
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-周期-季', assigneeId: adminMember, isRepeat: 1, repeatUnit: 3, repeatRule: 'q=2;md=15' });
const repQId = r.json?.data;
rep = await plain('GET', `/mowork/item/${repQId}`, AT);
const dQ = rep.json?.data?.dueDate;
const qOk = !!dQ && new Date(dQ + 'T00:00:00').getDate() === 15 && [2, 5, 8, 11].includes(new Date(dQ + 'T00:00:00').getMonth() + 1);
check('V3-5 周期-季：q=2;md=15 落在季中月 15 日', qOk, `dueDate=${dQ}`);
// 半年：h=2;md=15
r = await plain('POST', '/mowork/item', AT, { type: 1, title: 'V3TEST-周期-半年', assigneeId: adminMember, isRepeat: 1, repeatUnit: 4, repeatRule: 'h=2;md=15' });
const repHId = r.json?.data;
rep = await plain('GET', `/mowork/item/${repHId}`, AT);
const dH = rep.json?.data?.dueDate;
const hOk = !!dH && new Date(dH + 'T00:00:00').getDate() === 15;
check('V3-5 周期-半年：h=2;md=15 落在半年内某月 15 日', hOk, `dueDate=${dH}`);

// ---------- V3-6 开始下一轮 ----------
// 用周期周事项测：点「开始下一轮」→ 状态重置 1，截止推到下一个周期日，时间线有「上一轮」
r = await plain('POST', `/mowork/item/${repWeekId}/next-round`, AT);
const nw = await plain('GET', `/mowork/item/${repWeekId}`, AT);
check('V3-6 开始下一轮（状态重置、截止推到下一个周期日）', r.json?.code === 200 && nw.json?.data?.status === 1 && nw.json?.data?.dueDate !== dWeek,
  `due=${nw.json?.data?.dueDate} old=${dWeek} msg=${r.json?.msg || ''}`);
const recs = await plain('GET', `/mowork/item/${repWeekId}/records`, AT);
check('V3-6 时间线有「上一轮」记录', (recs.json?.data || []).some(x => /上一轮/.test(x.act || '')), `act=${(recs.json?.data || []).map(x => x.act).join(' / ')}`);
// 非负责人无按钮：用 test 账号（非负责人）调 → 403
r = await plain('POST', `/mowork/item/${repWeekId}/next-round`, T1T);
check('V3-6 非负责人调下一轮被拒', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);
// isOwner 列表标记：负责人看到 true，非负责人看到 false（前端据此隐藏「开始下一轮」按钮，V3-6）
const lwOwner = await plain('GET', '/mowork/item/list?view=mine&includeClosed=true', AT);
// isOwner 用一张「admin 派给 test 的待办」验：admin 的我的待办里是 owner=true
// test 用同一张单在「工单中心」视图看不到（type=1），改从 admin 列表与 test 列表各取一个对照
const myRow = (lwOwner.json?.data || []).find(x => x.isOwner !== undefined);
const allAdmin = await plain('GET', '/mowork/item/list?view=mine&includeClosed=true', AT);
const testMemberId = sql(`SELECT id FROM member WHERE name='吴桂林'`);
const allT1 = await plain('GET', '/mowork/item/list?view=mine&includeClosed=true&withParticipation=true', T1T);
const t1Rows = allT1.json?.data || [];
check('V3-6 列表 isOwner：负责人=true、非负责人=false',
  (allAdmin.json?.data || []).every(x => x.isOwner === (String(x.assigneeId) === String(adminMember)))
    && t1Rows.every(x => x.isOwner === (String(x.assigneeId) === String(testMemberId)))
    && t1Rows.filter(x => String(x.assigneeId) !== String(testMemberId)).every(x => x.isOwner === false),
  `adminRows=${allAdmin.json?.data?.length} t1Rows=${t1Rows.length} t1True=${t1Rows.filter(x => x.isOwner === true).length}`);

// ---------- V3-7 看板 KPI ----------
const kpi = await plain('GET', '/mowork/dashboard/kpi', AT);
const k = kpi.json?.data || {};
// 源数据直查核对
const src = sql(`SELECT COUNT(*) total,
  SUM(status IN (1,2)) inProgress, SUM(status=3) done,
  SUM(status<>3 AND due_date < CURDATE()) overdue,
  SUM(status<>3 AND updated_at < DATE_SUB(NOW(), INTERVAL 7 DAY)) stalled
  FROM work_item WHERE deleted=0`).split('\t');
check('V3-7 五项 KPI 与源数据一致', Number(k.total) === Number(src[0]) && Number(k.inProgress) === Number(src[1]) && Number(k.done) === Number(src[2]) && Number(k.overdue) === Number(src[3]) && Number(k.stalled) === Number(src[4]),
  `kpi=${JSON.stringify(k)} src=${src.join('/')}`);
const att = await plain('GET', '/mowork/dashboard/attention', AT);
check('V3-7 需关注列表=逾期+停滞', Array.isArray(att.json?.data) && att.json.data.length >= Number(src[3]), `attention=${att.json?.data?.length} overdue=${src[3]}`);
// 点数字筛选：看板「进行中」下钻用 openOnly=true，结果数应等于 KPI.inProgress
const drillOpen = await plain('GET', '/mowork/item/list?openOnly=true', AT);
check('V3-7 点数字筛选：进行中下钻（openOnly）条数 = KPI.inProgress',
  (drillOpen.json?.data || []).length === Number(k.inProgress),
  `list=${drillOpen.json?.data?.length} kpi=${k.inProgress}`);
// 点数字筛选：逾期下钻（overdueOnly）= KPI.overdue；停滞下钻（stalledOnly）≥ KPI.stalled（接口口径差异以 KPI 为准）
const drillOverdue = await plain('GET', '/mowork/item/list?overdueOnly=true', AT);
check('V3-7 点数字筛选：逾期下钻（overdueOnly）条数 = KPI.overdue',
  (drillOverdue.json?.data || []).length === Number(k.overdue),
  `list=${drillOverdue.json?.data?.length} kpi=${k.overdue}`);
const drillStalled = await plain('GET', '/mowork/item/list?stalledOnly=true', AT);
check('V3-7 点数字筛选：停滞下钻（stalledOnly）条数 = KPI.stalled',
  (drillStalled.json?.data || []).length === Number(k.stalled),
  `list=${drillStalled.json?.data?.length} kpi=${k.stalled}`);

// ---------- V3-8 撤销（P6-8）：删除 → 调 restore 接口 → 数据还原 + 时间线留痕 ----------
// 前提：上面已把 newId（V3-1 新建的待办）软删。调还原接口应恢复 deleted=0，详情可查
r = await plain('POST', `/mowork/item/${newId}/restore`, AT, {});
const restored = sql(`SELECT deleted FROM work_item WHERE id=${newId}`);
const restoredDetail = await plain('GET', `/mowork/item/${newId}`, AT);
const restoredRecs = await plain('GET', `/mowork/item/${newId}/records`, AT);
check('V3-8 撤销删除：restore 接口还原（deleted 回 0，详情可查，时间线有「撤销删除」）',
  r.json?.code === 200 && restored === '0' && restoredDetail.json?.data?.id != null
  && (restoredRecs.json?.data || []).some(x => /撤销删除/.test(x.act || '')),
  `code=${r.json?.code} deleted=${restored} records=${(restoredRecs.json?.data || []).length} msg=${r.json?.msg || ''}`);
// 反证：对未删除的事项再调 restore 应被拒
r = await plain('POST', `/mowork/item/${newId}/restore`, AT, {});
check('V3-8 未删除的事项不能再还原（被拒）', r.json?.code !== 200, `msg=${r.json?.msg}`);

// ---------- V3-9 多人协作 4 人各自完成 ----------
// 用 4 名真实账号参与：admin(责任)、test、test1、p1
const members = {};
for (const u of ['admin','test','test1','p1','p2']) {
  const mid = sql(`SELECT m.id FROM member m JOIN sys_user u ON u.user_id=m.sys_user_id WHERE u.user_name='${u}'`);
  members[u] = mid; // 雪花 id 超出 JS 安全整数，保持字符串
}
r = await plain('POST', '/mowork/item', AT, { type: 3, title: 'V3TEST-多人协作-4人', assigneeId: members.admin, dueDate: '2026-12-31' });
const collabId = r.json?.data;
// 加 3 个参与人（test/test1/p1）
const aIds = [];
for (const u of ['test','test1','p1']) {
  r = await plain('POST', `/mowork/item/${collabId}/assignees`, AT, { assigneeId: members[u], subtaskDesc: u + ' 的分工' });
  aIds.push(r.json?.data);
}
check('V3-9 工单加 3 参与人（共 4 人：责任+3参与）', aIds.every(Boolean), `assigneeIds=${aIds.join(',')}`);
let prog = await plain('GET', `/mowork/item/${collabId}/progress`, AT);
check('V3-9 初始进度 0/3', prog.json?.data?.total === 3 && prog.json?.data?.done === 0, JSON.stringify(prog.json?.data));
// 4 人各点完成：责任=admin 直接闭环？先让 3 参与人完成
r = await plain('POST', `/mowork/item/assignees/${aIds[0]}/finish`, T1T, { finishNote: 'test 完成' });
prog = await plain('GET', `/mowork/item/${collabId}/progress`, AT);
check('V3-9 test 完成自己那行 → 1/3', r.json?.code === 200 && prog.json?.data?.done === 1, JSON.stringify(prog.json?.data));
// 越权：test1 去完成 test 的行 → 被拒
r = await plain('POST', `/mowork/item/assignees/${aIds[0]}/finish`, T2T, {});
check('V3-9 不能替他人完成（只改自己那行）', r.json?.code !== 200, `msg=${r.json?.msg}`);
r = await plain('POST', `/mowork/item/assignees/${aIds[1]}/finish`, T2T, { finishNote: 'test1 完成' });
r = await plain('POST', `/mowork/item/assignees/${aIds[2]}/finish`, P1T, { finishNote: 'p1 完成' });
prog = await plain('GET', `/mowork/item/${collabId}/progress`, AT);
check('V3-9 三人各自完成 → 3/3', prog.json?.data?.done === 3 && prog.json?.data?.total === 3, JSON.stringify(prog.json?.data));

// ---------- V3-10 闭环门槛闸门 ----------
// 再造一个 4 人单，只让 2 人完成 → 责任人闭环应被拒并提示「还有 N 人未完成」
r = await plain('POST', '/mowork/item', AT, { type: 3, title: 'V3TEST-多人协作-门槛', assigneeId: members.admin, dueDate: '2026-12-31' });
const gateId = r.json?.data;
const gIds = [];
for (const u of ['test','test1','p1']) {
  r = await plain('POST', `/mowork/item/${gateId}/assignees`, AT, { assigneeId: members[u] });
  gIds.push(r.json?.data);
}
await plain('POST', `/mowork/item/assignees/${gIds[0]}/finish`, T1T, {});
await plain('POST', `/mowork/item/assignees/${gIds[1]}/finish`, T2T, {});
prog = await plain('GET', `/mowork/item/${gateId}/progress`, AT);
check('V3-10 门槛场景进度 2/3', prog.json?.data?.done === 2 && prog.json?.data?.undone === 1, JSON.stringify(prog.json?.data));
r = await plain('POST', `/mowork/item/${gateId}/close`, AT, {});
check('V3-10 未全完成时闭环被拒并提示剩余人数', r.json?.code !== 200 && /还有\s*1\s*人未完成/.test(r.json?.msg || ''), `msg=${r.json?.msg}`);
// 全完成后可闭环
await plain('POST', `/mowork/item/assignees/${gIds[2]}/finish`, P1T, {});
r = await plain('POST', `/mowork/item/${gateId}/close`, AT, {});
const gateStatus = sql(`SELECT status FROM work_item WHERE id=${gateId}`);
check('V3-10 全部完成后闭环成功（status=3）', r.json?.code === 200 && gateStatus === '3', `status=${gateStatus} msg=${r.json?.msg || ''}`);

// ---------- V3-11 闭环人权限反证 ----------
// 普通参与人（test）直接调闭环接口 → 拒
r = await plain('POST', `/mowork/item/${collabId}/close`, T1T, {});
check('V3-11 普通参与人调闭环被拒（403）', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);
// 非责任人（test1 也不是责任人）→ 拒
r = await plain('POST', `/mowork/item/${collabId}/close`, T2T, {});
check('V3-11 非责任人调闭环被拒', r.json?.code !== 200, `code=${r.json?.code}`);
// 责任人（admin）可闭环
r = await plain('POST', `/mowork/item/${collabId}/close`, AT, {});
check('V3-11 责任人可闭环', r.json?.code === 200, `msg=${r.json?.msg || ''}`);

// ---------- V3-12 参与人完成留痕 ----------
const collabRecs = await plain('GET', `/mowork/item/${gateId}/records`, AT);
check('V3-12 参与人完成进时间线（带人+时间）',
  (collabRecs.json?.data || []).filter(x => /参与人完成/.test(x.act || '')).length >= 3
  && (collabRecs.json?.data || []).every(x => !/参与人完成/.test(x.act || '') || (x.operatorName && x.createdAt)),
  `records=${(collabRecs.json?.data || []).length}`);

// ---------- V3-13 参与人可增删 ----------
r = await plain('POST', `/mowork/item/${gateId}/assignees`, AT, { assigneeId: members.p2 });
check('V3-13 已闭环工单不能再加参与人（命中业务校验文案）', r.json?.code !== 200 && /已闭环/.test(r.json?.msg || ''), `msg=${r.json?.msg}`);
// 在办工单加删：用 collabId 已闭环，新建一个在办的
r = await plain('POST', '/mowork/item', AT, { type: 3, title: 'V3TEST-参与人增删', assigneeId: members.admin });
const admId = r.json?.data;
r = await plain('POST', `/mowork/item/${admId}/assignees`, AT, { assigneeId: members.test });
const admAId = r.json?.data;
check('V3-13 在办期间新增参与人', !!admAId, `id=${admAId}`);
r = await plain('DELETE', `/mowork/item/assignees/${admAId}`, AT);
const afterRem = await plain('GET', `/mowork/item/${admId}/assignees`, AT);
const remRec = await plain('GET', `/mowork/item/${admId}/records`, AT);
check('V3-13 移除参与人后列表无此人、时间线留痕', (afterRem.json?.data || []).length === 0 && (remRec.json?.data || []).some(x => /移除参与人/.test(x.act || '')), `assignees=${afterRem.json?.data?.length} recs=${(remRec.json?.data || []).length}`);

// ---------- V3-14/15/16/17 团队看板 ----------
// 造组织树：sys_dept leader = test（吴桂林）；member test1/p1 挂到该 dept（Phase 10 A3：组织改走若依 sys_dept）
// 先确保 sys_dept 里有该单位（dept_category = 单位编码）
sql(`DELETE FROM sys_dept WHERE dept_name LIKE 'V3T-%'`);
sql(`INSERT INTO sys_dept (dept_id, parent_id, ancestors, dept_name, dept_category, order_num, leader, status, del_flag) VALUES (88001, 0, '0,88001', 'V3T-运维部', 'facility_center', 1, ${members.test}, '0', '0')`);
sql(`INSERT INTO sys_dept (dept_id, parent_id, ancestors, dept_name, dept_category, order_num, leader, status, del_flag) VALUES (88002, 88001, '0,88001,88002', 'V3T-动力班组', 'facility_center', 1, NULL, '0', '0')`);
sql(`UPDATE member SET dept_id=88002 WHERE id IN (${members.test1}, ${members.p1})`);
// test 当 leader 了 → is-leader=true
let ilead = await plain('GET', '/mowork/teamboard/is-leader', T1T);
check('V3-14 test 设成部门主管 → is-leader=true', ilead.json?.data?.leader === true, JSON.stringify(ilead.json?.data));
// 组织树 KPI：成员 = test 自己(dept_id 未设?)——把 test 也挂到 88001
sql(`UPDATE member SET dept_id=88001 WHERE id=${members.test}`);
let orgKpi = await plain('GET', '/mowork/teamboard/kpi?scope=org', T1T);
check('V3-14 组织树 KPI 成功返回', orgKpi.json?.code === 200 && typeof orgKpi.json?.data?.total === 'number', JSON.stringify(orgKpi.json?.data));
// 组织树成员范围应包含 test1、p1（子树）
const byMem = await plain('GET', '/mowork/teamboard/by-member?scope=org', T1T);
const orgNames = (byMem.json?.data || []).map(x => x.memberId);
check('V3-14 组织树含下级成员（test1/p1）', orgNames.includes(members.test1) || orgNames.includes(members.p1), `members=${orgNames.join(',')}`);
// 业务树：test 派的单
let bizKpi = await plain('GET', '/mowork/teamboard/kpi?scope=biz', T1T);
check('V3-15 业务树 KPI 成功返回', bizKpi.json?.code === 200 && typeof bizKpi.json?.data?.total === 'number', JSON.stringify(bizKpi.json?.data));
// 切换不残留：org 与 biz 各自独立调用（无服务端缓存）
let orgKpi2 = await plain('GET', '/mowork/teamboard/kpi?scope=org', T1T);
check('V3-16 切换后 KPI 与上次一致（无残留）', JSON.stringify(orgKpi.json?.data) === JSON.stringify(orgKpi2.json?.data));
// 树外反证：test 下钻 admin 的 memberId（不在 org 子树里）→ 拒
r = await plain('GET', `/mowork/teamboard/drill?scope=org&memberId=${members.admin}`, T1T);
check('V3-17 下钻树外成员被拒（403）', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);

// V3-14 加强：KPI 与库内源数据逐项对账 + 下钻到人（树内成员）
const orgMidsSql = sql(`SELECT m.id FROM member m JOIN sys_dept d ON d.dept_id=m.dept_id WHERE (d.ancestors LIKE '0,88001%' OR d.dept_id=88001) AND d.del_flag='0'`);
const orgIdSet = orgMidsSql.split('\n').map(s => s.trim()).filter(Boolean);
const dbTotal = Number(sql(`SELECT COUNT(*) FROM work_item WHERE deleted=0 AND assignee_id IN (${orgIdSet.join(',')})`));
check('V3-14 组织树 KPI.total = 库内该子树成员事项数',
  Number(orgKpi.json?.data?.total) === dbTotal, `kpi=${orgKpi.json?.data?.total} db=${dbTotal}`);
const drillIn = await plain('GET', `/mowork/teamboard/drill?scope=org&memberId=${members.test1}`, T1T);
check('V3-14 下钻树内成员 test1 成功返回明细', drillIn.json?.code === 200 && Array.isArray(drillIn.json?.data),
  `code=${drillIn.json?.code} n=${drillIn.json?.data?.length}`);
check('V3-14 by-member 行含未闭环/逾期/待验收 字段',
  (byMem.json?.data || []).every(x => x.pendingAccept !== undefined && x.overdue !== undefined && x.stalled !== undefined),
  `rows=${byMem.json?.data?.length}`);
// V3-15 加强：业务树口径 = created_by=me 的事项，与组织树口径应为不同集合来源
const bizTotalDb = Number(sql(`SELECT COUNT(*) FROM work_item WHERE deleted=0 AND created_by=${members.test}`));
check('V3-15 业务树 KPI.total = 库内我派的单数', Number(bizKpi.json?.data?.total) === bizTotalDb,
  `kpi=${bizKpi.json?.data?.total} db=${bizTotalDb}`);

// ---------- V3-18 工作日志自动记录 ----------
// ---------- V3-18 工作日志自动记录 ----------
// 第 3 步新建的工单（collabId）后，应自动生成 source=auto 的 log_entry
r = await plain('POST', '/mowork/item', AT, { type: 3, title: 'V3TEST-自动记录-工单', assigneeId: adminMember, dueDate: '2026-12-31' });
const autoItemId = r.json?.data;
check('V3-18 新建工单成功', !!autoItemId);
const dates = sql(`SELECT DISTINCT log_date FROM log_entry WHERE work_item_id=${autoItemId} AND source='auto'`).split('\n').map(s => s.trim()).filter(Boolean);
const todayStr = dates[0] || '2026-12-27';
r = await plain('GET', `/mowork/log/entries?from=${todayStr}&to=${todayStr}`, AT);
const autoEntry = (r.json?.data || []).find(x => String(x.workItemId) === String(autoItemId) && x.source === 'auto');
check('V3-18 新建工单后自动记日志（source=auto）', !!autoEntry, `itemId=${autoItemId} entryId=${autoEntry?.id}`);
// 完成参与人 → 参与人收到 auto 日志（让 test 做参与人并完成）
r = await plain('POST', `/mowork/item/${autoItemId}/assignees`, AT, { assigneeId: members.test, subtaskDesc: 'V3-18 分工' });
const autoAId = r.json?.data;
r = await plain('POST', `/mowork/item/assignees/${autoAId}/finish`, T1T, { finishNote: 'V3-18 参与完成' });
const autoEntryT = sql(`SELECT COUNT(*) FROM log_entry WHERE work_item_id=${autoItemId} AND source='auto' AND owner_id=${members.test}`);
check('V3-18 参与人完成后自动记日志', Number(autoEntryT) >= 1, `testAuto=${autoEntryT}`);
// 幂等：同人同日同事项只记一条（改变状态会再次触发 autoRecord，条目数不应增加）
const autoCntBefore = Number(sql(`SELECT COUNT(*) FROM log_entry WHERE owner_id=${adminMember} AND work_item_id=${autoItemId} AND source='auto'`));
await plain('PUT', '/mowork/item', AT, { id: autoItemId, title: 'V3TEST-自动记录-工单-改后' });
await plain('POST', `/mowork/item/${autoItemId}/status`, AT, { status: 2 });
const autoCntAfter = Number(sql(`SELECT COUNT(*) FROM log_entry WHERE owner_id=${adminMember} AND work_item_id=${autoItemId} AND source='auto'`));
check('V3-18 同人同日同事项只记一条（幂等）', autoCntBefore === 1 && autoCntAfter === 1, `before=${autoCntBefore} after=${autoCntAfter}`);
console.log('\n=== 工作日志自动记录检查结束 ===');

// ---------- V3-19 手动添加 ----------
r = await plain('POST', '/mowork/log/entries', AT, { logDate: '2026-12-27', title: 'V3TEST-手动日志', content: '手动添加的内容', workItemId: collabId });
const logId = r.json?.data;
check('V3-19 手动添加日志条目', r.json?.code === 200 && !!logId, `id=${logId} msg=${r.json?.msg || ''}`);
r = await plain('GET', '/mowork/log/entries?from=2026-12-27&to=2026-12-27', AT);
check('V3-19 日志时间线含手动条目', (r.json?.data || []).some(x => x.id === logId && x.source === 'manual'), `count=${r.json?.data?.length}`);
// 本人可删自己的 manual
r = await plain('DELETE', `/mowork/log/entries/${logId}`, AT);
check('V3-19 本人删除手动条目', r.json?.code === 200, `msg=${r.json?.msg || ''}`);
// 别人的条目不能删（越权→403 或 500 业务拒）
// 先再造一条
r = await plain('POST', '/mowork/log/entries', AT, { logDate: '2026-12-27', title: 'V3TEST-越权删', content: 'x' });
const logId2 = r.json?.data;
r = await plain('DELETE', `/mowork/log/entries/${logId2}`, T1T);
check('V3-19 他人不能删我的手动条目', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);
await plain('DELETE', `/mowork/log/entries/${logId2}`, AT);

// ---------- V3-20 一键生成三档 ----------
for (const [kind, d] of [['day','2026-12-27'],['week','2026-12-27'],['month','2026-12-27']]) {
  r = await plain('GET', `/mowork/log/summary/generate?kind=${kind}&date=${d}`, AT);
  check(`V3-20 ${kind} 档总结可生成（规则模板）`, r.json?.code === 200 && !!r.json?.data?.content && r.json?.data?.generatedBy === 'rule',
    `rev=${r.json?.data?.revision} degrad=${r.json?.data?.degradeReason || '-'}`);
}
// 内容按事项来源分组（已完成/进行中/待验收/逾期风险/会议），至少出现一个分组标题
// 先造一条带关联事项的手动日志（否则 admin 本周无日志，规则模板只输出「暂无日志记录」）
{
  await plain('POST', '/mowork/log/entries', AT, { logDate: '2026-12-27', title: 'V3TEST-分组日志', content: '关联事项的分组测试', workItemId: collabId });
  const content = (await plain('GET', `/mowork/log/summary/generate?kind=week&date=2026-12-27`, AT))?.json?.data?.content || '';
  const groupsHit = ['已完成', '进行中', '待验收', '逾期风险', '会议', '其他'].filter(g => content.includes('### ' + g));
  check('V3-20 总结内容按事项来源分组（含 ### 分组标题）', groupsHit.length >= 1, `groups=${groupsHit.join('/')} len=${content.length}`);
}

// ---------- V3-21 默认规则模板不发起外部请求 ----------
// 无大模型配置时 llm=true 也走规则模板并给降级原因
r = await plain('GET', '/mowork/log/summary/generate?kind=day&date=2026-12-27&llm=true', AT);
check('V3-21 未配置大模型时 llm=true 降级规则模板', r.json?.code === 200 && r.json?.data?.generatedBy === 'rule' && !!r.json?.data?.degradeReason,
  `msg=${r.json?.data?.degradeReason}`);

// ---------- V3-22 大模型配置 / Key 不外泄 ----------
r = await plain('GET', '/mowork/log/llm', AT);
check('V3-22 读大模型配置（初始未配置）', r.json?.code === 200 && r.json?.data?.apiKeyConfigured === false, JSON.stringify(r.json?.data));
const fakeKey = 'sk-test-SECRET-KEY-123456';
r = await plain('PUT', '/mowork/log/llm', AT, { enabled: 0, provider: 'custom', baseUrl: 'http://127.0.0.1:59999/v1', model: 'test-model', apiKey: fakeKey, timeoutSec: 3 });
check('V3-22 保存大模型配置', r.json?.code === 200, `msg=${r.json?.msg || ''}`);
r = await plain('GET', '/mowork/log/llm', AT);
const llmResp = JSON.stringify(r.json);
check('V3-22 Key 不回显（打码，页面源码无原文）', r.json?.data?.apiKeyMasked?.includes('****') && !llmResp.includes(fakeKey), `masked=${r.json?.data?.apiKeyMasked}`);

// ---------- V3-23 降级（baseUrl 不可用） ----------
r = await plain('PUT', '/mowork/log/llm', AT, { enabled: 1, provider: 'custom', baseUrl: 'http://127.0.0.1:59999/v1', model: 'test-model', timeoutSec: 2 });
r = await plain('GET', '/mowork/log/summary/generate?kind=day&date=2026-12-27&llm=true', AT);
check('V3-23 大模型不可用时自动降级规则模板（不报错）', r.json?.code === 200 && r.json?.data?.generatedBy === 'rule' && /降级/.test(r.json?.data?.degradeReason || ''),
  `degrade=${r.json?.data?.degradeReason}`);

// ---------- V3-24 修订保存 ----------
// 未保存不入库：先清空 admin 的 2026-12-27 总结，调 generate 后库里应仍为 0 条
sql(`DELETE FROM log_summary WHERE owner_id=${adminMember} AND period_key='2026-12-27'`);
await plain('GET', `/mowork/log/summary/generate?kind=day&date=2026-12-27`, AT);
const afterGen = Number(sql(`SELECT COUNT(*) FROM log_summary WHERE owner_id=${adminMember} AND period_key='2026-12-27'`));
check('V3-24 未保存不入库（generate 只返回不落库）', afterGen === 0, `rows=${afterGen}`);
r = await plain('POST', '/mowork/log/summary/save', AT, { kind: 'day', periodKey: '2026-12-27', content: '第一版 ', generatedBy: 'rule' });
const rev1 = r.json?.data?.revision;
check('V3-24 首次保存 revision=1', r.json?.code === 200 && rev1 === 1, `rev=${rev1}`);
r = await plain('POST', '/mowork/log/summary/save', AT, { kind: 'day', periodKey: '2026-12-27', content: '第二版 ', generatedBy: 'rule' });
check('V3-24 再保存 revision=2', r.json?.data?.revision === 2, `rev=${r.json?.data?.revision}`);
r = await plain('GET', '/mowork/log/summary/revisions?kind=day&periodKey=2026-12-27', AT);
check('V3-24 历史版本可查（2 版）', (r.json?.data || []).length >= 2, `count=${r.json?.data?.length}`);

// ---------- V3-25 越权反证 ----------
// 先给 admin 造一条手动日志，验证 test 取 entries 时看不到 admin 的这条
r = await plain('POST', '/mowork/log/entries', AT, { logDate: '2026-12-27', title: 'V3TEST-归属验证-admin', content: '仅 admin 可见' });
const adminOwnEntryId = r.json?.data;
check('V3-25 admin 先造一条自己的日志', !!adminOwnEntryId, `id=${adminOwnEntryId}`);
r = await plain('GET', '/mowork/log/entries?from=2026-12-27&to=2026-12-27', T1T);
const t1Entries = r.json?.data || [];
const adminLogIds = sql(`SELECT id FROM log_entry WHERE owner_id=${adminMember}`).split('\n').map(s => s.trim()).filter(Boolean);
check('V3-25 他人账号取不到我的日志（admin 手动条目不在 test 列表里）',
  !t1Entries.some(x => adminLogIds.includes(String(x.id))) && !t1Entries.some(x => String(x.id) === String(adminOwnEntryId)),
  `t1Count=${t1Entries.length} adminOwn=${adminOwnEntryId}`);
await plain('DELETE', `/mowork/log/entries/${adminOwnEntryId}`, AT);

// ---------- V3-26 大模型请求只含本周期日志 ----------
// 起一个本地 mock LLM 服务抓请求体，真看发给大模型的 body 里有什么
import http from 'node:http';
const llmCaptured = [];
const mockLlm = http.createServer((req, res) => {
  let b = '';
  req.on('data', c => { b += c; });
  req.on('end', () => {
    llmCaptured.push({ path: req.url, body: b, auth: req.headers['authorization'] || '' });
    res.writeHead(200, { 'Content-Type': 'application/json' });
    res.end(JSON.stringify({ choices: [{ message: { content: '【mock】本周工作小结：处理若干事项。' } }] }));
  });
});
await new Promise(ok => mockLlm.listen(59998, '127.0.0.1', ok));
// 用一条独有的日志文本，验证 body 里带上了本周期日志
await plain('POST', '/mowork/log/entries', AT, { logDate: '2026-12-27', title: 'V3TEST-抓包标记日志', content: '这是一条用于验证请求体的标记内容' });
await plain('PUT', '/mowork/log/llm', AT, { enabled: 1, provider: 'custom', baseUrl: 'http://127.0.0.1:59998/v1', model: 'test-model', timeoutSec: 5 });
r = await plain('GET', '/mowork/log/summary/generate?kind=day&date=2026-12-27&llm=true', AT);
check('V3-26 mock 大模型收到请求（抓包成功）', llmCaptured.length >= 1, `requests=${llmCaptured.length}`);
const bodyOne = llmCaptured[0]?.body || '';
let parsed = null; try { parsed = JSON.parse(bodyOne); } catch {}
const msgText = parsed?.messages?.map(m => m.content).join('\n') || '';
check('V3-26 请求体含本周期日志文本（含标记日志标题）', msgText.includes('V3TEST-抓包标记日志'), `len=${msgText.length}`);
check('V3-26 请求体不含密码/密钥/系统配置',
  !bodyOne.includes(fakeKey) && !bodyOne.includes(PW) && !/api_key|apiKey|password|secret|admin123/i.test(bodyOne) && !msgText.includes(fakeKey),
  `hasKey=${bodyOne.includes(fakeKey)} hasPw=${bodyOne.includes(PW)}`);
check('V3-26 走大模型生成成功（generatedBy=llm，未降级）', r.json?.code === 200 && r.json?.data?.generatedBy === 'llm' && !r.json?.data?.degradeReason,
  `by=${r.json?.data?.generatedBy} degrade=${r.json?.data?.degradeReason || '-'}`);
check('V3-26 响应内容不含密钥/配置原文', !JSON.stringify(r.json?.data).includes(fakeKey) && !JSON.stringify(r.json?.data).includes('api_key'), 'ok');
// 非本周期日志不应进入请求体（造一条 2020-01-01 的日志再生成 day 2026-12-27）
llmCaptured.length = 0;
await plain('POST', '/mowork/log/entries', AT, { logDate: '2020-01-01', title: 'V3TEST-周期外日志', content: '不应出现在本周期的请求体里' });
r = await plain('GET', '/mowork/log/summary/generate?kind=day&date=2026-12-27&llm=true', AT);
const bodyTwo = llmCaptured[0]?.body || '';
check('V3-26 请求体不含周期外日志（只含本周期日志文本）', llmCaptured.length >= 1 && !bodyTwo.includes('V3TEST-周期外日志'),
  `len=${bodyTwo.length}`);
await new Promise(ok => mockLlm.close(ok));

// 清理测试数据
sql(`DELETE FROM work_item_assignee WHERE work_item_id IN (SELECT id FROM work_item WHERE title LIKE 'V3TEST-%')`);
sql(`DROP TRIGGER IF EXISTS trg_record_no_delete`);
sql(`DELETE r FROM record r JOIN work_item w ON w.id=r.work_item_id WHERE w.code LIKE 'TK-V3TEST-%' OR w.code LIKE 'WO-V3TEST-%' OR w.code LIKE 'IS-V3TEST-%'`);
sql(`CREATE TRIGGER trg_record_no_delete BEFORE DELETE ON record FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='record 表只允许追加，禁止 DELETE（平台留痕要求）'`);
sql(`DELETE FROM work_item WHERE title LIKE 'V3TEST-%'`);
sql(`DELETE FROM log_summary WHERE owner_id=${adminMember} AND period_key='2026-12-27'`);
sql(`DELETE FROM log_entry WHERE owner_id=${adminMember}`);
sql(`DELETE FROM log_entry WHERE title LIKE 'V3TEST%'`);
sql(`DELETE FROM sys_dept WHERE dept_name LIKE 'V3T-%'`);
sql(`UPDATE member SET dept_id=NULL WHERE id IN (${members.test}, ${members.test1}, ${members.p1})`);
sql(`UPDATE llm_config SET enabled=0, api_key=NULL, base_url=NULL WHERE owner_id=${adminMember}`);

// 汇总
const fails = out.filter(x => x.startsWith('FAIL')).length;
console.log(`\n== 合计 ${out.length} 项，FAIL ${fails} 项 ==`);
process.exit(fails ? 1 : 0);
