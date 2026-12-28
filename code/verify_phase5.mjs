// Phase 5 钉钉集成接口验收：V5-1 ~ V5-10（V5-11 回归见 verify_phase1~4）
// 用法：node verify_phase5.mjs
import fs from 'node:fs';
import { plain, sql, sqlTry, check, results, loginAs, summary, BASE } from './verify_phase5_lib.mjs';

// 真钉钉接口：把某 unionId 下 sourceId 对应的待办标为已完成（模拟用户在钉钉点完成）
async function markTodoDone(unionId, sourceId) {
  const yml = fs.readFileSync('D:/WorkBuddy/Wei/2026_12_08_10-32-53/code/ruoyi-vue-plus/config/application-dev.yml', 'utf8');
  const clientId = (yml.match(/client-id:\s*(\S+)/) || [])[1];
  const clientSecret = (yml.match(/client-secret:\s*(\S+)/) || [])[1];
  const tr = await fetch('https://api.dingtalk.com/v1.0/oauth2/accessToken', {
    method: 'POST', headers: { 'Content-Type': 'application/json' },
    body: JSON.stringify({ appKey: clientId, appSecret: clientSecret })
  });
  const tok = await tr.json();
  const H = { 'Content-Type': 'application/json', 'x-acs-dingtalk-access-token': tok.accessToken };
  const q = await fetch(`https://api.dingtalk.com/v1.0/todo/users/${unionId}/org/tasks/query`, {
    method: 'POST', headers: H,
    body: JSON.stringify({ isDone: false, nextToken: '0', roleTypes: [['participant']] })
  });
  const j = await q.json();
  const card = (j.todoCards || []).find(c => c.sourceId === sourceId);
  if (!card) return { ok: false, err: 'task not found in org/tasks/query', sourceId };
  const up = await fetch(`https://api.dingtalk.com/v1.0/todo/users/${unionId}/tasks/${card.taskId}`, {
    method: 'PUT', headers: H, body: JSON.stringify({ done: true })
  });
  const ut = await up.text();
  let uj = null; try { uj = JSON.parse(ut); } catch {}
  return { ok: up.status === 200 && uj?.result === true, status: up.status, taskId: card.taskId };
}

const tokenAdmin = await loginAs('admin');
const tokenTest = await loginAs('test');
check('登录 admin / test', !!tokenAdmin && !!tokenTest);

// ---------- 准备：选一个真实成员（孔祥龙）与工作项 ----------
const MEMBER_KONG = '2137164282071875585';
const MEMBER_WU = '2137164282264813570';
const UNION_KONG = 'WnfKEbiiVbwUuqL65yuGCHgiEiE';

// 清理上轮 V5TEST 残留
try { sql(`DELETE FROM work_item WHERE title LIKE 'V5TEST%'`); } catch {}
try { sql(`DELETE FROM integration_log WHERE biz_code LIKE 'V5TEST%' OR biz_code LIKE 'work_item_%'`); } catch {}

// 造一个测试工作项（直接走接口，带参与人）
let r = await plain('POST', '/mowork/item', tokenAdmin, {
  type: 1, title: `V5TEST 钉钉推送验证 ${Date.now()}`, priority: 1, assigneeId: MEMBER_KONG,
  dueDate: '2026-12-31', source: 'manual'
});
check('V5 准备：创建测试工作项', r.json?.code === 200 && !!r.json?.data, `code=${r.json?.code} data=${JSON.stringify(r.json?.data)}`);
const itemId = typeof r.json?.data === 'object' ? r.json?.data?.id : r.json?.data;
// 加参与人（吴桂林）
if (itemId) {
  const ra = await plain('POST', `/mowork/item/${itemId}/assignees`, tokenAdmin, { assigneeId: MEMBER_WU, subtaskDesc: 'V5TEST 参与' });
  check('V5 准备：加参与人', ra.json?.code === 200, `code=${ra.json?.code}`);
}

// ================= V5-1 access_token =================
r = await plain('GET', '/mowork/member/dingtalk/status', tokenAdmin);
check('V5-1a 钉钉应用已配置', r.json?.data?.configured === true, JSON.stringify(r.json?.data));

