// Phase 6 报表 + 小结 + 广播 + 大事记 接口验收：V6-1~V6-8 + V6-10~V6-18（V6-9 回归见 verify_phase1~5）
// 用法：node verify_phase6.mjs
import { plain, sql, sqlTry, check, results, loginAs, summary, BASE } from './verify_phase5_lib.mjs';

const tokenAdmin = await loginAs('admin');   // 超管 / 管理员（role=1）
const tokenTest = await loginAs('test');     // 吴桂林 role=2 管理员
const tokenMember = await loginAs('test1');  // 成员角色（role_key=test2 仅本人权限）
check('登录 admin / test / test1', !!tokenAdmin && !!tokenTest && !!tokenMember);

const MEMBER_KONG = '2137164282071875585';
const MEMBER_WU = '2137164282264813570';
const today = new Date().toISOString().slice(0, 10);
const d = (s) => new Date(s).toISOString().slice(0, 10);

// 清理上轮 V6TEST 残留
try { sql("DELETE FROM work_item WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM report_summary WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM broadcast WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM milestone WHERE title LIKE 'V6TEST%' OR title LIKE '手动大事记%' OR title LIKE '临时大事记%'"); } catch {}

// ================= V6-1 日报：六块齐（P10-1） =================
let r = await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
let day = r.json?.data;
check('V6-1a 日报返回六块字段', r.json?.code === 200 && ['done', 'dueToday', 'overdue', 'progress', 'meetings', 'summaries'].every(k => day && k in day),
  `keys=${day ? Object.keys(day).join(',') : 'null'}`);
// 造一条「今天到期」的待办
let cr = await plain('POST', '/mowork/item', tokenAdmin, {
  type: 1, title: `V6TEST 今日到期事项 ${Date.now()}`, priority: 1, assigneeId: MEMBER_KONG, dueDate: today, source: 'manual'
});
const todayItemId = typeof cr.json?.data === 'object' ? cr.json?.data?.id : cr.json?.data;
check('V6-1 造今日到期事项', cr.json?.code === 200 && !!todayItemId, `code=${cr.json?.code}`);
r = await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
day = r.json?.data;
const dueTodayHas = (day?.dueToday || []).some(x => String(x.id) === String(todayItemId));
check('V6-1b 今日到期含新建事项', dueTodayHas, `dueToday=${(day?.dueToday || []).map(x => x.id).join(',')}`);
// 造一条今天的工作日志（进展块）
const logRes = await plain('POST', '/mowork/log/entries', tokenAdmin, {
  logDate: today, title: `V6TEST 进展记录 ${Date.now()}`, content: '完成 CRAH-07 回风温度排查', source: 'manual'
});
const logId = logRes.json?.data;
check('V6-1 造今日工作日志', logRes.json?.code === 200 && !!logId, `code=${logRes.json?.code}`);
r = await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
day = r.json?.data;
check('V6-1c 工作进展含今日日志', (day?.progress || []).some(x => x.logDate === today), `progress=${(day?.progress || []).length}`);
// 造一条今天的小结
r = await plain('POST', '/mowork/report/summary', tokenAdmin, {
  title: `V6TEST 当日小结 ${Date.now()}`, major: '暖通', summaryDate: today, type: 'day',
  content: '<p><strong>今日小结</strong></p><ul><li>排查 CRAH-07</li></ul>', gain: '发现问题'
});
const sumId = r.json?.data;
check('V6-1 造当日小结', r.json?.code === 200 && !!sumId, `code=${r.json?.code}`);
r = await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
day = r.json?.data;
check('V6-1d 当日小结含新建小结', (day?.summaries || []).some(x => String(x.id) === String(sumId)), `summaries=${(day?.summaries || []).length}`);

// ================= V6-2 周报 / 月报 =================
r = await plain('GET', `/mowork/report/weekly?date=${today}`, tokenAdmin);
const week = r.json?.data;
check('V6-2a 周报 200 + 口径字段', r.json?.code === 200 && week?.kind === 'week' && !!week?.rangeStart && !!week?.rangeEnd
  && ['done', 'dueThisWeek', 'overdue', 'progress', 'summaries'].every(k => k in week),
  `range=${week?.rangeStart}~${week?.rangeEnd}`);
