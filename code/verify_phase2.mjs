// Phase 2 验收自测：19 张表 / 字段索引 / work_item 三合一 / record 不可改删 / site·device 只读 /
// work_item_assignee 唯一 / 索引性能 / seed 数据 / dict_unit / dept
// 用法：node verify_phase2.mjs
import { execFileSync } from 'node:child_process';

const MYSQL = 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe';
const MYSQL_ARGS = ['-h127.0.0.1', '-uroot', '-p' + (process.env.MOWORK_DB_PASSWORD || 'CHANGE_ME_LOCAL'), '--default-character-set=utf8mb4', 'mowork', '-N', '-B', '-e'];
const DB = 'mowork';

const out = [];
function check(name, cond, detail) {
  out.push(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
}
function sql(q) {
  try {
    return execFileSync(MYSQL, [...MYSQL_ARGS, q], { encoding: 'utf8' }).replace(/\r/g, '').trim();
  } catch (e) {
    return { error: (e.stderr || e.message || '').toString().trim() };
  }
}
function sqlErr(q) {
  try {
    execFileSync(MYSQL, [...MYSQL_ARGS, q], { encoding: 'utf8' });
    return null;
  } catch (e) {
    return (e.stderr || e.message || '').toString().trim();
  }
}

// V2-1 19 张表齐全
const EXPECT = ['member','site','device','project','project_phase','work_item','work_item_assignee','record','meeting','meeting_attendee','dcim_alarm','integration_log','dict_unit','dept','log_entry','log_summary','llm_config','milestone','milestone_rule'];
const exist = sql(`SELECT table_name FROM information_schema.tables WHERE table_schema='${DB}' AND table_name IN (${EXPECT.map(x => `'${x}'`).join(',')})`).split('\n').filter(Boolean).map(x => x.toLowerCase());
const missing = EXPECT.filter(x => !exist.includes(x));
check('V2-1 19 张核心表齐全', missing.length === 0 && exist.length === 19, `存在 ${exist.length}/19${missing.length ? '，缺 ' + missing.join(',') : ''}`);

// V2-2 每张表有主键 + 关键索引
const pkTables = sql(`SELECT t.table_name FROM information_schema.tables t WHERE t.table_schema='${DB}' AND t.table_name IN (${EXPECT.map(x => `'${x}'`).join(',')}) AND NOT EXISTS (SELECT 1 FROM information_schema.table_constraints c WHERE c.table_schema=t.table_schema AND c.table_name=t.table_name AND c.constraint_type='PRIMARY KEY')`).split('\n').filter(Boolean);
check('V2-2 19 张表都有主键', pkTables.length === 0, pkTables.length ? '无主键：' + pkTables.join(',') : '');
const idxCount = sql(`SELECT COUNT(DISTINCT table_name, index_name) FROM information_schema.statistics WHERE table_schema='${DB}' AND table_name IN (${EXPECT.map(x => `'${x}'`).join(',')})`);
check('V2-2 索引数量 > 30', Number(idxCount) > 30, `索引 ${idxCount} 个`);
// 关键索引：work_item (status, assignee_id) 复合
const comp = sql(`SELECT COUNT(*) FROM information_schema.statistics WHERE table_schema='${DB}' AND table_name='work_item' AND index_name='idx_work_item_status_assignee'`);
check('V2-2 work_item (status,assignee_id) 复合索引', Number(comp) === 2, `列数=${comp}`);

// V2-3 work_item 单表三合一
sql(`DELETE FROM work_item WHERE id IN (79001,79002,79003)`);
sql(`INSERT INTO work_item (id, code, type, title, assignee_id, created_at, updated_at) VALUES
 (79001,'TK-V2TEST-001',1,'测试待办', (SELECT id FROM member LIMIT 1), NOW(), NOW()),
 (79002,'IS-V2TEST-001',2,'测试问题', (SELECT id FROM member LIMIT 1), NOW(), NOW()),
 (79003,'WO-V2TEST-001',3,'测试工单', (SELECT id FROM member LIMIT 1), NOW(), NOW())`);
const types = sql(`SELECT COUNT(DISTINCT type) FROM work_item WHERE code LIKE '%-V2TEST-%'`);
check('V2-3 work_item 三种 type 同表共存', Number(types) === 3, `distinct type=${types}`);
sql(`DELETE FROM work_item WHERE code LIKE '%-V2TEST-%'`);

// V2-4 record 不可改删（直接对库）
sql(`INSERT INTO record (id, work_item_id, type, act, note, operator_name, created_at) VALUES (79004, 1, 1, 'v2test', '只追加测试', '系统', NOW())`);
const upErr = sqlErr(`UPDATE record SET act='篡改' WHERE id=79004`);
const delErr = sqlErr(`DELETE FROM record WHERE id=79004`);
check('V2-4 record 禁止 UPDATE', !!upErr && /只允许追加|45000/.test(upErr), upErr ? '已被拒绝' : '居然改成功了');
check('V2-4 record 禁止 DELETE', !!delErr && /只允许追加|45000/.test(delErr), delErr ? '已被拒绝' : '居然删成功了');
// 清掉测试行（临时摘触发器）
sql(`DROP TRIGGER IF EXISTS trg_record_no_delete; DELETE FROM record WHERE id=79004;`);
sql(`CREATE TRIGGER trg_record_no_delete BEFORE DELETE ON record FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='record 表只允许追加，禁止 DELETE（平台留痕要求）'`);

// V2-5 site/device 只读
sql(`INSERT INTO site (id, dcim_id, name) VALUES (79005,'V2TEST-SITE','x')`);
const dErr = sqlErr(`DELETE FROM site WHERE id=79005`);
check('V2-5 site 禁止 DELETE（只读镜像）', !!dErr && /只读镜像|45000/.test(dErr), dErr ? '已被拒绝' : '居然删成功了');
sql(`DROP TRIGGER IF EXISTS trg_site_no_delete; DELETE FROM site WHERE id=79005;`);
sql(`CREATE TRIGGER trg_site_no_delete BEFORE DELETE ON site FOR EACH ROW SIGNAL SQLSTATE '45000' SET MESSAGE_TEXT='site 为 DCIM 只读镜像，禁止删除'`);

// V2-6 work_item_assignee 4 参与人独立状态 + 唯一索引
sql(`DELETE FROM work_item_assignee WHERE work_item_id=79006`);
const mids = sql(`SELECT id FROM member ORDER BY id LIMIT 4`).split('\n');
let ok4 = true;
for (let i = 0; i < 4; i++) {
  const e = sqlErr(`INSERT INTO work_item_assignee (id, work_item_id, assignee_id, status) VALUES (${79100 + i}, 79006, ${mids[i]}, ${i === 0 ? 3 : 1})`);
  if (e) ok4 = false;
}
const rows = sql(`SELECT COUNT(*), SUM(status=3) FROM work_item_assignee WHERE work_item_id=79006`);
const dupErr = sqlErr(`INSERT INTO work_item_assignee (id, work_item_id, assignee_id, status) VALUES (79199, 79006, ${mids[0]}, 1)`);
check('V2-6 一张工单 4 参与人各一行独立状态', ok4 && rows === '4\t1', `count/done=${rows}`);
check('V2-6 重复插同一人报唯一索引冲突', !!dupErr && /Duplicate|1062/.test(dupErr), dupErr ? '已拒绝' : '未拦截');
sql(`DELETE FROM work_item_assignee WHERE work_item_id=79006`);

// V2-7 索引性能：造 10 万条 work_item 查列表 < 500ms
const cnt = sql(`SELECT COUNT(*) FROM work_item WHERE code LIKE 'PERF-%'`);
if (cnt === '0') {
  // 用递归 CTE 批量造 10 万（seq 1..100000），避免 10 万次单条
  const mint = sql(`SELECT id FROM member LIMIT 1`);
  sql(`SET SESSION cte_max_recursion_depth=200000;
INSERT INTO work_item (id, code, type, title, assignee_id, created_at, updated_at)
WITH RECURSIVE seq AS (SELECT 1 AS n UNION ALL SELECT n+1 FROM seq WHERE n < 100000)
SELECT 1000000+n, CONCAT('PERF-', n), 1, CONCAT('压测事项 ', n), ${mint}, NOW(), NOW() FROM seq`);
}
const perfCnt = sql(`SELECT COUNT(*) FROM work_item WHERE code LIKE 'PERF-%'`);
const t0 = Date.now();
const perfRes = sql(`SELECT COUNT(*) FROM work_item WHERE assignee_id=(SELECT id FROM member LIMIT 1) AND status=1 AND deleted=0`);
const ms = Date.now() - t0;
check('V2-7 10 万条 work_item 列表查询 < 500ms', Number(perfCnt) >= 100000 && ms < 500, `rows=${perfCnt} 查询 ${ms}ms 命中=${perfRes}`);
sql(`DELETE FROM work_item WHERE code LIKE 'PERF-%'`);

// V2-8 seed
const seed = sql(`SELECT (SELECT COUNT(*) FROM work_item), (SELECT COUNT(*) FROM project), (SELECT COUNT(*) FROM dcim_alarm), (SELECT COUNT(*) FROM site), (SELECT COUNT(*) FROM device), (SELECT COUNT(*) FROM work_item_assignee), (SELECT COUNT(*) FROM meeting)`);
const [w, p, a, s2, d2, wa, mt] = seed.split('\t').map(Number);
check('V2-8 演示数据 seed（10 事项+3 项目+5 告警）', w === 10 && p === 3 && a === 5, `work_item=${w} project=${p} alarm=${a} site=${s2} device=${d2} assignee=${wa} meeting=${mt}`);

// V2-9 dict_unit 预置 4 条 + 可扩展
const builtin = sql(`SELECT COUNT(*) FROM dict_unit WHERE is_builtin=1 AND status=1`);
const pre = sql(`SELECT GROUP_CONCAT(code ORDER BY sort) FROM dict_unit WHERE is_builtin=1`);
check('V2-9 dict_unit 预置 4 条不变', builtin === '4', `codes=${pre}`);
sql(`INSERT INTO dict_unit (id, code, name, sort, status, is_builtin) VALUES (79007,'v2_test_unit','临时测试单位',99,1,0) ON DUPLICATE KEY UPDATE id=VALUES(id)`);
const ext = sql(`SELECT COUNT(*) FROM dict_unit WHERE code='v2_test_unit'`);
check('V2-9 新增单位不改代码即可用', ext === '1', `code=v2_test_unit`);
sql(`DELETE FROM dict_unit WHERE code='v2_test_unit'`);

// V2-10 dept 自关联 + path 前缀 + leader_id 可空可设
sql(`DELETE FROM dept WHERE name LIKE 'V2T-%'`);
sql(`INSERT INTO dept (id, parent_id, unit_id, name, path, sort, status) VALUES (79010, NULL, 1, 'V2T-一级', '/79010/', 1, 1)`);
sql(`INSERT INTO dept (id, parent_id, unit_id, name, path, sort, status) VALUES (79011, 79010, 1, 'V2T-二级', '/79010/79011/', 1, 1)`);
sql(`INSERT INTO dept (id, parent_id, unit_id, name, path, sort, status) VALUES (79012, 79011, 1, 'V2T-三级', '/79010/79011/79012/', 1, 1)`);
const sub = sql(`SELECT COUNT(*) FROM dept WHERE path LIKE '/79010/%'`);
const leaderSet = sqlErr(`UPDATE dept SET leader_id=(SELECT id FROM member LIMIT 1) WHERE id=79010`);
const leaderNull = sqlErr(`UPDATE dept SET leader_id=NULL WHERE id=79010`);
check('V2-10 dept path 前缀可查子树', sub === '3', `subtree=${sub}`);
check('V2-10 dept leader_id 可设可空', !leaderSet && !leaderNull, 'ok');
sql(`DELETE FROM dept WHERE name LIKE 'V2T-%'`);

// 汇总
const fails = out.filter(x => x.startsWith('FAIL')).length;
console.log(`\n== 合计 ${out.length} 项，FAIL ${fails} 项 ==`);
process.exit(fails ? 1 : 0);