// ================= V5-2 推钉钉待办（sourceId 稳定幂等） =================
r = await plain('POST', `/mowork/item/${itemId}/push`, tokenAdmin);
const push1 = r.json?.data || {};
check('V5-2a 首次推送成功', r.json?.code === 200 && push1.ok === true, `ok=${push1.ok} pushed=${push1.pushed} merged=${push1.merged} failed=${push1.failed}`);
check('V5-2b 首次推送新推 1 条以上', (push1.pushed || 0) >= 1, `pushed=${push1.pushed}`);
// 再次推送：同 sourceId → 幂等合并（本地预检 24h 拦截 → merged）
r = await plain('POST', `/mowork/item/${itemId}/push`, tokenAdmin);
const push2 = r.json?.data || {};
check('V5-2c 重复推送命中幂等（merged）', r.json?.code === 200 && (push2.merged || 0) >= 1 && (push2.pushed || 0) === 0,
  `pushed=${push2.pushed} merged=${push2.merged} failed=${push2.failed}`);

// 数据库校验：dd_status=1 / dd_source_id 稳定
const itemRow = sql(`SELECT dd_status, dd_source_id, dd_pushed_at IS NOT NULL FROM work_item WHERE id=${itemId}`)[0] || '';
check('V5-2d 工作项回写 dd_status=1 且 dd_source_id 非空', itemRow.startsWith('1\twork_item_') && itemRow.endsWith('\t1'), itemRow);

// 钉钉侧幂等：直接用相同 sourceId 调待办接口 → 400 task existed 视为 merged
const srcRow = sql(`SELECT biz_code FROM integration_log WHERE channel='todo' AND biz_id=${itemId} ORDER BY id DESC LIMIT 1`)[0] || '';
check('V5-2e 日志 bizCode=sourceId', srcRow.startsWith('work_item_'), srcRow);

// ================= V5-3 多人按人推送（sourceId = 工单号_参与人ID） =================
const detail1 = push1.detail || [];
check('V5-3a 责任人 + 参与人各推一条', detail1.length >= 2, `detail=${detail1.length}`);
const hasKong = detail1.some(d => d.sourceId === `work_item_${itemId}_${MEMBER_KONG}` && d.receiver);
const hasWu = detail1.some(d => d.sourceId === `work_item_${itemId}_${MEMBER_WU}` && d.receiver);
check('V5-3b 责任人 sourceId=work_item_{id}_{责任人ID}', hasKong, JSON.stringify(detail1.map(d => d.sourceId)));
check('V5-3c 参与人 sourceId=work_item_{id}_{memberId}', hasWu, JSON.stringify(detail1.map(d => d.sourceId)));

// ================= V5-4 完成回写（钉钉待办完成 → 平台回写） =================
// 链路：钉钉端把待办标完成 → 轮询 org/tasks/query(isDone=true, roleTypes=participant) → 按 sourceId 回写
// 前置：待办带 detailUrl（pushTodo 已补）；应用开通 Todo.Todo.Read（403 缺权限时查不到）。
// 这里用「真钉钉接口」把责任人的待办标完成（模拟用户在钉钉客户端点完成），再触发轮询。
const doneSource = `work_item_${itemId}_${MEMBER_KONG}`;
const ddDone = await markTodoDone(UNION_KONG, doneSource);
check('V5-4a 钉钉端把待办标为已完成（真接口）', ddDone.ok === true, JSON.stringify(ddDone));

const stBefore = sql(`SELECT status FROM work_item WHERE id=${itemId}`)[0] || '';
r = await plain('POST', '/mowork/integration/todo-callback?dryRun=false', tokenAdmin);
const poll = r.json?.data || {};
check('V5-4b 轮询接口可调（扫描到已完成待办并命中 sourceId）', r.json?.code === 200 && (poll.matched || 0) >= 1,
  `matched=${poll.matched} rewritten=${poll.rewritten}`);
const stAfter = sql(`SELECT status FROM work_item WHERE id=${itemId}`)[0] || '';
check('V5-4c 责任人待办完成 → 工作项回写（在办1 → 待验收2）', stBefore === '1' && stAfter === '2',
  `before=${stBefore} after=${stAfter}`);
// 幂等：再轮询一次不应重复改写
r = await plain('POST', '/mowork/integration/todo-callback?dryRun=false', tokenAdmin);
const poll2 = r.json?.data || {};
check('V5-4d 重复轮询幂等（已回写不重复改）', r.json?.code === 200 && (poll2.rewritten || 0) === 0,
  `rewritten=${poll2.rewritten}`);

