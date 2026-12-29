// Phase 9 §13「数据与设置」验收（P13-1 ~ P13-7）
// 用法：MOWORK_DB_PASS='<dbPassword>' node verify_phase9_settings.mjs
// 口径：
//   P13-1 备份到本机（导出完整 JSON，22 张表，apiKey 脱敏）
//   P13-2 从备份恢复（dryRun 不写库 + 真恢复往返：库数据与导出前逐表行数一致）
//   P13-3 导出/导入 CSV（8 模块、往返）
//   P13-4 自动备份（配置读写 + 立即备份 + 历史 + 历史恢复 + 删除）
//   P13-6 提醒方式（读/写/持久化/恢复默认）
//   P13-7 清空（清空后各业务表 0 行，再恢复备份还原；二次确认由前端完成，接口侧只接受 manage 权限）
//   P13-5 天气 / P13-8 集成日志：已在 Phase 4 / Phase 6 验收，本脚本抽检可达
import { plain, sql, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');
const TTEST = await loginAs('test');   // 管理员（test1）
const TTEST1 = await loginAs('test1'); // 成员（test2，只读）
check('登录 admin/test/test1 成功', !!(TADMIN && TTEST && TTEST1));

const memberId = (u) => sql(`SELECT m.id FROM member m JOIN sys_user s ON s.user_id=m.sys_user_id WHERE s.user_name='${u}'`)[0] || '';
const MID_ADMIN = memberId('admin');

const countAll = (t) => Number(sql(`SELECT COUNT(*) FROM \`${t}\``)[0] || 0);
const TABLES = ['member', 'site', 'device', 'project', 'project_phase', 'work_item', 'work_item_assignee', 'record',
  'meeting', 'meeting_attendee', 'dcim_alarm', 'dict_unit', 'dept', 'log_entry', 'log_summary', 'llm_config',
  'milestone', 'milestone_rule', 'report_summary', 'broadcast', 'workspace_pref', 'integration_log'];
const before = {};
for (const t of TABLES) before[t] = countAll(t);
// 护栏：库为空时不跑（P13-7 清空 + 恢复会以空备份为基线，跑完只剩空库）
if (before.work_item === 0) {
  console.error('基线数据为空（work_item=0）。请先执行 V8__seed_demo.sql 恢复业务种子，再运行本脚本。');
  process.exit(2);
}

// =====================================================================
// P13-1 备份到本机
// =====================================================================
console.log('\n===== P13-1 备份到本机 =====');
let r = await plain('GET', '/mowork/settings/backup/export', TADMIN);
let backup = r.json?.data;
check('P13-1a 导出备份接口 200 且返回 JSON 对象', r.status === 200 && r.json?.code === 200 && !!backup, `status=${r.status}`);
check('P13-1b meta.version=1.0 / app=mowork / tables=22 张',
  backup?.meta?.version === '1.0' && backup?.meta?.app === 'mowork' && Array.isArray(backup?.meta?.tables) && backup.meta.tables.length === 22,
  `tables=${backup?.meta?.tables?.length}`);
check('P13-1c tables 含 22 张表且行数与库一致（且基线非空）',
  TABLES.every(t => Array.isArray(backup?.tables?.[t]) && backup.tables[t].length === before[t]),
  TABLES.map(t => `${t}:${backup?.tables?.[t]?.length}/${before[t]}`).join(' '));
check('P13-1d totalRows 等于各表行数之和',
  backup?.totalRows === TABLES.reduce((a, t) => a + before[t], 0), `totalRows=${backup?.totalRows}`);
const llmKeys = (backup?.tables?.llm_config || []).map(x => x.apiKey);
check('P13-1e llm_config apiKey 脱敏（__REDACTED__，无明文）',
  llmKeys.every(k => k == null || k === '__REDACTED__'), JSON.stringify(llmKeys));
const dbApiKey = sql(`SELECT COALESCE(api_key,'') FROM llm_config LIMIT 1`)[0] ?? '';
check('P13-1f 备份文本不含真实 apiKey 明文', dbApiKey === '' || !JSON.stringify(backup).includes(dbApiKey), dbApiKey ? '有值且未泄漏' : '库中无 apiKey');
// 只读账号（test1/test2 角色）可导出？
r = await plain('GET', '/mowork/settings/backup/export', TTEST1);
check('P13-1g 只读成员（test1，test2 角色）可调用导出备份（view 权限）', r.status === 200 && r.json?.code === 200, `status=${r.status} code=${r.json?.code}`);

// =====================================================================
// P13-2 从备份恢复（dryRun + 真恢复往返）
// =====================================================================
console.log('\n===== P13-2 从备份恢复 =====');
const backupText = JSON.stringify(backup);
r = await plain('POST', '/mowork/settings/backup/restore', TADMIN, { json: backupText, dryRun: true });
check('P13-2a dryRun 恢复 200 且 dryRun=true 并逐表计数',
  r.json?.code === 200 && r.json?.data?.dryRun === true && r.json?.data?.tables?.work_item === before.work_item,
  `work_item=${r.json?.data?.tables?.work_item}`);
const afterDry = { work_item: countAll('work_item'), record: countAll('record'), log_entry: countAll('log_entry') };
check('P13-2b dryRun 不写库（行数不变）',
  afterDry.work_item === before.work_item && afterDry.record === before.record && afterDry.log_entry === before.log_entry,
  JSON.stringify(afterDry));
r = await plain('POST', '/mowork/settings/backup/restore', TADMIN, { json: 'not-json', dryRun: true });
check('P13-2c 非法 JSON 被拒（code=500 且 msg 可读，不 500 崩溃栈）',
  r.json?.code === 500 && /JSON/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 40)}`);
r = await plain('POST', '/mowork/settings/backup/restore', TADMIN, { json: '{"meta":{}}', dryRun: true });
check('P13-2d 缺 tables 字段被拒', r.json?.code === 500 && /tables/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 40)}`);

