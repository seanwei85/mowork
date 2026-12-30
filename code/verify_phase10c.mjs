// Phase 10C「技术收敛 B 批 — B1 SSE 推送 / B2 OSS 附件」验收
// 用法：node verify_phase10c.mjs <dbPassword>
// 口径：逐条断言 + 反例 + 清理收尾（测试广播/附件/里程碑不留）
import { plain, sql, check, results, loginAs, summary } from './verify_phase5_lib.mjs';

const TADMIN = await loginAs('admin');
const TTEST = await loginAs('test');

const BASE = 'http://127.0.0.1:8080';
const CLIENT = 'e5cd7e4891bf95d1d19206ce24a7b32e';

// 辅助：建立 SSE 连接并收集事件（最多等 ms）
async function sseCollect(headers, ms) {
  const ctrl = new AbortController();
  const timer = setTimeout(() => ctrl.abort(), ms);
  const out = { status: 0, ct: '', buf: '' };
  try {
    const res = await fetch(BASE + '/resource/message', { headers, signal: ctrl.signal });
    out.status = res.status;
    out.ct = res.headers.get('content-type') || '';
    const reader = res.body.getReader();
    const dec = new TextDecoder();
    try {
      while (true) {
        const { done, value } = await reader.read();
        if (done) break;
        out.buf += dec.decode(value, { stream: true });
      }
    } catch (e) { /* abort 正常 */ }
  } catch (e) { out.err = e.name + ':' + e.message; }
  clearTimeout(timer);
  return out;
}

// =====================================================================
// B1 SSE 推送
// =====================================================================

// B1-1 SSE 端点存在、鉴权后 200 text/event-stream
const sse = await sseCollect({ Authorization: 'Bearer ' + TADMIN, clientid: CLIENT }, 2500);
check('B1-1 /resource/message 鉴权后返回 text/event-stream（200）',
  sse.status === 200 && (sse.ct || '').includes('text/event-stream'), `status=${sse.status} ct=${sse.ct}`);

// B1-2 未登录访问 SSE 被拒（不是白名单）
const sseNoAuth = await sseCollect({ clientid: CLIENT }, 2500);
check('B1-2 未登录访问 /resource/message 被拒（401/非 200 text/event-stream）',
  !(sseNoAuth.status === 200 && (sseNoAuth.ct || '').includes('text/event-stream')),
  `status=${sseNoAuth.status} ct=${sseNoAuth.ct}`);

// B1-3 连接即收 connected 事件（SSE 链路已建立）
check('B1-3 SSE 建连即收到 connected 事件', sse.buf.includes(':connected') || sse.buf.includes('connected'), `buf=${JSON.stringify(sse.buf.slice(0, 80))}`);

// B1-4 发广播 → SSE 实时收到（不用刷新）
const A = TADMIN;
const sseCtrl = new AbortController();
const sseP = (async () => {
  let buf = '';
  try {
    const res = await fetch(BASE + '/resource/message', { headers: { Authorization: 'Bearer ' + A, clientid: CLIENT }, signal: sseCtrl.signal });
    const reader = res.body.getReader(); const dec = new TextDecoder();
    try { while (true) { const { done, value } = await reader.read(); if (done) break; buf += dec.decode(value, { stream: true }); } } catch (e) {}
  } catch (e) {}
  return buf;
})();
await new Promise(r => setTimeout(r, 1300));
const bc = await plain('POST', '/mowork/broadcast', TADMIN, { title: 'P11T SSE测试', content: 'SSE push test P11T', scope: 'all', pinned: 0, validDays: 1 });
await new Promise(r => setTimeout(r, 3500));
sseCtrl.abort();
const sseBuf = await sseP;
check('B1-4 发广播后 SSE 实时收到该广播（含 P11T 与 type=notice）',
  sseBuf.includes('P11T') && sseBuf.includes('"type":"notice"'), `hasP11T=${sseBuf.includes('P11T')} tail=${JSON.stringify(sseBuf.slice(-200))}`);
check('B1-5 SSE 广播事件 data 含 broadcastId/scope/noticeId/path',
  /"broadcastId"/.test(sseBuf) && /"scope":"all"/.test(sseBuf) && /"noticeId"/.test(sseBuf) && sseBuf.includes('/mowork/workspace'),
  `tail=${JSON.stringify(sseBuf.slice(-200))}`);

