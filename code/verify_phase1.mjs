// Phase 1 接口自测：登录（接口加密）→ 单位字典 → 组织树 → 权限反证
// 用法：node verify_phase1.mjs
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';

const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';

function encHeaders() {
  const aesKeyStr = crypto.randomBytes(16).toString('hex'); // 32 字符
  const headerPlain = Buffer.from(aesKeyStr, 'utf8').toString('base64');
  const encryptHeader = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(headerPlain, 'utf8')).toString('base64');
  return { aesKeyStr, encryptHeader };
}

async function encryptedPost(path, body, token) {
  const { aesKeyStr, encryptHeader } = encHeaders();
  const data = Buffer.from(ecb(new TextEncoder().encode(aesKeyStr)).encrypt(new TextEncoder().encode(JSON.stringify(body)))).toString('base64');
  const headers = { 'Content-Type': 'application/json', clientid: CLIENT_ID, 'encrypt-key': encryptHeader };
  if (token) headers.Authorization = 'Bearer ' + token;
  const res = await fetch(BASE + path, { method: 'POST', headers, body: data });
  return { status: res.status, json: await res.json().catch(() => null) };
}

async function plain(method, path, token, body) {
  const headers = { clientid: CLIENT_ID };
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null; try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}

const out = [];
function check(name, cond, detail) {
  out.push(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
}

// 1. 登录 admin
const login = await encryptedPost('/auth/login', {
  username: 'admin', password: 'admin123', grantType: 'password',
  clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: ''
});
check('admin 登录', login.json?.code === 200 && !!login.json?.data?.access_token, JSON.stringify(login.json?.code));
const token = login.json?.data?.access_token;

// 2. 单位字典：列表 / 预置 4 条
let r = await plain('GET', '/mowork/unit/list', token);
const units = r.json?.data || [];
check('单位字典列表（预置 4 条）', r.json?.code === 200 && units.length >= 4, `count=${units.length} codes=${units.map(u => u.code).join(',')}`);

// 3. 新增单位（不改代码）
r = await plain('POST', '/mowork/unit', token, { code: 'test_vendor', name: '测试单位', sort: 99, status: 1, remark: '自测' });
const newUnitId = r.json?.data;
check('新增单位', r.json?.code === 200 && !!newUnitId, `id=${newUnitId}`);

// 4. 新增重复 code 拒绝
r = await plain('POST', '/mowork/unit', token, { code: 'test_vendor', name: '重复', sort: 99 });
check('重复 code 被拒', r.json?.code !== 200, r.json?.msg);

// 5. 内置单位不可删
const builtinId = units.find(u => u.code === 'facility_center')?.id;
r = await plain('DELETE', `/mowork/unit/${builtinId}`, token);
check('内置单位不可删', r.json?.code !== 200, r.json?.msg);

// 6. 停用内置单位（允许）
r = await plain('PUT', '/mowork/unit', token, { id: builtinId, code: 'facility_center', name: '设施中心', status: 0 });
check('内置单位可停用', r.json?.code === 200, r.json?.msg);
r = await plain('PUT', '/mowork/unit', token, { id: builtinId, code: 'facility_center', name: '设施中心', status: 1 });
check('内置单位可恢复启用', r.json?.code === 200, r.json?.msg);

// 7. 组织树 3 级：单位→部门→班组
r = await plain('POST', '/mowork/dept', token, { name: '设施中心（一级）', unitId: builtinId, sort: 1 });
const d1 = r.json?.data;
check('组织树 一级', r.json?.code === 200 && !!d1, `id=${d1}`);
r = await plain('POST', '/mowork/dept', token, { name: '动力运维部（二级）', unitId: builtinId, parentId: d1, sort: 1 });
const d2 = r.json?.data;
check('组织树 二级', r.json?.code === 200 && !!d2, `id=${d2}`);
r = await plain('POST', '/mowork/dept', token, { name: '暖通班组（三级）', unitId: builtinId, parentId: d2, sort: 1 });
const d3 = r.json?.data;
check('组织树 三级', r.json?.code === 200 && !!d3, `id=${d3}`);

// 8. path 正确 / 子树前缀查询
r = await plain('GET', `/mowork/dept/${d3}`, token);
check('三级 path 形如 /一级/二级/三级/', r.json?.data?.path === `/${d1}/${d2}/${d3}/`, r.json?.data?.path);
r = await plain('GET', `/mowork/dept/subtree/${d1}`, token);
const sub = r.json?.data || [];
check('子树 path 前缀查询', r.json?.code === 200 && sub.length === 3 && sub.some(x => x.id === d3), `subtreeCount=${sub.length}`);

// 9. 树形结构可展开
r = await plain('GET', '/mowork/dept/tree', token);
const tree = r.json?.data || [];
const rootNode = tree.find(x => x.id === d1);
const title = rootNode?.children?.[0]?.children?.[0]?.name;
check('树形可展开到第 3 级', !!rootNode && rootNode.children?.length > 0 && title === '暖通班组（三级）', `title=${title}`);

// 10. 跨单位子节点被拒
r = await plain('POST', '/mowork/dept', token, { name: '错误跨单位', unitId: units.find(u => u.code === 'ops_vendor')?.id, parentId: d1 });
check('跨单位子节点被拒', r.json?.code !== 200, r.json?.msg);

// 11. 有子节点不可删
r = await plain('DELETE', `/mowork/dept/${d1}`, token);
check('有子节点不可删', r.json?.code !== 200, r.json?.msg);

// 12. 权限反证：无 token 访问被拒
r = await plain('GET', '/mowork/unit/list', null);
check('无 token 访问被拒', r.status !== 200 || r.json?.code !== 200, `status=${r.status} code=${r.json?.code}`);

// 13. 成员角色能力受限（登录若依自带 ry 账号）
const ryLogin = await encryptedPost('/auth/login', {
  username: 'test1', password: 'admin123', grantType: 'password',
  clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: ''
});
if (ryLogin.json?.code === 200 && ryLogin.json?.data?.access_token) {
  const ryToken = ryLogin.json.data.access_token;
  const ryAdd = await plain('POST', '/mowork/unit', ryToken, { code: 'should_fail', name: '越权单位', sort: 1 });
  check('普通账号新增单位被拒（无权限）', ryAdd.json?.code !== 200, `code=${ryAdd.json?.code} msg=${ryAdd.json?.msg}`);
  const ryList = await plain('GET', '/mowork/unit/list', ryToken);
  check('普通账号查单位列表被拒（无 system:unit:list）', ryList.json?.code !== 200, `code=${ryList.json?.code} msg=${ryList.json?.msg}`);
} else {
  check('普通账号 test1 登录', false, JSON.stringify(ryLogin.json?.msg));
}

// 汇总
const fails = out.filter(x => x.startsWith('FAIL')).length;
console.log(`\n== 合计 ${out.length} 项，FAIL ${fails} 项 ==`);
process.exit(fails ? 1 : 0);