// 真恢复：用刚导出的备份覆盖（事务内 TRUNCATE + 回灌）
r = await plain('POST', '/mowork/settings/backup/restore', TADMIN, { json: backupText, dryRun: false });
check('P13-2e 真恢复 200 且 dryRun=false', r.json?.code === 200 && r.json?.data?.dryRun === false, `msg=${(r.json?.msg || '').slice(0, 40)}`);
const afterRestore = {};
for (const t of TABLES) afterRestore[t] = countAll(t);
check('P13-2f 恢复后 22 张表行数与导出前一致',
  TABLES.every(t => afterRestore[t] === before[t]),
  TABLES.filter(t => afterRestore[t] !== before[t]).map(t => `${t}:${afterRestore[t]}/${before[t]}`).join(' ') || 'all equal');
const wiTitle = sql(`SELECT title FROM work_item WHERE id=6001`)[0];
check('P13-2g 恢复后种子工单 6001 内容正确', wiTitle === 'A栋3F 精密空调 CRAH-07 回风温度持续偏高', `title=${wiTitle}`);
r = await plain('POST', '/mowork/settings/backup/restore', TTEST1, { json: backupText, dryRun: true });
check('P13-2h 只读成员调真恢复被拒（无 manage 权限，code=403）', r.status === 403 || r.json?.code === 403, `status=${r.status} code=${r.json?.code}`);

// =====================================================================
// P13-3 CSV 导出 / 导入
// =====================================================================
console.log('\n===== P13-3 CSV 导出/导入 =====');
r = await plain('GET', '/mowork/settings/csv/modules', TADMIN);
const mods = r.json?.data || [];
check('P13-3a 模块清单返回 8 个模块', mods.length === 8 && mods.some(m => m.key === 'work_item' && m.label), `n=${mods.length}`);

r = await plain('GET', '/mowork/settings/csv/export?module=work_item', TADMIN);
const csvWork = r.text || '';
const csvLines = csvWork.split('\n').filter(Boolean);
check('P13-3b 导出 work_item CSV 成功（表头 + 数据行，text/csv）',
  r.status === 200 && csvLines[0]?.startsWith('id,code,type,title') && csvLines.length === before.work_item + 1,
  `lines=${csvLines.length} head=${csvLines[0]?.slice(0, 40)}`);
