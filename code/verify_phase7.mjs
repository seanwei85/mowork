// Phase 7 工作台 DCIM 告警卡 · 占位接入 接口验收：V7-1 / V7-2 / V7-3
// 用法：MOWORK_DB_PASS='<dbPassword>' node verify_phase7.mjs
// 口径：已接入 = sys_config mowork.dcim.enabled=true 且 dcim_alarm 有数据；
//       未接入 → connected=false + hint「DCIM 未接入」，页面显示占位（V7-1）
import { plain, sql, sqlTry, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const tokenAdmin = await loginAs('admin');
check('登录 admin', !!tokenAdmin);

const CFG_KEY = 'mowork.dcim.enabled';
function configValue() {
  return (sql(`SELECT config_value FROM sys_config WHERE config_key='${CFG_KEY}'`)[0] || '').trim();
}

// 确保起点：开关 false（Phase 7 默认未接入）
await plain('PUT', '/system/config/updateByKey', tokenAdmin, { configKey: CFG_KEY, configValue: 'false' });
check('准备：DCIM 接入开关置 false', configValue() === 'false', configValue());

// ================= V7-1 占位卡片可见 =================
let r = await plain('GET', '/mowork/workspace/alarm-card', tokenAdmin);
let card = r.json?.data || {};
check('V7-1a 告警卡接口 200 不报错', r.json?.code === 200, `code=${r.json?.code}`);
check('V7-1b 未接入时 connected=false', card.connected === false, `connected=${card.connected}`);
check('V7-1c 占位提示文案「DCIM 未接入」', typeof card.hint === 'string' && card.hint.includes('DCIM 未接入'), String(card.hint));
check('V7-1d 占位时仍返回 200 且字段完整（不空白）',
  ['openCount', 'totalCount', 'urgentCount', 'highestLevel', 'highestLevelName', 'items'].every(k => k in card),
  Object.keys(card).join(','));
check('V7-1e 工作台总览也带 alarmCard 占位', await (async () => {
  const o = await plain('GET', '/mowork/workspace/overview', tokenAdmin);
  const c = o.json?.data?.alarmCard || {};
  return o.json?.code === 200 && c.connected === false;
})());

// ================= V7-3 口径对齐（条数=未闭环 / 级别=最高级别） =================
// 把开关置 true 走真实数据口径（seed 5 条告警：11001/11002 紧急 status=2、11003 重要 status=2、11004 重要 status=1、11005 提示 status=1）
await plain('PUT', '/system/config/updateByKey', tokenAdmin, { configKey: CFG_KEY, configValue: 'true' });
check('准备：DCIM 接入开关置 true', configValue() === 'true', configValue());
r = await plain('GET', '/mowork/workspace/alarm-card', tokenAdmin);
card = r.json?.data || {};
check('V7-3a 开关 true 且有数据 → connected=true', card.connected === true && card.hint === null, `connected=${card.connected} hint=${card.hint}`);
// 从库直算口径，与接口比对
const openRows = sql(`SELECT id, severity, status FROM dcim_alarm WHERE status IS NULL OR status <> 4`);
const expectOpen = openRows.length;
const expectMinSev = Math.min(...openRows.map(x => Number((x.split('\t')[1]) || 9)));
const expectSevName = expectMinSev === 1 ? '紧急' : expectMinSev === 2 ? '重要' : '提示';
const expectUrgent = openRows.filter(x => Number(x.split('\t')[1]) === 1).length;
check('V7-3b openCount = 未闭环条数（status!=4）', card.openCount === expectOpen, `api=${card.openCount} db=${expectOpen}`);
check('V7-3c highestLevel = 未闭环中最高级别（severity 最小）', card.highestLevel === expectMinSev, `api=${card.highestLevel} db=${expectMinSev}`);
check('V7-3d highestLevelName = 级别中文名', card.highestLevelName === expectSevName, `api=${card.highestLevelName} db=${expectSevName}`);
check('V7-3e urgentCount = 未闭环中紧急条数', card.urgentCount === expectUrgent, `api=${card.urgentCount} db=${expectUrgent}`);
check('V7-3f items 最多 3 条且字段齐（告警号/级别/标题/机房/设备/时间/状态）',
  Array.isArray(card.items) && card.items.length <= 3 && card.items.length > 0
  && card.items.every(a => 'alarmCode' in a && 'levelName' in a && 'title' in a && 'siteName' in a && 'deviceName' in a && 'alarmTime' in a && 'status' in a),
  `items=${card.items?.length}`);

// 分级颜色口径（V8-5 复用）：severity 1→danger / 2→warning / 3→info（前端映射）
const sevSet = new Set(card.items.map(a => a.severity));
check('V7-3g items 级别值合法（1/2/3）', [...sevSet].every(s => s === 1 || s === 2 || s === 3), [...sevSet].join(','));

// 下钻目标：DCIM 异常接入列表接口可达（V7-2 接口侧）
r = await plain('GET', '/mowork/alarm/list', tokenAdmin);
check('V7-2a DCIM 异常接入列表接口 200（下钻目标可达）', r.json?.code === 200 && Array.isArray(r.json?.data), `code=${r.json?.code} rows=${r.json?.data?.length}`);

// 空表口径：已接入需「开关 true 且表有数据」——用临时事务性验证困难（表禁删），改为验证「开关 false 时优先占位」已由 V7-1 覆盖
// 还原开关 false（Phase 7 默认：占位）。注意：/updateByKey 带 @RepeatSubmit，同 body 短时间重复会被拦 → 用 byId 的 PUT
const cfgId = (sql(`SELECT config_id FROM sys_config WHERE config_key='${CFG_KEY}'`)[0] || '').trim();
await plain('PUT', '/system/config', tokenAdmin, { configId: cfgId, configKey: CFG_KEY, configValue: 'false', configType: 'N', configName: 'DCIM 接入开关', remark: 'Phase 8 接入 DCIM 北向 API 后设为 true' });
check('收尾：DCIM 接入开关还原 false', configValue() === 'false', configValue());
r = await plain('GET', '/mowork/workspace/alarm-card', tokenAdmin);
check('V7-1f 还原后回到占位（connected=false）', r.json?.data?.connected === false, `connected=${r.json?.data?.connected}`);

summary('Phase 7 接口验收');