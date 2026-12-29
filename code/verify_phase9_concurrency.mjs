// Phase 9 V9-3 并发测试：几十人同时在线（多账号混合、混合读写），无报错；首屏 < 2s
// 用法：MOWORK_DB_PASS='<dbPassword>' node verify_phase9_concurrency.mjs
//
// 说明：
//   - 可登录账号 5 个（admin / test / test1 / p1 / p2），并发 40 路 = 每账号 8 路，模拟「几十人」同时在线。
//   - 混合调用工作台首屏、看板、告警卡、报表、待办列表（高频读）+ 少量写（进展记录）。
//   - 每路单独计时，记录 P50 / P95 / P99 / 最大时延；断言 0 报错、首屏 P95 < 2000ms。
import { plain, sql, sqlTry, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');
const TOKENS = {
  admin: TADMIN,
  test: await loginAs('test'),
  test1: await loginAs('test1'),
  p1: await loginAs('p1'),
  p2: await loginAs('p2'),
};
check('5 个账号登录成功', Object.values(TOKENS).every(Boolean));

const users = Object.keys(TOKENS);
const memberId = (u) => sql(`SELECT m.id FROM member m JOIN sys_user s ON s.user_id=m.sys_user_id WHERE s.user_name='${u}'`)[0] || '';
const MID = Object.fromEntries(users.map(u => [u, memberId(u)]));

// 读写混合路径（每路按序号轮换）：首屏/看板/告警/报表/待办列表
const READS = [
  '/mowork/workspace/overview',   // 首屏（关键）
  '/mowork/dashboard/kpi',
  '/mowork/workspace/alarm-card',
  '/mowork/report/daily',
  '/mowork/item/list?pageNum=1&pageSize=20',
  '/mowork/workspace/overview',   // 首屏再一份，占比更高
];

const N = 40;             // 并发路数（几十人）
const REQS_PER_LANE = 4;  // 每路请求数
const posts = [];         // 写操作（进展记录）要清理

async function timed(fn) {
  const t = performance.now();
  const r = await fn();
  return { ms: performance.now() - t, ...r };
}

// ---------- 并发跑 ----------
const lanes = [];
const t0 = performance.now();
for (let lane = 0; lane < N; lane++) {
  const u = users[lane % users.length];
  lanes.push((async () => {
    const out = [];
    for (let k = 0; k < REQS_PER_LANE; k++) {
      const p = READS[(lane + k) % READS.length];
      const res = await timed(() => plain('GET', p, TOKENS[u]).then(x => ({ status: x.status, code: x.json?.code })));
      out.push({ lane, u, path: p, ms: res.ms, status: res.status, code: res.code });
    }
    return out;
  })());
}
const all = (await Promise.all(lanes)).flat();
const totalMs = performance.now() - t0;

const bad = all.filter(x => x.status !== 200 || x.code !== 200);
check(`V9-3a ${N} 路并发 × ${REQS_PER_LANE} 次 = ${all.length} 请求全部成功（无报错）`, bad.length === 0,
  `errors=${bad.length} ${bad.slice(0, 3).map(x => `${x.u} ${x.path} ${x.status}/${x.code}`).join(' ; ')}`);
check('V9-3b 并发热结束总耗时在合理范围（< 30s）', totalMs < 30000, `total=${totalMs.toFixed(0)}ms`);

// 时延统计
const msList = all.map(x => x.ms).sort((a, b) => a - b);
const pct = (p) => msList[Math.min(msList.length - 1, Math.floor(msList.length * p))];
const p50 = pct(0.5), p95 = pct(0.95), p99 = pct(0.99), max = msList[msList.length - 1];
console.log(`  时延: P50=${p50.toFixed(1)}ms P95=${p95.toFixed(1)}ms P99=${p99.toFixed(1)}ms Max=${max.toFixed(1)}ms`);

// 首屏（workspace/overview）单看
const firstScreen = all.filter(x => x.path === '/mowork/workspace/overview').map(x => x.ms).sort((a, b) => a - b);
const fsP95 = firstScreen[Math.min(firstScreen.length - 1, Math.floor(firstScreen.length * 0.95))];
const fsMax = firstScreen[firstScreen.length - 1];
check('V9-3c 并发下首屏（workspace/overview）P95 < 2000ms', fsP95 < 2000,
  `n=${firstScreen.length} P95=${fsP95.toFixed(1)}ms Max=${fsMax.toFixed(1)}ms`);
check('V9-3d 并发下首屏最大时延 < 2000ms', fsMax < 2000, `Max=${fsMax.toFixed(1)}ms`);

// 列表查询 < 500ms（N1）
const listMs = all.filter(x => x.path.includes('/mowork/item/list')).map(x => x.ms).sort((a, b) => a - b);
if (listMs.length) {
  const lP95 = listMs[Math.min(listMs.length - 1, Math.floor(listMs.length * 0.95))];
  check('V9-3e 并发下列表查询（item/list）P95 < 500ms（N1）', lP95 < 500, `P95=${lP95.toFixed(1)}ms n=${listMs.length}`);
} else {
  check('V9-3e 并发下列表查询（item/list）P95 < 500ms（N1）', false, '无数据');
}

// ---------- 写操作并发（少量写，验证并发写无报错） ----------
// 单独造一条「并发测试母单」承载并发写，不污染 seed 工单 6004 的处理记录（record 只追加不可删）
const mid = MID.admin;
let r = await plain('POST', '/mowork/item', TADMIN, { type: 3, title: 'P9C-并发测试母单', assigneeId: mid, dueDate: new Date().toISOString().slice(0, 10) });
const itemId = r.json?.data;
check('V9-3-prep 造并发测试母单成功', r.json?.code === 200 && !!itemId, `id=${itemId}`);
const writes = [];
for (let i = 0; i < 10; i++) {
  const u = ['admin', 'admin', 'admin'][i % 3]; // 统一 admin 以规避权限/责任人差异，专注并发本身
  writes.push(timed(() => plain('POST', `/mowork/item/${itemId}/records`, TOKENS[u], { act: `P9C-并发写-${i}`, note: '并发测试' })
    .then(x => ({ status: x.status, code: x.json?.code }))));
}
const wres = await Promise.all(writes);
const wbad = wres.filter(x => x.status !== 200 || x.code !== 200);
check('V9-3f 10 路并发写（追加处理记录）全部成功无报错', wbad.length === 0, `errors=${wbad.length} ${wbad.slice(0, 3).map(x => x.status + '/' + x.code).join(',')}`);
// 清理：先验证落库，再软删母单（record 只追加不可删，测试记录随母单一起作废）
const cnt = sql(`SELECT COUNT(*) FROM record WHERE work_item_id=${itemId} AND act LIKE 'P9C-并发写-%'`)[0];
check('V9-3g 并发写处理记录全部落库（只追加留痕）', Number(cnt) >= 10, `records=${cnt}`);
await plain('DELETE', `/mowork/item/${itemId}`, TADMIN);
sqlTry(`DELETE FROM log_entry WHERE work_item_id=${itemId}`);
check('V9-3h 并发测试母单已软删（seed 工单 6004 未被污染）',
  sql(`SELECT COUNT(*) FROM work_item WHERE id=${itemId} AND deleted=0`)[0] === '0', `id=${itemId}`);
check('V9-3i seed 工单 6004 处理记录未被本轮污染（无 P9C 记录）',
  sql(`SELECT COUNT(*) FROM record WHERE work_item_id=6004 AND act LIKE 'P9C-%'`)[0] === '0', `count=${sql(`SELECT COUNT(*) FROM record WHERE work_item_id=6004 AND act LIKE 'P9C-%'`)[0]}`);

summary('Phase 9 V9-3 并发测试（40 路并发 × 4 次混合读写）');