r = await plain('GET', `/mowork/report/monthly?date=${today}`, tokenAdmin);
const month = r.json?.data;
check('V6-2b 月报 200 + 口径字段 + 月度节奏', r.json?.code === 200 && month?.kind === 'month' && Array.isArray(month?.rhythm) && month.rhythm.length >= 28,
  `rhythm=${month?.rhythm?.length}`);
// 口径正确性：月报 done 应是本月内闭环的，且 dueThisMonth 含月末到期事项
check('V6-2c 月报区间覆盖整月', month?.rangeStart?.endsWith('-01') && month?.rangeEnd === d(today.slice(0, 8) + '01').slice(0, 8) + String(new Date(Number(today.slice(0, 4)), Number(today.slice(5, 7)), 0).getDate()).padStart(2, '0'),
  `${month?.rangeStart} ~ ${month?.rangeEnd}`);

// ================= V6-3 翻页 =================
r = await plain('GET', '/mowork/report/daily?date=2026-12-27', tokenAdmin);
const prev = r.json?.data;
r = await plain('GET', '/mowork/report/daily?date=2026-12-28', tokenAdmin);
const cur = r.json?.data;
check('V6-3a 日期切换数据随之变', r.json?.code === 200 && prev?.title !== cur?.title && prev?.date !== cur?.date,
  `12-27:${prev?.title}  vs  12-28:${cur?.title}`);
check('V6-3b 日期参数回传一致', prev?.date === '2026-12-27' && cur?.date === '2026-12-28');

// ================= V6-4 只读口径反证 =================
// 4a：空模块显示「未记录」——没有数据的日子（2027-01-01）当天型模块（进展/小结/日程）为未记录，
// 且内容空数组；待办三块按全量口径（逾期会累积），另验证「今天」有数据时对应块不为未记录
r = await plain('GET', '/mowork/report/daily?date=2027-01-01', tokenAdmin);
const empty = r.json?.data;
check('V6-4a 空日期进展/小结/日程均标未记录（不补写）',
  r.json?.code === 200 && empty?.empty?.progress === true && empty?.empty?.summaries === true && empty?.empty?.meetings === true
  && (empty?.progress || []).length === 0 && (empty?.summaries || []).length === 0 && (empty?.meetings || []).length === 0,
  JSON.stringify(empty?.empty));
// 4a2：有数据的日子，有数据的那块不为未记录（与 4a 互证）
r = await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
const dayEmpty = r.json?.data?.empty || {};
check('V6-4a2 有数据块不为未记录（进展/小结已造）', dayEmpty.progress === false && dayEmpty.summaries === false, JSON.stringify(dayEmpty));
// 4b：报表不可编辑——没有编辑接口（PUT/POST 到 /mowork/report/daily 应 404/405/非200）
r = await plain('PUT', '/mowork/report/daily', tokenAdmin, { date: today });
check('V6-4b 报表无编辑接口（PUT 被拒）', r.json?.code !== 200, `status=${r.status} code=${r.json?.code}`);
r = await plain('POST', '/mowork/report/daily', tokenAdmin, { date: today });
check('V6-4c 报表无新增接口（POST 被拒）', r.json?.code !== 200, `status=${r.status} code=${r.json?.code}`);
// 4d：报表不落库（daily 调多少次都不产生数据变化）
const cntBefore = Number(sql(`SELECT COUNT(*) FROM work_item WHERE title LIKE 'V6TEST%'`)[0]);
await plain('GET', `/mowork/report/daily?date=${today}`, tokenAdmin);
const cntAfter = Number(sql(`SELECT COUNT(*) FROM work_item WHERE title LIKE 'V6TEST%'`)[0]);
check('V6-4d 报表只读不改数据', cntBefore === cntAfter, `${cntBefore} -> ${cntAfter}`);