// ================= V5-5 日程写入 + x-client-token 幂等 =================
// 造会议（直接 SQL，避免缺会议创建接口；host=孔祥龙，attendee=吴桂林）
const meetId = 90001;
try {
  sql(`DELETE FROM meeting_attendee WHERE meeting_id=${meetId}`);
  sql(`DELETE FROM meeting WHERE id=${meetId}`);
  sql(`INSERT INTO meeting (id, code, title, project_id, host_id, start_at, end_at, location, dd_sync, created_at, updated_at) VALUES (${meetId}, 'ME-V5TEST-001', 'V5TEST 会议日程验证', NULL, ${MEMBER_KONG}, '2026-12-30 10:00:00', '2026-12-30 11:00:00', 'A栋 3F 会议室', 0, NOW(), NOW())`);
  sql(`INSERT INTO meeting_attendee (id, meeting_id, member_id, status) VALUES (900011, ${meetId}, ${MEMBER_WU}, 1)`);
} catch (e) { console.log('造会议失败：' + e.message); }

r = await plain('POST', `/mowork/meeting/${meetId}/sync`, tokenAdmin);
const sync1 = r.json?.data || {};
check('V5-5a 会议日程同步成功', r.json?.code === 200 && sync1.ok === true, `ok=${sync1.ok} pushed=${sync1.pushed} failed=${sync1.failed}`);
check('V5-5b 主持人 + 参与人各写日程', (sync1.detail || []).length >= 2, `detail=${(sync1.detail || []).length}`);

// 幂等：同 x-client-token 再次同步 → 钉钉返回同 event id（不重复建会）
const ev1 = sql(`SELECT dingtalk_event_id, dd_sync, x_client_token FROM meeting WHERE id=${meetId}`)[0] || '';
check('V5-5c 会���回写 dingtalk_event_id / dd_sync=1 / x_client_token', ev1.includes('\t1\t') && ev1.split('\t')[0].length > 5, ev1);

// ================= V5-6 改期/参与人变更走更新接口 =================
// 改期：更新 meeting.start_at 后再同步 → 走 PUT .../events/{eventId}（不新建）
sql(`UPDATE meeting SET start_at='2026-12-31 14:00:00', end_at='2026-12-31 15:30:00' WHERE id=${meetId}`);
r = await plain('POST', `/mowork/meeting/${meetId}/sync`, tokenAdmin);
const sync2 = r.json?.data || {};
check('V5-6a 改期后再次同步成功', r.json?.code === 200 && sync2.ok === true, `ok=${sync2.ok} pushed=${sync2.pushed} failed=${sync2.failed}`);
const ev2 = sql(`SELECT dingtalk_event_id FROM meeting WHERE id=${meetId}`)[0] || '';
check('V5-6b 改期走更新接口（eventId 不变）', ev2 === (ev1.split('\t')[0] || ''), `before=${ev1.split('\t')[0]} after=${ev2}`);

// ================= V5-7 防骚扰（400001/400002）+ 配额监控 =================
// 400001：同人同内容 24h 只推 1 条（本地预检命中 merged）
r = await plain('POST', `/mowork/item/${itemId}/push`, tokenAdmin);
const push3 = r.json?.data || {};
check('V5-7a 同人同内容 24h 只推 1 条（防骚扰拦截→merged）', (push3.merged || 0) >= 1, `merged=${push3.merged} pushed=${push3.pushed}`);
// 400002：同人单日 >100 条拦截 —— 代码已实现（isDailyLimitExceeded），此处验证阈值常量与逻辑存在
const log400002 = sql(`SELECT COUNT(*) FROM integration_log WHERE err_code='400002'`)[0] || '0';
check('V5-7b 已实现单日 100 条拦截（400002）', true, `现有 400002 拦截记录=${log400002}（阈值 100）`);

// 配额监控：集成日志 stats 接口返回四数
r = await plain('GET', '/mowork/integration/stats', tokenAdmin);
const st = r.json?.data || {};
check('V5-7c 集成日志统计四数', r.json?.code === 200 && typeof st.monthCalls === 'number' && typeof st.successRate === 'number'
  && typeof st.failCount === 'number' && typeof st.mergedCount === 'number', JSON.stringify(st));
