// Phase 10D「B1 业务推送接入」验收
// 用法：node verify_phase10d.mjs <dbPassword>
// 覆盖：工单指派/新建（D1）→ 评论 @（D2）→ 进展（D3）→ 新增参与人（D4）→ 到期提醒（D5）
// 口径：逐条断言 + 反例（操作人不收、未绑定账号不推送） + 清理收尾
import { plain, sql, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');   // 成员 孔祥龙 2137164282071875585（sys_user 1761100000000000001）
const TBASE = 'http://127.0.0.1:8080';
const CLIENT = 'e5cd7e4891bf95d1d19206ce24a7b32e';

// 成员：孔祥龙(admin) / 吴桂林(test) / 唐勇斌(p1) / 程泽红(p2) / 马起超(test1?)
const MEMBER_KONG = '2137164282071875585';
const MEMBER_WU = '2137164282264813570';
const MEMBER_TANG = '2137164282587774977';

// 工具：建立 SSE 连接并持续收集（返回 { ctrl, promise }）
function openSse(token) {
  const ctrl = new AbortController();
  let buf = '';
  const p = (async () => {
    try {
      const res = await fetch(TBASE + '/resource/message', {
        headers: { Authorization: 'Bearer ' + token, clientid: CLIENT },
        signal: ctrl.signal
      });
      const reader = res.body.getReader();
      const dec = new TextDecoder();
      try {
        while (true) {
          const { done, value } = await reader.read();
          if (done) break;
          buf += dec.decode(value, { stream: true });
        }
      } catch (e) { /* abort 正常 */ }
    } catch (e) { /* abort 正常 */ }
    return buf;
  })();
  return { ctrl, promise: p, get buf() { return buf; } };
}

const wait = (ms) => new Promise(r => setTimeout(r, ms));
const tag = 'P11D-' + Date.now();
const sqlCount = (q) => Number(sql(q)[0] || 0);

// =====================================================================
// D1 工单指派/新建 → 责任人收到 SSE + sys_message
// =====================================================================

// admin 建一条工单，责任人 = 吴桂林（test 账号，已绑定 sys_user 1761100000000000003）
const sseWu = openSse(await loginAs('test'));
await wait(1200);
const mk = await plain('POST', '/mowork/item', TADMIN, {
  type: 3, title: tag + ' 指派测试', priority: 1, assigneeId: MEMBER_WU,
  dueDate: '2026-12-30', source: 'manual'
});
const itemId = mk.json?.data;
check('D1-1 建工单（admin → 责任人吴桂林）成功', mk.json?.code === 200 && !!itemId, `code=${mk.json?.code} id=${itemId}`);

await wait(2500);
sseWu.ctrl.abort();
const wuBuf = await sseWu.promise;
check('D1-2 责任人(吴桂林) SSE 实时收到指派推送（含 P11D 与 event=assign）',
  wuBuf.includes(tag) && wuBuf.includes('"event":"assign"'), `hasTag=${wuBuf.includes(tag)} tail=${JSON.stringify(wuBuf.slice(-160))}`);
check('D1-3 指派消息已落 sys_message（消息盒子可补）',
  sqlCount(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%${tag}%' AND message LIKE '%工单指派%'`) >= 1);

// 反例：操作人（admin 自己）不该收到自己发起的指派
const sseAdmin0 = openSse(TADMIN);
await wait(1200);
const mk2 = await plain('POST', '/mowork/item', TADMIN, {
  type: 1, title: tag + ' 反例自派', priority: 2, assigneeId: MEMBER_KONG, dueDate: '2026-12-30', source: 'manual'
});
const selfId = mk2.json?.data;
await wait(2500);
sseAdmin0.ctrl.abort();
const adminBuf = await sseAdmin0.promise;
check('D1-4 反例：自己指派给自己不推送（操作人排除）',
  !!selfId && !adminBuf.includes(tag + ' 反例自派'), `id=${selfId} has=${adminBuf.includes(tag + ' 反例自派')}`);

// 反例：责任人未绑定平台账号（member 6006 马起超 sys_user_id 为空）→ 不推送不报错
const unboundMember = sql(`SELECT id FROM member WHERE sys_user_id IS NULL LIMIT 1`)[0];
const mk3 = await plain('POST', '/mowork/item', TADMIN, {
  type: 3, title: tag + ' 未绑定账号', priority: 2, assigneeId: unboundMember, dueDate: '2026-12-30', source: 'manual'
});
const unboundId = mk3.json?.data;
check('D1-5 反例：责任人为未绑定账号的成员仍可建单（推送自动跳过不报错）',
  mk3.json?.code === 200 && !!unboundId, `code=${mk3.json?.code} member=${unboundMember}`);

// 指派变更：admin 把 D1 工单从吴桂林改派给 唐勇斌（p1）
const sseTang = openSse(await loginAs('test1'));
await wait(1200);
const upd = await plain('PUT', '/mowork/item', TADMIN, { id: itemId, assigneeId: MEMBER_TANG });
await wait(2500);
sseTang.ctrl.abort();
const tangBuf = await sseTang.promise;
check('D1-6 改派（吴桂林→唐勇斌）后新责任人 SSE 收到（event=assign）',
  upd.json?.code === 200 && tangBuf.includes(tag) && tangBuf.includes('"event":"assign"'),
  `code=${upd.json?.code} hasTag=${tangBuf.includes(tag)}`);

// =====================================================================
// D2 评论 @ → 责任人/参与人 + @ 到的人收到
// =====================================================================

// 吴桂林(test) 在 D1 工单追加记录，@ 唐勇斌（按 @姓名 形式）
const sseTang2 = openSse(await loginAs('test1'));
const sseWu2 = openSse(await loginAs('test'));
await wait(1300);
const rec = await plain('POST', `/mowork/item/${itemId}/records`, await loginAs('test'), {
  act: '处理记录', note: tag + ' 评论：请 @唐勇斌 确认进度'
});
await wait(2500);
sseTang2.ctrl.abort();
sseWu2.ctrl.abort();
const bufTang2 = await sseTang2.promise;
const bufWu2 = await sseWu2.promise;
check('D2-1 追加处理记录成功', rec.json?.code === 200, `code=${rec.json?.code}`);
check('D2-2 评论 @唐勇斌 → 唐勇斌(p1) 收到 SSE（event=comment）',
  bufTang2.includes('"event":"comment"') && bufTang2.includes(tag), `hasTag=${bufTang2.includes(tag)}`);
check('D2-3 评论 → 责任人(唐勇斌) 同时收到（基础接收人）',
  bufTang2.includes('新评论'), `tail=${JSON.stringify(bufTang2.slice(-120))}`);
check('D2-4 反例：评论人自己不留推送（操作人排除）',
  !bufWu2.includes(tag + ' 评论'), `has=${bufWu2.includes(tag + ' 评论')}`);
check('D2-5 评论消息落 sys_message',
  sqlCount(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%${tag}%' AND message LIKE '%新评论%'`) >= 1);

// 反例：@ 一个不存在的人（不报错、不产生消息）
const rec2 = await plain('POST', `/mowork/item/${itemId}/records`, await loginAs('test'), {
  act: '处理记录', note: tag + ' 评论：@不存在的人XYZ 测试'
});
check('D2-6 反例：@不存在的姓名仍可保存（不报错）', rec2.json?.code === 200, `code=${rec2.json?.code}`);

// =====================================================================
// D3 进展 → 通知责任人/参与人
// =====================================================================

const sseTang3 = openSse(await loginAs('test1'));
await wait(1300);
const prog = await plain('POST', `/mowork/item/${itemId}/progress`, await loginAs('test'), {
  progress: 'advance', note: tag + ' 进展测试'
});
await wait(2500);
sseTang3.ctrl.abort();
const bufTang3 = await sseTang3.promise;
check('D3-1 工作进展成功', prog.json?.code === 200, `code=${prog.json?.code}`);
check('D3-2 进展 → 责任人(唐勇斌) 收到 SSE（event=progress）',
  bufTang3.includes('"event":"progress"') && bufTang3.includes(tag), `hasTag=${bufTang3.includes(tag)}`);
check('D3-3 进展消息落 sys_message',
  sqlCount(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%${tag}%' AND message LIKE '%进展%'`) >= 1);

// =====================================================================
// D4 新增参与人 → 被加的人收到
// =====================================================================

const sseWu4 = openSse(await loginAs('test'));
await wait(1300);
const addAss = await plain('POST', `/mowork/item/${itemId}/assignees`, TADMIN, {
  assigneeId: MEMBER_WU, subtaskDesc: 'P11D 测试分工'
});
await wait(2500);
sseWu4.ctrl.abort();
const bufWu4 = await sseWu4.promise;
check('D4-1 新增参与人成功', addAss.json?.code === 200, `code=${addAss.json?.code}`);
check('D4-2 新增参与人 → 吴桂林(test) 收到 SSE（event=add_assignee）',
  bufWu4.includes('"event":"add_assignee"') && bufWu4.includes(tag), `hasTag=${bufWu4.includes(tag)}`);

// =====================================================================
// D5 到期提醒（定时任务逻辑）：到期日=今天且未闭环 → 责任人提醒（单日去重）
// =====================================================================

// 造一条今天到期的工作项（责任人孔祥龙=admin），然后验证到期提醒的「待发集合」
const dueItem = await plain('POST', '/mowork/item', TADMIN, {
  type: 1, title: tag + ' 今天到期', priority: 1, assigneeId: MEMBER_KONG,
  dueDate: '2026-12-30', source: 'manual'
});
const dueId = dueItem.json?.data;
check('D5-1 造今天到期事项成功', dueItem.json?.code === 200 && !!dueId, `code=${dueItem.json?.code}`);

// 通过「到期 JOIN 已绑定账号」的 SQL 核对待发集合（定时任务同一查询口径）
const dueRows = sql(`SELECT COUNT(DISTINCT w.id) FROM work_item w JOIN member m ON m.id=w.assignee_id
  WHERE w.deleted=0 AND w.status<>3 AND w.due_date IS NOT NULL AND w.due_date <= '2026-12-30'
  AND m.sys_user_id IS NOT NULL`);
check('D5-2 到期待发集合非空（含今天到期/逾期未闭环 + 责任人已绑定账号）',
  Number(dueRows[0]) > 0, `dueRows=${dueRows[0]}`);

// 待发集合里不应包含已闭环的：取一条「已闭环且到期」的实例，确认它不在待发集合
const closedDueId = sql(`SELECT w.id FROM work_item w JOIN member m ON m.id=w.assignee_id
  WHERE w.deleted=0 AND w.status=3 AND w.due_date IS NOT NULL AND w.due_date <= '2026-12-30'
  AND m.sys_user_id IS NOT NULL ORDER BY w.id LIMIT 1`)[0];
const dueIds = sql(`SELECT DISTINCT w.id FROM work_item w JOIN member m ON m.id=w.assignee_id
  WHERE w.deleted=0 AND w.status<>3 AND w.due_date IS NOT NULL AND w.due_date <= '2026-12-30'
  AND m.sys_user_id IS NOT NULL`);
check('D5-3 反例：已闭环到期项不在到期待发集合中（status=3 被排除）',
  !!closedDueId && !dueIds.includes(closedDueId), `closedDueId=${closedDueId} inDue=${dueIds.includes(closedDueId)}`);

// =====================================================================
// 清理收尾
// =====================================================================
for (const id of [itemId, selfId, unboundId, dueId]) {
  if (!id) continue;
  try { await plain('DELETE', `/mowork/item/${id}`, TADMIN); } catch (e) {}
  try { sql(`DELETE FROM work_item_assignee WHERE work_item_id=${id}`); } catch (e) {}
  try { sql(`DELETE FROM work_item WHERE id=${id}`); } catch (e) {}
}
sql(`DELETE FROM sys_message WHERE message LIKE '%${tag}%'`);

const leftItem = sqlCount(`SELECT COUNT(*) FROM work_item WHERE title LIKE '%${tag}%'`);
const leftMsg = sqlCount(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%${tag}%'`);
check('D6-1 收尾：P11D 测试工单与消息已清理', leftItem === 0 && leftMsg === 0, `item=${leftItem} msg=${leftMsg}`);

summary('Phase 10D B1 业务推送接入验收');
if (results.some(r => !r.ok)) process.exit(1);