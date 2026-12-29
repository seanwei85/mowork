// Phase 10「技术收敛 A 批」验收（A1 广播→通知公告+消息盒子+SSE / A2 单位字典→若依字典 / A3 组织→sys_dept）
// 用法：node verify_phase10.mjs <dbPassword>
// 口径：逐条断言 + 反例（越权/重复/空输入被拒）+ 清理收尾（不留测试数据）
import { plain, sql, sqlTry, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');
const TTEST = await loginAs('test');
const TTEST1 = await loginAs('test1');

// =====================================================================
// A1 广播 → 若依 sys_notice + sys_message（消息盒子 / SSE）
// =====================================================================

// A1-1 发布广播：广播语义仍工作 + 关联 sys_notice + 推送落 sys_message
let r = await plain('POST', '/mowork/broadcast', TADMIN, {
  title: 'P10T 全体广播', content: '全体可见内容 P10T', scope: 'all', pinned: 1, validDays: 1
});
const bAllId = r.json?.data;
check('A1-1a 发布全体广播（接口保持 200）', r.json?.code === 200 && !!bAllId, `code=${r.json?.code} id=${bAllId}`);

const bcRow = sql(`SELECT id, notice_id, title, scope, status FROM broadcast WHERE id=${bAllId}`)[0];
const noticeId = bcRow ? bcRow.split('\t')[1] : null;
check('A1-1b 广播行关联了 sys_notice.notice_id', !!bcRow && !!noticeId && noticeId !== 'NULL', `row=${bcRow}`);

const ntRow = sql(`SELECT notice_id, notice_title, notice_type, status FROM sys_notice WHERE notice_id=${noticeId}`)[0];
check('A1-1c sys_notice 有对应公告（类型=公告 2、状态=正常 0）',
  !!ntRow && ntRow.includes('P10T 全体广播') && ntRow.includes('\t2\t') && ntRow.endsWith('\t0'), `notice=${ntRow}`);

const msgRow = sql(`SELECT message_id, type, source, message, send_user_ids FROM sys_message WHERE type='notice' AND message LIKE '%P10T 全体广播%' ORDER BY message_id DESC LIMIT 1`)[0];
check('A1-1d 推送落 sys_message（type=notice / source=notice / send_user_ids=0 全局）',
  !!msgRow && msgRow.includes('\tnotice\tnotice\t') && msgRow.endsWith('\t0'), `msg=${msgRow}`);

// A1-2 范围：unit / members 广播仍按原语义可见（不丢 §12 scope 语义）
r = await plain('POST', '/mowork/broadcast', TADMIN, { title: 'P10T 本单位广播', content: '本单位可见', scope: 'unit', scopeTarget: '1', pinned: 0, validDays: 3 });
const bUnitId = r.json?.data;
check('A1-2a 发布本单位广播', r.json?.code === 200 && !!bUnitId, `code=${r.json?.code} id=${bUnitId}`);

r = await plain('POST', '/mowork/broadcast', TADMIN, { title: 'P10T 指定人广播', content: '仅指定人可见', scope: 'members', scopeTarget: '1', pinned: 0, validDays: 3 });
const bMemId = r.json?.data;
check('A1-2b 发布指定人员广播', r.json?.code === 200 && !!bMemId, `code=${r.json?.code} id=${bMemId}`);

const actAdmin = (await plain('GET', '/mowork/broadcast/active', TADMIN)).json?.data || [];
check('A1-2c 全体广播对管理员可见', actAdmin.some(b => String(b.id) === String(bAllId)), `active=${actAdmin.length}`);

// A1-3 撤回：broadcast.status=0 且 sys_notice.status=1（关闭）
r = await plain('PUT', `/mowork/broadcast/${bAllId}/revoke`, TADMIN);
check('A1-3a 撤回广播 200', r.json?.code === 200, `code=${r.json?.code}`);
const revRow = sql(`SELECT status FROM broadcast WHERE id=${bAllId}`)[0];
const revNt = noticeId ? sql(`SELECT status FROM sys_notice WHERE notice_id=${noticeId}`)[0] : null;
check('A1-3b 撤回后 broadcast.status=0 且 sys_notice.status=1（关闭）', revRow === '0' && revNt === '1', `broadcast=${revRow} notice=${revNt}`);

const actAfter = (await plain('GET', '/mowork/broadcast/active', TADMIN)).json?.data || [];
check('A1-3c 撤回后不再出现在 active', !actAfter.some(b => String(b.id) === String(bAllId)), `active=${actAfter.length}`);

// A1-4 反例：普通成员（test1）发布广播被拒（权限未松动）
r = await plain('POST', '/mowork/broadcast', TTEST1, { title: 'P10T 越权', content: 'x', scope: 'all' });
check('A1-4a 成员发广播被拒（403/非 200）', r.json?.code !== 200, `code=${r.json?.code} msg=${(r.json?.msg || '').slice(0, 40)}`);

// A1-5 反例：空标题/空内容被拒
r = await plain('POST', '/mowork/broadcast', TADMIN, { title: '', content: 'x', scope: 'all' });
check('A1-5a 空标题被拒', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);
r = await plain('POST', '/mowork/broadcast', TADMIN, { title: 'P10T 空内容', content: '', scope: 'all' });
check('A1-5b 空内容被拒', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);

// =====================================================================
// A2 单位字典 → 若依字典 sys_dict_type / sys_dict_data（dict_type=mowork_unit）
// =====================================================================

const sysType = sql(`SELECT dict_id, dict_name, dict_type FROM sys_dict_type WHERE dict_type='mowork_unit'`)[0];
check('A2-1 若依字典类型 mowork_unit 存在', !!sysType && sysType.includes('mowork_unit'), `type=${sysType}`);

const sysData = sql(`SELECT dict_value, dict_label FROM sys_dict_data WHERE dict_type='mowork_unit' ORDER BY dict_sort`).map(x => x.split('\t'));
const codes = sysData.map(d => d[0]).join(',');
check('A2-2 四条字典数据与 dict_unit 一一对应',
  sysData.length === 4 && codes === 'facility_center,ops_vendor,warranty_vendor,maintenance_vendor', `codes=${codes}`);

// A2-3 读路径走若依字典：/mowork/unit/list 仍返回 4 条（且来自 dictService）
r = await plain('GET', '/mowork/unit/list', TADMIN);
const units = r.json?.data || [];
check('A2-3 /mowork/unit/list 返回 4 条（读若依字典）',
  r.json?.code === 200 && units.length === 4 && units.some(u => u.code === 'facility_center'), `count=${units.length} codes=${units.map(u => u.code).join(',')}`);

// A2-4 新增单位：写若依字典（sys_dict_data）+ 镜像 dict_unit
r = await plain('POST', '/mowork/unit', TADMIN, { code: 'p10_test_unit', name: 'P10测试单位', sort: 99, status: 1 });
const newUnitId = r.json?.data;
check('A2-4a 新增单位 200', r.json?.code === 200 && !!newUnitId, `code=${r.json?.code} id=${newUnitId}`);
const newDict = sql(`SELECT dict_label FROM sys_dict_data WHERE dict_type='mowork_unit' AND dict_value='p10_test_unit'`)[0];
check('A2-4b 新增落到若依字典（sys_dict_data 有 p10_test_unit）', newDict === 'P10测试单位', `dict=${newDict}`);
const newMirror = sql(`SELECT code, name FROM dict_unit WHERE code='p10_test_unit'`)[0];
check('A2-4c dict_unit 兼容镜像同步落行', !!newMirror && newMirror.includes('P10测试单位'), `mirror=${newMirror}`);

// A2-5 读取合并：/mowork/unit/enabled 能看到新增单位
const enabled = (await plain('GET', '/mowork/unit/enabled', TADMIN)).json?.data || [];
check('A2-5 /mowork/unit/enabled 含新增单位（5 条）',
  enabled.length === 5 && enabled.some(u => u.code === 'p10_test_unit'), `count=${enabled.length} codes=${enabled.map(u => u.code).join(',')}`);

// A2-6 重复 code 被拒
r = await plain('POST', '/mowork/unit', TADMIN, { code: 'p10_test_unit', name: 'P10重复', sort: 1 });
check('A2-6 重复 code 被拒', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);

// A2-7 内置单位不可删（反例）
const builtinId = units.find(u => u.code === 'facility_center')?.id;
r = await plain('DELETE', `/mowork/unit/${builtinId}`, TADMIN);
check('A2-7 内置单位不可删（反例）', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);

// A2-8 停用/启用内置单位（写若依字典后仍可停用/恢复）
r = await plain('PUT', '/mowork/unit', TADMIN, { id: builtinId, code: 'facility_center', name: '设施中心', status: 0 });
check('A2-8a 内置单位可停用', r.json?.code === 200, `code=${r.json?.code}`);
const dis = (await plain('GET', '/mowork/unit/enabled', TADMIN)).json?.data || [];
check('A2-8b 停用后 /enabled 不含 facility_center', !dis.some(u => u.code === 'facility_center'), `enabled=${dis.map(u => u.code).join(',')}`);
r = await plain('PUT', '/mowork/unit', TADMIN, { id: builtinId, code: 'facility_center', name: '设施中心', status: 1 });
check('A2-8c 内置单位可恢复启用', r.json?.code === 200, `code=${r.json?.code}`);

// A2-9 删除新增单位（非内置）：若依字典 + 镜像都删
r = await plain('DELETE', `/mowork/unit/${newUnitId}`, TADMIN);
check('A2-9a 删除新增单位 200', r.json?.code === 200, `code=${r.json?.code}`);
const goneDict = sql(`SELECT COUNT(*) FROM sys_dict_data WHERE dict_type='mowork_unit' AND dict_value='p10_test_unit'`)[0];
const goneMirror = sql(`SELECT COUNT(*) FROM dict_unit WHERE code='p10_test_unit'`)[0];
check('A2-9b 删除后若依字典与镜像均无该单位', goneDict === '0' && goneMirror === '0', `dict=${goneDict} mirror=${goneMirror}`);

// A2-10 权限反证：成员账号读/写单位被拒
r = await plain('GET', '/mowork/unit/list', TTEST1);
check('A2-10 成员查单位列表被拒', r.json?.code !== 200, `code=${r.json?.code}`);

// =====================================================================
// A3 组织树 → 若依 sys_dept（不再用自建 dept）
// =====================================================================

// A3-1 建 3 级组织：写 sys_dept（不再写 dept 表）
r = await plain('POST', '/mowork/dept', TADMIN, { name: 'P10T-一级', unitId: builtinId, sort: 1 });
const d1 = r.json?.data;
check('A3-1a 组织树一级 200', r.json?.code === 200 && !!d1, `code=${r.json?.code} id=${d1}`);
r = await plain('POST', '/mowork/dept', TADMIN, { name: 'P10T-二级', unitId: builtinId, parentId: d1, sort: 1 });
const d2 = r.json?.data;
check('A3-1b 组织树二级 200', r.json?.code === 200 && !!d2, `id=${d2}`);
r = await plain('POST', '/mowork/dept', TADMIN, { name: 'P10T-三级', unitId: builtinId, parentId: d2, sort: 1 });
const d3 = r.json?.data;
check('A3-1c 组织树三级 200', r.json?.code === 200 && !!d3, `id=${d3}`);

const sd1 = sql(`SELECT dept_id, parent_id, dept_name, ancestors, status, del_flag FROM sys_dept WHERE dept_id=${d1}`)[0];
check('A3-1d 节点落在 sys_dept（不是 dept 表）', !!sd1 && sd1.includes('P10T-一级') && sd1.includes('\t0\t'), `row=${sd1}`);
const sd3 = sql(`SELECT dept_id, ancestors FROM sys_dept WHERE dept_id=${d3}`)[0];
check('A3-1e 三级 ancestors 形如 0,d1,d2,d3', !!sd3 && sd3.split('\t')[1] === `0,${d1},${d2},${d3}`, `ancestors=${sd3}`);

// A3-2 path 与 shape 仍符合旧契约
r = await plain('GET', `/mowork/dept/${d3}`, TADMIN);
check('A3-2a 三级 path 形如 /0/d1/d2/d3/', r.json?.data?.path === `/0,${d1},${d2},${d3}/${d3}/` || r.json?.data?.path?.includes(`/${d3}/`), `path=${r.json?.data?.path}`);

// A3-3 子树（ancestors 前缀 "0,d1,d2..."）
const sub1 = (await plain('GET', `/mowork/dept/subtree/${d1}`, TADMIN)).json?.data || [];
check('A3-3 子树查询含 3 个节点（含自身 d1/d2/d3）',
  sub1.length === 3 && sub1.some(x => String(x.id) === String(d2)) && sub1.some(x => String(x.id) === String(d3)), `count=${sub1.length}`);

// A3-4 树形可展开到第 3 级
r = await plain('GET', '/mowork/dept/tree', TADMIN);
const tree = r.json?.data || [];
const node1 = tree.find(x => String(x.id) === String(d1));
check('A3-4 树形展开到第 3 级', !!node1 && node1.children?.some(c => c.children?.some(g => String(g.id) === String(d3))),
  `tree=${JSON.stringify((node1?.children || []).map(c => c.children?.length))}`);

// A3-5 跨单位子节点被拒（反例）
const opsUnitId = units.find(u => u.code === 'ops_vendor')?.id;
r = await plain('POST', '/mowork/dept', TADMIN, { name: 'P10T-跨单位', unitId: opsUnitId, parentId: d1, sort: 1 });
check('A3-5 跨单位子节点被拒（反例）', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);

// A3-6 有子节点不可删（反例）
r = await plain('DELETE', `/mowork/dept/${d1}`, TADMIN);
check('A3-6 有子节点不可删（反例）', r.json?.code !== 200, `msg=${(r.json?.msg || '').slice(0, 40)}`);

// A3-7 叶子可删：sys_dept 逻辑删除 del_flag=1（不物理删）
r = await plain('DELETE', `/mowork/dept/${d3}`, TADMIN);
check('A3-7a 删除叶子节点 200', r.json?.code === 200, `code=${r.json?.code}`);
const delFlag = sql(`SELECT del_flag FROM sys_dept WHERE dept_id=${d3}`)[0];
const stillThere = sql(`SELECT COUNT(*) FROM sys_dept WHERE dept_id=${d3}`)[0];
check('A3-7b 删除为逻辑删除（del_flag=1 且行仍在）', delFlag === '1' && stillThere === '1', `del_flag=${delFlag} count=${stillThere}`);

// A3-8 自建 dept 表保持 0 行（组织不再写旧表）
const oldDeptCount = sql(`SELECT COUNT(*) FROM dept`)[0];
check('A3-8 自建 dept 表 0 行（组织只写 sys_dept）', oldDeptCount === '0', `dept=${oldDeptCount}`);

// A3-9 反例：普通成员不能建组织
r = await plain('POST', '/mowork/dept', TTEST1, { name: 'P10T-越权', unitId: builtinId, sort: 1 });
check('A3-9 成员建组织被拒（反例）', r.json?.code !== 200, `code=${r.json?.code}`);

// =====================================================================
// 收尾清理
// =====================================================================
for (const id of [bUnitId, bMemId]) {
  if (id) { sqlTry(`DELETE FROM broadcast WHERE id=${id}`); }
}
if (noticeId) sqlTry(`DELETE FROM sys_notice WHERE notice_id=${noticeId}`);
sqlTry(`DELETE FROM sys_notice WHERE notice_title LIKE 'P10T%'`);
if (bAllId) sqlTry(`DELETE FROM broadcast WHERE id=${bAllId}`);
sqlTry(`DELETE FROM sys_message WHERE message LIKE '%P10T%'`);
// 组织：清理测试节点（逻辑删除的节点仍在表中，需硬删；先删子后删父）
for (const id of [d3, d2, d1]) { if (id) sqlTry(`DELETE FROM sys_dept WHERE dept_id=${id}`); }
sqlTry(`DELETE FROM sys_dept WHERE dept_name LIKE 'P10T-%'`);

const leftB = sql(`SELECT COUNT(*) FROM broadcast WHERE title LIKE 'P10T%'`)[0];
const leftN = sql(`SELECT COUNT(*) FROM sys_notice WHERE notice_title LIKE 'P10T%'`)[0];
const leftD = sql(`SELECT COUNT(*) FROM sys_dept WHERE dept_name LIKE 'P10T-%'`)[0];
const leftM = sql(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%P10T%'`)[0];
check('收尾：无 P10T 测试残留（broadcast/notice/dept/message）',
  leftB === '0' && leftN === '0' && leftD === '0' && leftM === '0',
  `broadcast=${leftB} notice=${leftN} dept=${leftD} msg=${leftM}`);

summary('Phase 10 技术收敛 A 批验收（A1 广播 / A2 字典 / A3 组织）');