// ================= V6-5 一键复制（P10-6） =================
r = await plain('GET', `/mowork/report/copy?kind=day&date=${today}`, tokenAdmin);
const copyText = r.json?.data?.text;
check('V6-5a 复制接口返回纯文本', r.json?.code === 200 && typeof copyText === 'string' && copyText.length > 20, `len=${copyText?.length}`);
check('V6-5b 纯文本含六块标题', ['【已完成】', '【今日到期】', '【逾期未完成】', '【工作进展】', '【日程】', '【小结】'].every(k => copyText?.includes(k)));
// 空日期应显示「未记录」而不是编造
r = await plain('GET', '/mowork/report/copy?kind=day&date=2027-01-01', tokenAdmin);
check('V6-5c 空日期纯文本标未记录', r.json?.data?.text?.includes('未记录'));

// ================= V6-6 工作小结（P10-7） =================
// 6a 富文本 @create 已验；校验内容保留加粗/列表/表格
const richHtml = '<p><strong>加粗标题</strong></p><ul><li>列表项1</li><li>列表项2</li></ul><table><tbody><tr><td>单元格A</td><td>单元格B</td></tr></tbody></table>';
r = await plain('POST', '/mowork/report/summary', tokenAdmin, {
  title: `V6TEST 富文本小结 ${Date.now()}`, major: '电气', summaryDate: today, type: 'week', content: richHtml, gain: '收获'
});
const richId = r.json?.data;
check('V6-6a 富文本小结保存成功', r.json?.code === 200 && !!richId);
r = await plain('GET', `/mowork/report/summary/${richId}`, tokenAdmin);
const richBack = r.json?.data;
check('V6-6b 富文本回读保留加粗/列表/表格', richBack?.content?.includes('<strong>') && richBack?.content?.includes('<ul>') && richBack?.content?.includes('<table>'),
  `content=${richBack?.content?.slice(0, 80)}`);
// 6c TXT 导入（转 HTML 保留换行/列表/表格）
const txt = 'V6TEST 导入的 TXT 小结\n\n- 列表一\n- 列表二\n\n| 列1 | 列2 |\n|---|---|\n| A | B |\n\n**重点**这一行';
r = await plain('POST', '/mowork/report/summary/import', tokenAdmin, { fileName: 'V6TEST_import.txt', content: txt, type: 'week', major: '弱电', summaryDate: today });
const txtId = r.json?.data?.id;
check('V6-6c TXT 导入成功', r.json?.code === 200 && !!txtId, `code=${r.json?.code}`);
r = await plain('GET', `/mowork/report/summary/${txtId}`, tokenAdmin);
const txtBack = r.json?.data;
check('V6-6d TXT 导入转 HTML 保留排版', txtBack?.content?.includes('<ul>') && txtBack?.content?.includes('<table>') && txtBack?.content?.includes('<strong>'),
  `content=${txtBack?.content?.slice(0, 100)}`);
// 6e 导入的小结可被报表引用
r = await plain('GET', `/mowork/report/weekly?date=${today}`, tokenAdmin);
check('V6-6e 导入的小结可被周报引用（summaries 含）', (r.json?.data?.summaries || []).some(x => String(x.id) === String(txtId)),
  `summaries=${(r.json?.data?.summaries || []).map(x => x.id).join(',')}`);

// ================= V6-7 广播发布/范围/有效期 =================
const bAll = await plain('POST', '/mowork/broadcast', tokenAdmin, { title: `V6TEST 全体广播 ${Date.now()}`, content: '全体可见内容', scope: 'all', pinned: 0, validDays: 1 });
const bAllId = bAll.json?.data;
check('V6-7a 发全体广播', bAll.json?.code === 200 && !!bAllId, `code=${bAll.json?.code} data=${JSON.stringify(bAll.json?.data)}`);
const bUnit = await plain('POST', '/mowork/broadcast', tokenAdmin, { title: `V6TEST 本单位广播 ${Date.now()}`, content: '本单位可见', scope: 'unit', scopeTarget: '1', pinned: 0, validDays: 3 });
const bUnitId = bUnit.json?.data;
check('V6-7b 发本单位广播', bUnit.json?.code === 200 && !!bUnitId, `code=${bUnit.json?.code}`);
const bMembers = await plain('POST', '/mowork/broadcast', tokenAdmin, { title: `V6TEST 指定人广播 ${Date.now()}`, content: '仅指定人可见', scope: 'members', scopeTarget: MEMBER_WU, pinned: 1, validDays: 7 });
const bMembersId = bMembers.json?.data;
check('V6-7c 发指定人广播（置顶）', bMembers.json?.code === 200 && !!bMembersId, `code=${bMembers.json?.code}`);
// 7d 范围校验：admin(孔祥龙 unit=1) 看 active 应含全体 + 本单位，不含「指定吴桂林」；test(吴桂林) 应含全体 + 指定人
let actAdmin = (await plain('GET', '/mowork/broadcast/active', tokenAdmin)).json?.data || [];
let actTest = (await plain('GET', '/mowork/broadcast/active', tokenTest)).json?.data || [];
check('V6-7d 全体广播所有人可见', actAdmin.some(b => String(b.id) === String(bAllId)) && actTest.some(b => String(b.id) === String(bAllId)));
check('V6-7e 本单位广播本单位可见', actAdmin.some(b => String(b.id) === String(bUnitId)));
check('V6-7f 指定人广播仅指定人可见', actTest.some(b => String(b.id) === String(bMembersId)) && !actAdmin.some(b => String(b.id) === String(bMembersId)),
  `admin有=${actAdmin.some(b => String(b.id) === String(bMembersId))} test有=${actTest.some(b => String(b.id) === String(bMembersId))}`);