check('P13-3c CSV 导出全部 8 模块均 200 且有表头',
  (await Promise.all(['work_item', 'project', 'milestone', 'meeting', 'log_entry', 'report_summary', 'dict_unit', 'member']
    .map(async m => (await plain('GET', `/mowork/settings/csv/export?module=${m}`, TADMIN)).status === 200))).every(Boolean));
r = await plain('GET', '/mowork/settings/csv/export?module=bad', TADMIN);
check('P13-3d 未知模块被拒', r.json?.code === 500 && /不支持/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 30)}`);

// 往返：改一行导出 CSV 的 title 后导入 → 更新生效 → 再改回去
const lines = csvWork.split('\n');
let edited = false;
const hl = lines[0].split(',');
const ti = hl.indexOf('title');
for (let i = 1; i < lines.length; i++) {
  const cells = lines[i].split(',');
  if (cells[0] === '6001') { cells[ti] = 'P9S-CSV往返校验'; lines[i] = cells.join(','); edited = true; break; }
}
const csvEdited = lines.join('\n');
check('P13-3e 构造待导入 CSV（改 6001 标题）', edited);
r = await plain('POST', '/mowork/settings/csv/import?module=work_item', TADMIN, { csv: csvEdited });
check('P13-3f 导入 CSV 200 且 inserted=10 failed=0',
  r.json?.code === 200 && r.json?.data?.inserted === before.work_item && r.json?.data?.failed === 0,
  JSON.stringify(r.json?.data && { inserted: r.json.data.inserted, failed: r.json.data.failed }));
const t6001 = sql(`SELECT title FROM work_item WHERE id=6001`)[0];
check('P13-3g 导入后 6001 标题已更新为 CSV 中的值', t6001 === 'P9S-CSV往返校验', `title=${t6001}`);
// 改回
const back = csvWork.split('\n').map(l => l.replace('P9S-CSV往返校验', 'A栋3F 精密空调 CRAH-07 回风温度持续偏高')).join('\n');
r = await plain('POST', '/mowork/settings/csv/import?module=work_item', TADMIN, { csv: back });
check('P13-3h 改回原值导入成功', r.json?.code === 200 && sql(`SELECT title FROM work_item WHERE id=6001`)[0] === 'A栋3F 精密空调 CRAH-07 回风温度持续偏高');
r = await plain('POST', '/mowork/settings/csv/import?module=work_item', TADMIN, { csv: '' });
check('P13-3i 空 CSV 被拒', r.json?.code === 500 && /为空/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 20)}`);
const cntAfterCsv = countAll('work_item');
check('P13-3j 往返后 work_item 行数不变（未产生脏数据）', cntAfterCsv === before.work_item, `n=${cntAfterCsv}`);

// =====================================================================
// P13-4 自动备份
// =====================================================================
console.log('\n===== P13-4 自动备份 =====');
r = await plain('GET', '/mowork/settings/autobackup', TADMIN);
check('P13-4a 自动备份配置默认 auto=false / freq=change / keep=20',
  r.json?.code === 200 && r.json?.data?.auto === false && r.json?.data?.freq === 'change' && r.json?.data?.keep === 20,
  JSON.stringify(r.json?.data && { auto: r.json.data.auto, freq: r.json.data.freq, keep: r.json.data.keep }));
r = await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: true, freq: '5', keep: 40 });
check('P13-4b 保存配置 200 且回读一致（auto=true/freq=5/keep=40）',
  r.json?.code === 200 && r.json?.data?.auto === true && r.json?.data?.freq === '5' && r.json?.data?.keep === 40,
  JSON.stringify(r.json?.data && { auto: r.json.data.auto, freq: r.json.data.freq, keep: r.json.data.keep }));
const cfgAuto = sql(`SELECT config_value FROM sys_config WHERE config_key='mowork.backup.auto'`)[0];
const cfgFreq = sql(`SELECT config_value FROM sys_config WHERE config_key='mowork.backup.freq'`)[0];
const cfgKeep = sql(`SELECT config_value FROM sys_config WHERE config_key='mowork.backup.keep'`)[0];
check('P13-4c 配置已落 sys_config（auto=true→1/freq=5/keep=40）',
  String(cfgAuto).toLowerCase() === 'true' && cfgFreq === '5' && cfgKeep === '40', `auto=${cfgAuto} freq=${cfgFreq} keep=${cfgKeep}`);