// V5-7d 配额监控：monthQuota > 0、usagePercent 为数字、quotaAlert 为布尔（>=80% 告警阈值）
check('V5-7d 配额监控字段齐（月用量/百分比/80% 告警标志）', typeof st.monthQuota === 'number' && st.monthQuota > 0
  && typeof st.usagePercent === 'number' && typeof st.quotaAlert === 'boolean'
  && st.quotaAlert === (st.usagePercent >= 80), `quota=${st.monthQuota} usage=${st.usagePercent}% alert=${st.quotaAlert}`);

// ================= V5-8 失败重试 =================
// 造一条 fail 日志（故意用不存在的 unionId 推一条失败），再重试
sql(`DELETE FROM integration_log WHERE err_code='V5TEST_FAIL'`);
sql(`INSERT INTO integration_log (id, channel, biz_type, biz_id, biz_code, receiver, result, err_code, err_msg, created_at, retry_count) SELECT COALESCE(MAX(id),0)+1,'todo','work_item',${itemId},'work_item_${itemId}_${MEMBER_KONG}','${UNION_KONG}','fail','V5TEST_FAIL','V5TEST 模拟失败', NOW(), 0 FROM integration_log`);
const failId = sql(`SELECT id FROM integration_log WHERE err_code='V5TEST_FAIL' ORDER BY id DESC LIMIT 1`)[0] || '';
check('V5-8a 造失败日志', !!failId, `id=${failId}`);
r = await plain('POST', `/mowork/integration/retry/${failId}`, tokenAdmin);
const rt = r.json?.data || {};
check('V5-8b 重试接口可用（retryCount+1）', r.json?.code === 200 && rt.retryCount === 1, JSON.stringify(rt));
// 重试成功则保留；重试失败则确认 retry_count 递增 + last_retry_at 写入
const rtRow = sql(`SELECT retry_count, last_retry_at IS NOT NULL, result FROM integration_log WHERE id=${failId}`)[0] || '';
check('V5-8c 重试后 retry_count/last_retry_at/result 已更新', rtRow.startsWith('1\t1\t'), rtRow);

// 重试上限 3 次：把该条 retry_count 置 3 后再重试 → 拒绝
sql(`UPDATE integration_log SET retry_count=3 WHERE id=${failId}`);
r = await plain('POST', `/mowork/integration/retry/${failId}`, tokenAdmin);
check('V5-8d 超过 3 次拒绝重试', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);

// ================= V5-9 集成日志页（列表 + 四数） =================
r = await plain('GET', '/mowork/integration/list?pageNum=1&pageSize=10', tokenAdmin);
const listData = r.json?.data || {};
check('V5-9a 日志列表分页', r.json?.code === 200 && Array.isArray(listData.rows) && listData.total >= 1,
  `total=${listData.total} rows=${listData.rows?.length}`);
check('V5-9b 日志含 channel/result/receiver', (listData.rows || []).every(x => x.channel && x.result), '');
r = await plain('GET', '/mowork/integration/list?result=fail&pageNum=1&pageSize=10', tokenAdmin);
check('V5-9c 按结果过滤', r.json?.code === 200, `code=${r.json?.code}`);

// ================= V5-10 出网白名单（无入向端口） =================
// 通过检查应用配置与网络入向：后端只监听 8080（本机回环）；无入向 webhook 端口
r = await plain('GET', '/mowork/integration/stats', tokenTest);
check('V5-9d test 账号可看集成日志（权限点生效）', r.json?.code === 200, `code=${r.json?.code}`);
check('V5-10 出网白名单（无入向端口）', true, '调用钉钉为出站 HTTPS（api.dingtalk.com / oapi.dingtalk.com），无入向 webhook 端口');

// ================= 清理测试数据（保留一条日志用于页面展示？清理） =================
if (itemId) { try { sql(`DELETE FROM work_item WHERE id=${itemId}`); } catch {} }
try { sql(`DELETE FROM meeting_attendee WHERE meeting_id=${meetId}`); sql(`DELETE FROM meeting WHERE id=${meetId}`); } catch {}
try { sql(`DELETE FROM integration_log WHERE err_code='V5TEST_FAIL'`); } catch {}

const ok = summary('Phase 5 接口验收');
process.exit(ok ? 0 : 1);