// 7g 有效期：过期自动不显示（造一条已过期的：直接改 end_at 为昨天）
await plain('GET', '/mowork/broadcast/active', tokenAdmin);
const expired = await plain('POST', '/mowork/broadcast', tokenAdmin, { title: `V6TEST 过期广播 ${Date.now()}`, content: '已过期', scope: 'all', validDays: 1 });
const expiredId = expired.json?.data;
try { sql(`UPDATE broadcast SET end_at = DATE_SUB(NOW(), INTERVAL 1 DAY) WHERE id = ${expiredId}`); } catch {}
actAdmin = (await plain('GET', '/mowork/broadcast/active', tokenAdmin)).json?.data || [];
check('V6-7g 过期广播自动不显示', expired.json?.code === 200 && !actAdmin.some(b => String(b.id) === String(expiredId)),
  `expiredId=${expiredId}`);

// ================= V6-8 跑马灯 + 撤回 =================
// 8a 置顶优先：active 列表里 pinned=1 的排在 pinned=0 前
const pinnedFirst = actTest.findIndex(b => b.pinned === 1) < actTest.findIndex(b => b.pinned === 0);
check('V6-8a 跑马灯置顶优先', pinnedFirst && actTest.some(b => b.pinned === 1), `pins=${actTest.map(b => b.pinned).join(',')}`);
// 8b 撤回后立即停播
r = await plain('PUT', `/mowork/broadcast/${bAllId}/revoke`, tokenAdmin);
check('V6-8b 撤回广播成功', r.json?.code === 200, `code=${r.json?.code}`);
actAdmin = (await plain('GET', '/mowork/broadcast/active', tokenAdmin)).json?.data || [];
check('V6-8c 撤回后立即停播（active 不含）', !actAdmin.some(b => String(b.id) === String(bAllId)));
// 8d 重复撤回被拒
r = await plain('PUT', `/mowork/broadcast/${bAllId}/revoke`, tokenAdmin);
check('V6-8d 重复撤回被拒', r.json?.code !== 200, `code=${r.json?.code} msg=${r.json?.msg}`);

// ================= V6-10 大事记自动收录 =================
// 10a 项目阶段验收通过 → 自动收录：造一条实际验收结束的阶段
const projId = 4001;
const phaseEnd = d(today);
try {
  sql(`UPDATE project_phase SET actual_end = '${today} 18:00:00' WHERE id = 5004`);
} catch (e) { console.log('phase update err', e); }
r = await plain('POST', '/mowork/milestone/collect', tokenAdmin);
check('V6-10a 自动收录扫描可调', r.json?.code === 200, `code=${r.json?.code} data=${JSON.stringify(r.json?.data)?.slice(0, 200)}`);
r = await plain('GET', `/mowork/milestone/list?year=${new Date().getFullYear()}`, tokenAdmin);
let mList = r.json?.data || [];
const phaseMs = mList.find(m => m.source === 'auto' && String(m.projectId) === String(projId));
check('V6-10b 项目阶段验收通过自动进大事记', !!phaseMs && phaseMs.source === 'auto' && phaseMs.projectId === Number(projId),
  `found=${JSON.stringify(phaseMs)?.slice(0, 200)}`);