r = await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: true, freq: '7', keep: 40 });
check('P13-4d 非法频率 7 被拒', r.json?.code === 500 && /频率/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 40)}`);
r = await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: true, freq: '5', keep: 33 });
check('P13-4e 非法保留份数 33 被拒', r.json?.code === 500 && /保留份数/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 40)}`);
// 关掉自动备份，避免测试期间后台定时器另起备份干扰
await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: false, freq: 'change', keep: 20 });

r = await plain('POST', '/mowork/settings/autobackup/run', TADMIN);
const runId = String(r.json?.data?.id || '');
check('P13-4f 立即备份成功并生成备份历史', r.json?.code === 200 && runId !== '' && Number(r.json?.data?.totalRows) === backup.totalRows,
  `id=${runId} totalRows=${r.json?.data?.totalRows}`);
r = await plain('GET', '/mowork/settings/autobackup/list', TADMIN);
const list = r.json?.data || [];
check('P13-4g 备份历史列表含刚生成的备份（kind=manual / itemCount=totalRows）',
  list.some(b => String(b.id) === runId && b.kind === 'manual' && Number(b.itemCount) === backup.totalRows),
  `list=${list.length}`);
const listLite = list.map(b => ({ id: String(b.id), kind: b.kind, itemCount: b.itemCount }));

// 备份历史恢复：先改一条数据，再从历史恢复应把它改回
await plain('POST', '/mowork/settings/csv/import?module=work_item', TADMIN, { csv: back.replace('A栋3F 精密空调 CRAH-07 回风温度持续偏高', 'P9S-恢复前污染') });
const polluted = sql(`SELECT title FROM work_item WHERE id=6001`)[0];
check('P13-4h 构造污染：6001 标题改为「P9S-恢复前污染」', polluted === 'P9S-恢复前污染', `title=${polluted}`);
r = await plain('POST', `/mowork/settings/autobackup/${runId}/restore`, TADMIN);
check('P13-4i 从备份历史恢复 200', r.json?.code === 200 && r.json?.data?.dryRun === false, `msg=${(r.json?.msg || '').slice(0, 40)}`);
const restoredTitle = sql(`SELECT title FROM work_item WHERE id=6001`)[0];
check('P13-4j 恢复后 6001 标题回到备份时值「A栋3F 精密空调 CRAH-07 回风温度持续偏高」', restoredTitle === 'A栋3F 精密空调 CRAH-07 回风温度持续偏高', `title=${restoredTitle}`);

// 删除历史
r = await plain('POST', '/mowork/settings/autobackup/run', TADMIN);
const delId = String(r.json?.data?.id || '');
r = await plain('DELETE', `/mowork/settings/autobackup/${delId}`, TADMIN);
const afterDel = await plain('GET', '/mowork/settings/autobackup/list', TADMIN);
check('P13-4k 删除备份历史成功（列表不再含该 id）',
  r.json?.code === 200 && !(afterDel.json?.data || []).some(b => String(b.id) === delId),
  `delId=${delId} 余=${(afterDel.json?.data || []).length}`);
