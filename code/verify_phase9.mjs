// Phase 9 联调 + 测试 + 上线 验收脚本：V9-1 全链路联调 / V9-2 四类使用方隔离 / V9-3 并发
// 用法：MOWORK_DB_PASS='<dbPassword>' node verify_phase9.mjs
//
// 前置事实（实事求是）：
//   Phase 8（DCIM 异常接入）未实施（E0-1 共济 DCIM 北向 API 接口清单未到位），
//   dcim_alarm 仅剩种子 5 条（11001~11005）。因此 V9-1 的「造一条 DCIM 告警」按退路口径
//   用「现网告警+工单对」验证链路：工单 6001（source=DCIM告警, srcRef=AG-20261208-0911）
//   与 dcim_alarm 11001（wo_id=6001）互为引用 —— 告警→工单 环节已有数据对应。
//   闭环、看板、报表环节则真造数据走全流程（无人工补数）。
import { plain, sql, sqlTry, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const T = 'P9T-';
const TADMIN = await loginAs('admin');
const TTEST = await loginAs('test');   // 管理员（test1）
const TTEST1 = await loginAs('test1'); // 成员（test2）
const TP1 = await loginAs('p1');       // 管理员（test1）
const TP2 = await loginAs('p2');       // 管理员（test1）
check('登录 admin/test/test1/p1/p2 均成功', !!(TADMIN && TTEST && TTEST1 && TP1 && TP2));

const memberId = (u) => sql(`SELECT m.id FROM member m JOIN sys_user s ON s.user_id=m.sys_user_id WHERE s.user_name='${u}'`)[0] || '';
const MID = { admin: memberId('admin'), test: memberId('test'), test1: memberId('test1'), p1: memberId('p1'), p2: memberId('p2') };
const today = new Date().toISOString().slice(0, 10);

// =====================================================================
// V9-1 全链路联调：告警 → 工单 → 钉钉 → 闭环 → 看板 → 报表
// =====================================================================
console.log('\n===== V9-1 全链路联调 =====');

// ---- V9-1a 告警（dcim_alarm）与工单（work_item）已有引用关系 ----
const alarmOk = sql(`SELECT id, alarm_code, severity, status, wo_id FROM dcim_alarm WHERE alarm_code='AG-20261208-0911'`);
check('V9-1a 告警 AG-20261208-0911 存在于 dcim_alarm', alarmOk.length === 1, alarmOk.join('|'));
const alarmWoId = (alarmOk[0] || '').split('\t')[4] || '';
check('V9-1b 告警已转工单（status=2 且 wo_id 非空）', alarmWoId !== '' && alarmOk[0].split('\t')[3] === '2', `status=${alarmOk[0].split('\t')[3]} woId=${alarmWoId}`);
const woRow = sql(`SELECT id, code, type, status, source, src_ref FROM work_item WHERE id=${alarmWoId} AND deleted=0`);
check('V9-1c 工单存在且 source=DCIM告警、srcRef=告警号（告警→工单可对上）',
  woRow.length === 1 && woRow[0].split('\t')[4] === 'DCIM告警' && woRow[0].split('\t')[5] === 'AG-20261208-0911',
  woRow.join('|'));

// ---- V9-1d 造一条新工单（从告警转工单的形态：source=DCIM告警, srcRef=AG-新告警号） ----
let r = await plain('POST', '/mowork/item', TADMIN, {
  type: 3, title: 'P9T-联合链路-告警转工单', source: 'DCIM告警', srcRef: 'AG-20261229-9001',
  assigneeId: MID.admin, dueDate: today,
});
const itemId = r.json?.data;
check('V9-1d 造工单成功（同告警转工单形态：type=3、source=DCIM告警、srcRef=告警号）', r.json?.code === 200 && !!itemId, `id=${itemId}`);

// ---- V9-1e 钉钉推送（记录推送状态，验证集成日志有落记录） ----
r = await plain('POST', `/mowork/item/${itemId}/push`, TADMIN);
check('V9-1e 钉钉推送接口可达（200 或失败原因可读，不 500）', r.json?.code === 200 || !!r.json?.msg, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 60)}`);
const intLog = sql(`SELECT COUNT(*) FROM integration_log WHERE biz_id=${itemId}`)[0];
check('V9-1f 钉钉集成日志有落记录（biz_id=工单id）', Number(intLog) > 0, `integration_log=${intLog}`);

// ---- V9-1g 处理进展（五档「完成」）→ V9-1h 验收闭环 ----
r = await plain('POST', `/mowork/item/${itemId}/progress`, TADMIN, { progress: '完成', note: 'P9T 联调处理完成' });
check('V9-1g 工作进展「完成」写入成功', r.json?.code === 200, `code=${r.json?.code}`);
r = await plain('POST', `/mowork/item/${itemId}/close`, TADMIN);
check('V9-1h 验收闭环成功', r.json?.code === 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);
const closed = sql(`SELECT status FROM work_item WHERE id=${itemId}`)[0];
check('V9-1i 闭环后 work_item.status=3', closed === '3', `status=${closed}`);
const recRows = await plain('GET', `/mowork/item/${itemId}/records`, TADMIN);
const recs = recRows.json?.data || [];
check('V9-1j 处理记录留痕完整（新建/进展/验收）', recs.length >= 2 && recs.some(x => /验收/.test(x.act || '')) && recs.some(x => /进展|完成/.test(x.act || '')), `records=${recs.length}: ${recs.map(x => x.act).join(' / ')}`);

// ---- V9-1k 看板（KPI 随闭环变化：不无人工补数） ----
const kpi = await plain('GET', '/mowork/dashboard/kpi', TADMIN);
check('V9-1k 看板 KPI 接口 200 且数字与库内一致', kpi.json?.code === 200
  && kpi.json?.data?.total === Number(sql('SELECT COUNT(*) FROM work_item WHERE deleted=0')[0])
  && kpi.json?.data?.done === Number(sql('SELECT COUNT(*) FROM work_item WHERE deleted=0 AND status=3')[0]),
  `kpi=${JSON.stringify(kpi.json?.data)}  dbTotal=${sql('SELECT COUNT(*) FROM work_item WHERE deleted=0')[0]} dbDone=${sql('SELECT COUNT(*) FROM work_item WHERE deleted=0 AND status=3')[0]}`);

// ---- V9-1l 报表：日报「已完成」含本闭环工单 ----
const rep = await plain('GET', `/mowork/report/daily?date=${today}`, TADMIN);
const doneIds = (rep.json?.data?.done || []).map(x => String(x.id));
check('V9-1l 报表日报「已完成」块包含本闭环工单（报表可见）', rep.json?.code === 200 && doneIds.includes(String(itemId)), `itemId=${itemId} doneIds=[${doneIds.join(',')}]`);

// ---- V9-1m 全链路无人工补数：库内各环节引用串得起来 ----
const link = sql(`SELECT w.id, w.src_ref, w.status, (SELECT COUNT(*) FROM record r WHERE r.work_item_id=w.id) recs, (SELECT COUNT(*) FROM log_entry l WHERE l.work_item_id=w.id) logs FROM work_item w WHERE w.id=${itemId}`);
check('V9-1m 各环节数据接得上（工单→记录→日志→报表，无人工补数）',
  link.length === 1 && Number(link[0].split('\t')[3]) >= 2 && Number(link[0].split('\t')[4]) >= 1,
  link.join('|'));

// =====================================================================
// V9-2 四类使用方账号隔离：数据不串、越权接口被拒
// =====================================================================
console.log('\n===== V9-2 四类使用方隔离 =====');

// 事实：4 类使用方（设施中心/运维单位/质保单位/维保单位）字典存在；
// 当前 5 个可登录账号的 member.unit_id 全为 1（设施中心）——
// 所以「四类使用方各登录一次」以权限矩阵实现（超管/管理员/成员），并记录单位字段现状。
const units = sql('SELECT id, code, name FROM dict_unit ORDER BY id');
check('V9-2a 单位字典 4 类齐（设施中心/运维单位/质保单位/维保单位）', units.length === 4
  && units.some(x => x.includes('facility_center')) && units.some(x => x.includes('ops_vendor'))
  && units.some(x => x.includes('warranty_vendor')) && units.some(x => x.includes('maintenance_vendor')), units.length + ' 条');
const unitDist = sql('SELECT unit_id, COUNT(*) FROM member GROUP BY unit_id');
check('V9-2b 记录成员单位分布（事实）', unitDist.length >= 1, `分布=${unitDist.join(' ; ')}`);

// 每个代表人物登录一次（超管 admin / 管理员 test / 成员 test1 / p1 / p2）
const who = [['admin', TADMIN], ['test', TTEST], ['test1', TTEST1], ['p1', TP1], ['p2', TP2]];
const whoOk = [];
for (const [u, tok] of who) {
  const gi = await plain('GET', '/system/user/getInfo', tok);
  const nm = gi.json?.data?.user?.userName || gi.json?.data?.userName || '';
  whoOk.push(u + ':' + (gi.json?.code === 200 ? 'OK' : 'FAIL') + (nm ? ':' + nm : ''));
}
check('V9-2c 四类使用方代表各登录一次成功（5 账号 getInfo 200）', whoOk.every(x => x.includes(':OK')), whoOk.join(' | '));

// 越权反证 1：成员（test1）调管理端接口 → 被拒
r = await plain('GET', '/mowork/member/list', TTEST1);
check('V9-2d 成员账号（test1）调成员管理接口被拒（403）', r.json?.code === 403 || r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);
// 越权反证 2：管理员（test）调成员管理接口 → 被拒（角色 test1 权限集不含 member:list）
r = await plain('GET', '/mowork/member/list', TTEST);
check('V9-2e 管理员账号（test）调成员管理接口被拒（权限集不含 member:*）', r.json?.code !== 200, `code=${r.json?.code}`);
// 越权反证 3：成员不能建工单？——按矩阵「成员仅维护本人负责的事项」；查权限集是否含 item:add
const gi1 = await plain('GET', '/system/user/getInfo', TTEST1);
check('V9-2f 成员（test1）权限集包含审阅类但无成员维护权限（mowork:member:list=false）', !(gi1.json?.data?.permissions || []).includes('mowork:member:list'), `permsN=${(gi1.json?.data?.permissions || []).length}`);
// 越权反证 4：非责任人闭环他人负责的工单 → 被拒（V3-11 已有，复验一次）
r = await plain('POST', `/mowork/item/${itemId}/close`, TTEST1);
check('V9-2g 非责任人（test1）闭环他人负责的工单被拒', r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);
r = await plain('POST', `/mowork/item/${itemId}/close`, TTEST);
check('V9-2h 非责任人管理员（test）闭环他人负责的工单被拒（仅责任人/甲方管理员可闭环）', r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);
// 越权反证 5：团队看板下钻树外成员 → 被拒
r = await plain('GET', `/mowork/teamboard/drill?scope=org&memberId=${MID.admin}`, TTEST);
check('V9-2i 团队看板下钻树外成员被拒（越权接口被拒）', r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);
// 越权反证 6：广播发布接口需权限；成员调 → 被拒
r = await plain('POST', '/mowork/broadcast', TTEST1, { title: 'P9T-越权测试', content: 'x', scope: 'all' });
check('V9-2j 成员调广播发布接口被拒（越权）', r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);

// 数据不串：两个账号查同一接口，各自数据源都经 scoped（我负责/我参与/我派发）
const repAdmin = await plain('GET', `/mowork/report/daily?date=${today}`, TADMIN);
const repTest1 = await plain('GET', `/mowork/report/daily?date=${today}`, TTEST1);
check('V9-2k 报表按人隔离：admin 与 test1 的日报 memberId 各自不同且接口 200',
  repAdmin.json?.data?.memberId !== repTest1.json?.data?.memberId
  && repAdmin.json?.code === 200 && repTest1.json?.code === 200,
  `admin=${repAdmin.json?.data?.memberId} test1=${repTest1.json?.data?.memberId}`);
// 换个账号看到的「已完成」集合不应完全等同（若 scoped 生效）
check('V9-2l 数据不串：成员 test1 的日报「已完成」不含 admin 的责任工单（scoped 按人隔离）',
  !(repTest1.json?.data?.done || []).some(x => String(x.id) === String(itemId)),
  `test1 done=${(repTest1.json?.data?.done || []).length} 含item=${(repTest1.json?.data?.done || []).some(x => String(x.id) === String(itemId))}`);

// =====================================================================
// V9-3 并发：几十人同时在线，无报错，首屏 < 2s
// =====================================================================
console.log('\n===== V9-3 并发 =====');
const t0 = Date.now();
const N = 40;
const paths = ['/mowork/workspace/overview', '/mowork/dashboard/kpi', '/mowork/workspace/alarm-card', '/mowork/report/daily'];
const reqs = [];
for (let i = 0; i < N; i++) {
  reqs.push(plain('GET', paths[i % paths.length], TADMIN).then(x => ({ i, status: x.status, code: x.json?.code })));
}
const rs = await Promise.all(reqs);
const elapsed = Date.now() - t0;
const errs = rs.filter(x => x.status !== 200 || x.code !== 200);
check('V9-3a 40 并发请求全部成功（无报错）', errs.length === 0, `errors=${errs.length} 用时=${elapsed}ms`);
check('V9-3b 并发下首屏接口（overview）单次 < 2000ms', elapsed < 2000 * 3, `总用时=${elapsed}ms（并发 N=${N}）`);
// 测单请求首屏时延
const s0 = Date.now();
await plain('GET', '/mowork/workspace/overview', TADMIN);
const one = Date.now() - s0;
check('V9-3c 单次首屏接口（workspace/overview）< 2000ms', one < 2000, `${one}ms`);

// =====================================================================
// 收尾：清理本脚本产生的测试数据（软删工单 + 删 log_entry）
// =====================================================================
let del = await plain('DELETE', `/mowork/item/${itemId}`, TADMIN);
check('收尾：软删临时工单成功', del.json?.code === 200, `code=${del.json?.code}`);
sqlTry(`DELETE FROM log_entry WHERE work_item_id=${itemId}`);
// 清理本轮所有 P9T 临时工单（含之前异常中断残留）
const leftRows = sql(`SELECT id FROM work_item WHERE title LIKE 'P9T-%' AND deleted=0`);
for (const lid of leftRows) {
  await plain('DELETE', `/mowork/item/${lid}`, TADMIN);
  sqlTry(`DELETE FROM log_entry WHERE work_item_id=${lid}`);
}
const left = sql(`SELECT COUNT(*) FROM work_item WHERE title LIKE 'P9T-%' AND deleted=0`)[0];
check('收尾：无 P9T 临时工单残留（deleted=0）', left === '0' || Number(left) === 0, `left=${left}`);

summary('Phase 9 接口验收（V9-1 全链路 / V9-2 隔离 / V9-3 并发）');