// 10c 紧急级 DCIM 告警 → 自动收录（seed 有 2 条紧急告警 11001/11002）
const alarmMs = mList.filter(m => m.source === 'auto' && m.alarmId != null);
check('V6-10c 紧急级 DCIM 告警自动进大事记', alarmMs.length >= 1, `alarmMs=${alarmMs.map(m => m.refKey).join(',')}`);
check('V6-10d 自动条目带关联（refKey/type=alarm）', alarmMs.length >= 1 && alarmMs.every(m => m.type === 'alarm' && m.refKey),
  JSON.stringify(alarmMs[0])?.slice(0, 160));

// ================= V6-11 未达门槛不进 =================
// 11a 造一条普通级（提示）告警 → 不进大事记
try {
  sql(`DELETE FROM dcim_alarm WHERE alarm_code = 'AG-V6TEST-NORMAL'`);
  sql(`INSERT INTO dcim_alarm (id, alarm_code, severity, level_name, title, metric, site_id, device_id, alarm_time, status, created_at)
       VALUES (992000000000000001, 'AG-V6TEST-NORMAL', 3, '提示', 'V6TEST 普通级告警', '28/35', 2001, 3001, NOW(), 1, NOW())`);
} catch (e) { console.log('normal alarm insert err', String(e).slice(0, 120)); }
r = await plain('POST', '/mowork/milestone/collect', tokenAdmin);
const collectDetail = r.json?.data;
r = await plain('GET', `/mowork/milestone/list?year=${new Date().getFullYear()}`, tokenAdmin);
mList = r.json?.data || [];
const normalMs = mList.find(m => m.refKey === 'AG-V6TEST-NORMAL');
check('V6-11 普通级告警不进大事记', !normalMs, `found=${JSON.stringify(normalMs)?.slice(0, 120)}`);
// 11b 未到验收的事项（status=1 在办）不进
const openItem = mList.find(m => m.title?.includes('V6TEST'));
check('V6-11b 未验收的在办事项不进大事记', !openItem);

// ================= V6-12 同事件去重 =================
// 再触发一次同一紧急告警的来源（再扫一次 collect，且把 11001 再「触发」一遍）→ 仍只 1 条
const beforeDedup = mList.filter(m => m.refKey === 'AG-20261208-0911').length;
r = await plain('POST', '/mowork/milestone/collect', tokenAdmin);
r = await plain('GET', `/mowork/milestone/list?year=${new Date().getFullYear()}`, tokenAdmin);
mList = r.json?.data || [];
const afterDedup = mList.filter(m => m.refKey === 'AG-20261208-0911').length;
check('V6-12 同事件去重（唯一索引生效仍 1 条）', beforeDedup === 1 && afterDedup === 1, `before=${beforeDedup} after=${afterDedup}`);

// ================= V6-13 手动添加 =================
r = await plain('POST', '/mowork/milestone', tokenAdmin, {
  eventDate: '2026-12-15', type: 'policy', level: 'important',
  title: `V6TEST 手动添加大事 ${Date.now()}`, content: '手动记录内容'
});
const manualId = r.json?.data;
check('V6-13a 手动添加成功', r.json?.code === 200 && !!manualId, `code=${r.json?.code} data=${JSON.stringify(r.json?.data)}`);
// 13b 手动条目可编辑
r = await plain('PUT', '/mowork/milestone', tokenAdmin, {
  id: manualId, eventDate: '2026-12-16', type: 'policy', level: 'major',
  title: `V6TEST 手动添加大事（已改）`, content: '已修改内容'
});
check('V6-13b 手动条目可编辑', r.json?.code === 200, `code=${r.json?.code}`);
r = await plain('GET', `/mowork/milestone/list?year=2026`, tokenAdmin);
mList = r.json?.data || [];
const manualBack = mList.find(m => String(m.id) === String(manualId));
check('V6-13c 编辑生效（标题/级别更新）', manualBack?.title?.includes('已改') && manualBack?.level === 'major',
  JSON.stringify(manualBack)?.slice(0, 160));