r = await plain('POST', '/mowork/settings/autobackup/999999999/restore', TADMIN);
check('P13-4l 恢复不存在的备份被拒（msg 含 备份不存在）', r.json?.code === 500 && /备份不存在/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 30)}`);

// P13-4m 自动备份定时触发：开 auto + freq=change → 改动一次数据（造变化）→ 等一次 tick（≤75s）出现 auto 备份
// 注：freq=change 的指纹（9 张表行数）若与上次一致会判定「无改动」不备份，所以必须先造变化
await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: true, freq: 'change', keep: 20 });
const preTickCount = Number(sql(`SELECT COUNT(*) FROM mowork_backup`)[0] || 0);
const preTickList = (await plain('GET', '/mowork/settings/autobackup/list', TADMIN)).json?.data || [];
const preTickIds = new Set(preTickList.map(b => String(b.id)));
// 造变化：log_entry 插一行临时日志（后删）
sql(`INSERT INTO log_entry (id, owner_id, log_date, source, title, content, created_at, updated_at) VALUES (999999001, ${MID_ADMIN}, CURDATE(), 'auto', 'P9S-自动备份触发', 'auto-backup tick 触发用，测完即删', NOW(), NOW())`);
let autoFound = null;
for (let i = 0; i < 16 && !autoFound; i++) {
  await new Promise(res => setTimeout(res, 5000));
  const l = await plain('GET', '/mowork/settings/autobackup/list', TADMIN);
  autoFound = (l.json?.data || []).find(b => b.kind === 'auto' && !preTickIds.has(String(b.id))) || null;
}
sql(`DELETE FROM log_entry WHERE id=999999001`);
check('P13-4m 自动备份定时触发（freq=change 数据变化 → 60s 内生成 auto 备份）',
  !!autoFound, autoFound ? `createdAt=${autoFound.createdAt} itemCount=${autoFound.itemCount}` : '75s 内未出现 auto 备份');
await plain('PUT', '/mowork/settings/autobackup', TADMIN, { auto: false, freq: 'change', keep: 20 });
const autoLeft = (await plain('GET', '/mowork/settings/autobackup/list', TADMIN)).json?.data || [];
for (const b of autoLeft) { await plain('DELETE', `/mowork/settings/autobackup/${b.id}`, TADMIN); }
void preTickCount;

// =====================================================================
// P13-6 提醒方式
// =====================================================================
console.log('\n===== P13-6 提醒方式 =====');
r = await plain('GET', '/mowork/settings/notify', TADMIN);
check('P13-6a 提醒方式默认全开（popup/sound/system=true）',
  r.json?.code === 200 && r.json?.data?.popup === true && r.json?.data?.sound === true && r.json?.data?.system === true,
  JSON.stringify(r.json?.data));
r = await plain('PUT', '/mowork/settings/notify', TADMIN, { popup: false, sound: true, system: false });
check('P13-6b 保存提醒方式（popup=false/sound=true/system=false）',
  r.json?.code === 200 && r.json?.data?.popup === false && r.json?.data?.sound === true && r.json?.data?.system === false,
  JSON.stringify(r.json?.data));
const wp = sql(`SELECT notify_popup, notify_sound, notify_system FROM workspace_pref WHERE owner_id=${MID_ADMIN} LIMIT 1`)[0] || '';
check('P13-6c 已持久化到 workspace_pref（0/1/0）', wp === '0\t1\t0', `row=${JSON.stringify(wp)}`);
r = await plain('GET', '/mowork/settings/notify', TADMIN);
check('P13-6d 回读一致', r.json?.data?.popup === false && r.json?.data?.sound === true && r.json?.data?.system === false);
r = await plain('PUT', '/mowork/settings/notify', TADMIN, { popup: true, sound: true, system: true });
check('P13-6e 恢复默认（全开）成功', r.json?.code === 200 && r.json?.data?.popup === true && r.json?.data?.sound === true && r.json?.data?.system === true);

// =====================================================================
// P13-7 清空（破坏性：先备份 → 清空 → 恢复备份 → 校验还原）
// =====================================================================
console.log('\n===== P13-7 清空 / 清除示例 =====');
const preClear = await plain('GET', '/mowork/settings/backup/export', TADMIN);
const preClearText = JSON.stringify(preClear.json?.data || {});
r = await plain('POST', '/mowork/settings/clear?type=bad', TADMIN);
check('P13-7a 非法 type 被拒（只支持 clear/restore-seed）', r.json?.code === 500 && /只支持/.test(r.json?.msg || ''), `msg=${(r.json?.msg || '').slice(0, 30)}`);
r = await plain('POST', '/mowork/settings/clear?type=restore-seed', TADMIN);
check('P13-7b restore-seed 返回说明提示（引导执行 V8 seed 幂等脚本）',
  r.json?.code === 200 && /seed/i.test(JSON.stringify(r.json?.data || '')), `note=${(r.json?.data?.note || '').slice(0, 26)}`);

r = await plain('POST', '/mowork/settings/clear?type=clear', TADMIN);
check('P13-7c 清空接口 200', r.json?.code === 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);
const cleared = {
  work_item: countAll('work_item'), record: countAll('record'), meeting: countAll('meeting'), dcim_alarm: countAll('dcim_alarm'),
  log_entry: countAll('log_entry'), milestone: countAll('milestone'), report_summary: countAll('report_summary'),
  broadcast: countAll('broadcast'), integration_log: countAll('integration_log'), mowork_backup: countAll('mowork_backup'),
  member: countAll('member'), dict_unit: countAll('dict_unit'), sys_config: Number(sql(`SELECT COUNT(*) FROM sys_config`)[0]),
};
check('P13-7d 清空后 10 张业务表 0 行（record/work_item/meeting/dcim_alarm/log_entry/milestone/report_summary/broadcast/integration_log/mowork_backup）',
  cleared.work_item === 0 && cleared.record === 0 && cleared.meeting === 0 && cleared.dcim_alarm === 0 && cleared.log_entry === 0 &&
  cleared.milestone === 0 && cleared.report_summary === 0 && cleared.broadcast === 0 && cleared.integration_log === 0 && cleared.mowork_backup === 0,
  JSON.stringify(cleared));
check('P13-7e 清空后设置项保留（member / dict_unit / sys_config 仍在）',
  cleared.member === before.member && cleared.dict_unit === before.dict_unit && cleared.sys_config > 0,
  `member=${cleared.member} dict_unit=${cleared.dict_unit} sys_config=${cleared.sys_config}`);

// 还原：用清空前的备份恢复
r = await plain('POST', '/mowork/settings/backup/restore', TADMIN, { json: preClearText, dryRun: false });
check('P13-7f 用清空前备份恢复 200', r.json?.code === 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);
const afterClearRestore = {};
for (const t of TABLES) afterClearRestore[t] = countAll(t);
check('P13-7g 恢复后 22 张表行数与清空前一致',
  TABLES.every(t => afterClearRestore[t] === before[t]),
  TABLES.filter(t => afterClearRestore[t] !== before[t]).map(t => `${t}:${afterClearRestore[t]}/${before[t]}`).join(' ') || 'all equal');
check('P13-7h 恢复后种子工单 6001 标题正确', sql(`SELECT title FROM work_item WHERE id=6001`)[0] === 'A栋3F 精密空调 CRAH-07 回风温度持续偏高');

// 只读账号清空被拒
r = await plain('POST', '/mowork/settings/clear?type=clear', TTEST1);
check('P13-7i 只读成员调清空被拒（无 manage 权限，code=403）', r.status === 403 || r.json?.code === 403, `status=${r.status} code=${r.json?.code}`);

// =====================================================================
// P13-5 / P13-8 抽检（完整验收在 Phase 4 / Phase 6）
// =====================================================================
console.log('\n===== P13-5 天气 / P13-8 集成日志 抽检 =====');
r = await plain('GET', '/mowork/weather/current', TADMIN);
check('P13-5 天气接口可达（200）', r.status === 200 && r.json?.code === 200, `code=${r.json?.code}`);
r = await plain('GET', '/mowork/integration/stats', TADMIN);
check('P13-8 集成统计接口可达（200）', r.status === 200 && r.json?.code === 200, `code=${r.json?.code}`);

// 收尾：清掉本轮测试形成的多余备份历史（保留第一份 runId 之外的不留痕迹 → 全部删掉）
const finalList = (await plain('GET', '/mowork/settings/autobackup/list', TADMIN)).json?.data || [];
for (const b of finalList) {
  await plain('DELETE', `/mowork/settings/autobackup/${b.id}`, TADMIN);
}
const leftBackups = Number(sql(`SELECT COUNT(*) FROM mowork_backup`)[0]);
check('收尾：测试产生的备份历史已清理（mowork_backup=0）', leftBackups === 0, `left=${leftBackups}`);
// 收尾：确认自动备份开关已被恢复为关闭、配置回默认
const cfgAfter = await plain('GET', '/mowork/settings/autobackup', TADMIN);
check('收尾：自动备份配置回到默认（auto=false/freq=change/keep=20）',
  cfgAfter.json?.data?.auto === false && cfgAfter.json?.data?.freq === 'change' && cfgAfter.json?.data?.keep === 20,
  JSON.stringify(cfgAfter.json?.data && { auto: cfgAfter.json.data.auto, freq: cfgAfter.json.data.freq, keep: cfgAfter.json.data.keep }));

summary('Phase9 §13 数据与设置');