// B1-6 广播同时落 sys_message（消息盒子可读，断线后重新进站不丢）
check('B1-6 广播已落 sys_message（断线重连能补到消息盒子）',
  sql(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%P11T SSE测试%'`) !== '0', 'sys_message 有 P11T 行');

// =====================================================================
// B2 OSS 附件（moto S3 @127.0.0.1:9000）
// =====================================================================

// B2-1 OSS 配置已是启用态（sys_oss_config 有 status=Y）
const ossCfgCount = sql(`SELECT COUNT(*) FROM sys_oss_config WHERE status='Y'`);
check('B2-1 sys_oss_config 有启用默认配置（status=Y）', Number(ossCfgCount) >= 1, `count=${ossCfgCount}`);

// B2-2 上传文件 → 200 + 返回 url/ossId
const fd = new FormData();
fd.append('file', new Blob(['P11T OSS upload test'], { type: 'text/plain' }), 'p11t-oss.txt');
const upRes = await fetch(BASE + '/resource/oss/upload', { method: 'POST', headers: { Authorization: 'Bearer ' + TADMIN, clientid: CLIENT }, body: fd });
const upJson = await upRes.json();
const ossId = upJson?.data?.ossId;
check('B2-2 /resource/oss/upload 上传成功（code=200，返回 ossId/url）',
  upJson?.code === 200 && !!ossId && !!upJson?.data?.url, `code=${upJson?.code} ossId=${ossId} url=${(upJson?.data?.url || '').slice(0, 60)}`);

// B2-3 上传落 sys_oss 记录（ossId 可查）
const ossRow = sql(`SELECT oss_id, original_name, url FROM sys_oss WHERE oss_id=${ossId}`)[0] || '';
check('B2-3 sys_oss 落记录（original_name=p11t-oss.txt）', ossRow.includes('p11t-oss.txt'), `row=${ossRow}`);

// B2-4 下载回读（内容一致）
const dl = await fetch(`${BASE}/resource/oss/download/${ossId}`, { headers: { Authorization: 'Bearer ' + TADMIN, clientid: CLIENT } });
const dlText = await dl.text();
check('B2-4 /resource/oss/download/{ossId} 回读内容一致', dl.status === 200 && dlText === 'P11T OSS upload test', `status=${dl.status} text=${dlText.slice(0, 30)}`);

// B2-5 里程碑 attachments 可保存：建一条带附件的 milestone → DB 有 attachments
const msRes = await plain('POST', '/mowork/milestone', TADMIN, {
  eventDate: '2026-12-30', type: 'milestone', level: 'normal', title: 'P11T 附件测试大事记', content: '带附件', attachments: String(ossId)
});
const msId = msRes.json?.data;
check('B2-5 新建大事记带 attachments（attachments=ossId）成功', msRes.json?.code === 200 && !!msId, `code=${msRes.json?.code} id=${msId} msg=${(msRes.json?.msg || '').slice(0, 40)}`);
const msRow = sql(`SELECT id, attachments FROM milestone WHERE id=${msId}`)[0] || '';
check('B2-6 milestone.attachments 已落库（含该 ossId）', msRow.includes(String(ossId)), `row=${msRow}`);

// B2-7 读取大事记列表，attachments 回传
const listRes = await plain('GET', `/mowork/milestone/list?year=2026`, TADMIN);
const msVo = (listRes.json?.data || []).find(x => String(x.id) === String(msId));
check('B2-7 大事记列表回传 attachments', !!msVo && String(msVo.attachments || '').includes(String(ossId)), `att=${msVo?.attachments}`);

// B2-8 反例：空附件 → 不报错、attachments 为空
const msRes2 = await plain('POST', '/mowork/milestone', TADMIN, { eventDate: '2026-12-30', type: 'milestone', level: 'normal', title: 'P11T 无附件大事记', content: '无附件', attachments: '' });
const msId2 = msRes2.json?.data;
check('B2-8 无附件大事记仍可保存（attachments 空）', msRes2.json?.code === 200 && !!msId2, `code=${msRes2.json?.code}`);
const msRow2 = sql(`SELECT attachments FROM milestone WHERE id=${msId2}`)[0];
check('B2-9 无附件时 attachments 为空（NULL/空）', msRow2 === 'NULL' || msRow2 === '', `val=${msRow2}`);

// =====================================================================
// 清理收尾（删测试广播/公告/消息/里程碑/oss）
// =====================================================================
const bcId = bc.json?.data;
if (bcId) { try { await plain('PUT', `/mowork/broadcast/${bcId}/revoke`, TADMIN); } catch (e) {} }
sql(`DELETE FROM sys_notice WHERE notice_title LIKE '%P11T SSE测试%'`);
sql(`DELETE FROM sys_message WHERE message LIKE '%P11T SSE测试%'`);
sql(`DELETE FROM broadcast WHERE title LIKE '%P11T SSE测试%'`);
if (msId) sql(`DELETE FROM milestone WHERE id=${msId}`);
if (msId2) sql(`DELETE FROM milestone WHERE id=${msId2}`);
if (ossId) {
  try { await plain('DELETE', `/resource/oss/${ossId}`, TADMIN); } catch (e) {}
  sql(`DELETE FROM sys_oss WHERE oss_id=${ossId}`);
}

// B1-7 清理后无 P11T 残留
const leftMsg = sql(`SELECT COUNT(*) FROM sys_message WHERE message LIKE '%P11T SSE测试%'`);
const leftNotice = sql(`SELECT COUNT(*) FROM sys_notice WHERE notice_title LIKE '%P11T SSE测试%'`);
check('B1-7 收尾：P11T 测试广播/公告/消息 已清理', Number(leftMsg[0]) === 0 && Number(leftNotice[0]) === 0, `msg=${leftMsg[0]} notice=${leftNotice[0]}`);

summary();