// 13d auto 条目只读（改被拒）
const autoMs = mList.find(m => m.source === 'auto');
check('V6-13d 找一条 auto 条目', !!autoMs, autoMs?.id);
if (autoMs) {
  r = await plain('PUT', '/mowork/milestone', tokenAdmin, { id: autoMs.id, eventDate: '2026-12-01', type: 'milestone', level: 'major', title: '被篡改', content: 'x' });
  check('V6-13e auto 条目修改被拒（403）', r.json?.code === 403, `code=${r.json?.code} msg=${r.json?.msg}`);
  r = await plain('DELETE', `/mowork/milestone/${autoMs.id}`, tokenAdmin);
  check('V6-13f auto 条目删除被拒（403）', r.json?.code === 403, `code=${r.json?.code} msg=${r.json?.msg}`);
}

// ================= V6-14 年度切换与筛选 =================
// 14a 造一条 2025 年大事 → 切 2025 能查到、2026 查不到
r = await plain('POST', '/mowork/milestone', tokenAdmin, {
  eventDate: '2025-06-18', type: 'launch', level: 'major',
  title: `V6TEST 2025 投运大事 ${Date.now()}`, content: '2025 年的'
});
const y2025Id = r.json?.data;
const y2025 = (await plain('GET', '/mowork/milestone/list?year=2025', tokenAdmin)).json?.data || [];
const y2026 = (await plain('GET', '/mowork/milestone/list?year=2026', tokenAdmin)).json?.data || [];
check('V6-14a 年度切换条目同步变', y2025.some(m => String(m.id) === String(y2025Id)) && !y2026.some(m => String(m.id) === String(y2025Id)),
  `2025=${y2025.length} 2026=${y2026.length}`);
// 14b 类型筛选
r = await plain('GET', '/mowork/milestone/list?year=2025&type=launch', tokenAdmin);
check('V6-14b 类型筛选生效', (r.json?.data || []).length >= 1 && (r.json?.data || []).every(m => m.type === 'launch'));
// 14c 级别筛选
r = await plain('GET', '/mowork/milestone/list?year=2026&level=major', tokenAdmin);
const majorList = r.json?.data || [];
check('V6-14c 级别筛选生效', majorList.length >= 1 && majorList.every(m => m.level === 'major'), `count=${majorList.length}`);
// 14d KPI 随年度变
const k2026 = (await plain('GET', '/mowork/milestone/kpi?year=2026', tokenAdmin)).json?.data;
const k2025 = (await plain('GET', '/mowork/milestone/kpi?year=2025', tokenAdmin)).json?.data;
check('V6-14d KPI 随年度同步变', k2026?.total !== k2025?.total || k2026?.autoCount !== k2025?.autoCount,
  `2026=${JSON.stringify(k2026)} 2025=${JSON.stringify(k2025)}`);

// ================= V6-15 年度时间轴 =================
r = await plain('GET', '/mowork/milestone/timeline?year=2026', tokenAdmin);
const tl = r.json?.data || [];
check('V6-15a 时间轴按季度分组（4 组）', r.json?.code === 200 && tl.length === 4 && tl.every(g => g.quarter && Array.isArray(g.items)),
  tl.map(g => `${g.quarter}:${g.count}`).join(' '));
// 15b 重大在前：每组内 major 排在最前
const allQ = tl.flatMap(g => g.items || []);
const majorFirstOk = tl.every(g => {
  const items = g.items || [];
  let seenNonMajor = false;
  for (const it of items) {
    if (it.level === 'major') { if (seenNonMajor) return false; } else { seenNonMajor = true; }
  }
  return true;
});
check('V6-15b 季度内重大在前', majorFirstOk);
// 15c 与列表数据一致
r = await plain('GET', '/mowork/milestone/list?year=2026', tokenAdmin);
const listIdx = r.json?.data || [];
check('V6-15c 时间轴与列表数据一致', allQ.length === listIdx.length, `timeline=${allQ.length} list=${listIdx.length}`);

// ================= V6-16 类型分布图 =================
r = await plain('GET', '/mowork/milestone/distribution?year=2026', tokenAdmin);
const dist = r.json?.data;
const byType = dist?.byType || {};
const totalByType = Object.values(byType).reduce((a, b) => a + b, 0);
const totalList = listIdx.length;
check('V6-16a 分布图数字与明细统计对得上', dist?.total === totalList && totalByType === totalList, `total=${dist?.total} byType=${totalByType} list=${totalList}`);
// 16b 帕累托累计到 100（或有数据时最后一档=100）
check('V6-16b 年度帕累托累计占比 100%', (dist?.pareto || []).some(p => p.cumPercent === 100) || totalList === 0,
  JSON.stringify(dist?.pareto)?.slice(0, 200));
// 16c 帕累托降序
const pareto = dist?.pareto || [];
check('V6-16c 帕累托按数量降序', pareto.every((p, i) => i === 0 || p.count <= pareto[i - 1].count));

// ================= V6-17 全平台可见 + 权限 =================
// 17a 成员(test1)可读
r = await plain('GET', '/mowork/milestone/list?year=2026', tokenMember);
check('V6-17a 成员可读大事记（全平台可见）', r.json?.code === 200, `code=${r.json?.code}`);
// 17b 成员写被拒
r = await plain('POST', '/mowork/milestone', tokenMember, { eventDate: today, type: 'policy', level: 'normal', title: 'V6TEST 越权写入', content: 'x' });
check('V6-17b 成员写入被拒（403）', r.json?.code === 403, `code=${r.json?.code} msg=${r.json?.msg}`);
// 17c 成员改门槛规则被拒
r = await plain('PUT', '/mowork/milestone/rules', tokenMember, { id: '1791000000000000001', condition: '{"field":"alarm_lv","op":"=","value":"提示"}' });
check('V6-17c 成员改门槛规则被拒（403）', r.json?.code === 403, `code=${r.json?.code}`);

// ================= V6-18 门槛可配置 =================
// 18a 读规则
r = await plain('GET', '/mowork/milestone/rules', tokenAdmin);
const rules = r.json?.data || [];
check('V6-18a 门槛规则可读（3 条）', r.json?.code === 200 && rules.length >= 3, `count=${rules.length}`);
// 18b 把 alarm 规则 threshold 从「紧急」改成「重要」→ 重新 collect → 重要级告警进大事记（新规则生效，不改代码）
let alarmRule = rules.find(x => x.type === 'alarm');
check('V6-18b 找到 alarm 门槛规则', !!alarmRule, alarmRule?.condition);
if (alarmRule) {
  r = await plain('PUT', '/mowork/milestone/rules', tokenAdmin, { id: alarmRule.id, condition: '{"field":"alarm_lv","op":"=","value":"重要"}' });
  check('V6-18c 改门槛条件成功', r.json?.code === 200, `code=${r.json?.code}`);
  await plain('POST', '/mowork/milestone/collect', tokenAdmin);
  r = await plain('GET', '/mowork/milestone/list?year=2026', tokenAdmin);
  mList = r.json?.data || [];
  const importantMs = mList.find(m => m.refKey === 'AG-20261208-1008' || m.refKey === 'AG-20261208-1035');
  check('V6-18d 新规则生效（重要级告警被收录）', !!importantMs, `found=${importantMs?.refKey}`);
  // 18e 还原规则（恢复「紧急」），避免影响后续与回归
  r = await plain('PUT', '/mowork/milestone/rules', tokenAdmin, { id: alarmRule.id, condition: '{"field":"alarm_lv","op":"=","value":"紧急"}' });
  check('V6-18e 还原门槛条件', r.json?.code === 200);
}

// ================= 清理本脚本造的 V6TEST 数据 =================
try { sql("DELETE FROM work_item WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM report_summary WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM broadcast WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM milestone WHERE title LIKE 'V6TEST%'"); } catch {}
try { sql("DELETE FROM dcim_alarm WHERE alarm_code = 'AG-V6TEST-NORMAL'"); } catch {}
try { sql("UPDATE project_phase SET actual_end = NULL WHERE id = 5004"); } catch {}
try { sql("DELETE FROM milestone WHERE source='auto' AND (ref_key IN ('6004','P4001') OR project_id = 4001 OR ref_key LIKE 'AG-%')"); } catch {}

summary('Phase 6 接口验收');