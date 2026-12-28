// Phase 5 验收公共库：加密登录 / 明文请求 / SQL / 检查器
import { ecb } from './plus-ui/node_modules/@noble/ciphers/aes.js';
import crypto from 'node:crypto';
import { execFileSync } from 'node:child_process';

export const isWin = process.platform === 'win32';
export const DB = {
  host: '127.0.0.1', port: 3306, user: 'root',
  pass: process.argv[2] || process.env.MOWORK_DB_PASS || 'Mowork@2026',
  db: 'mowork',
  exe: isWin ? 'D:/WorkBuddy/_runtime/mysql-8.0.29-winx64/bin/mysql.exe' : 'mysql'
};
export const BASE = process.env.MOWORK_BASE || 'http://127.0.0.1:8080';
export const CLIENT_ID = 'e5cd7e4891bf95d1d19206ce24a7b32e';
const PUB = 'MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQDvEDuRIOM3oZPWj9Ukoc5pQklR4PFH6/clnjeFqjDLIgDyQvjxhgqAZQA+E9eD6qu6FsXPmK8djcL+nh3cFHz4pX473jDvO3Sve+8yL3VRQ0n2pRgQ2a01MJsy+WwTZCBYWf0VnLRIvANUoWQgy9vz94q7Va44dg7A1/3ICf+xAwIDAQAB';
const pem = '-----BEGIN PUBLIC KEY-----\n' + PUB.match(/.{1,64}/g).join('\n') + '\n-----END PUBLIC KEY-----';

export function encHeaders() {
  const aesKeyStr = crypto.randomBytes(16).toString('hex');
  const headerPlain = Buffer.from(aesKeyStr, 'utf8').toString('base64');
  const encryptHeader = crypto.publicEncrypt({ key: pem, padding: crypto.constants.RSA_PKCS1_PADDING }, Buffer.from(headerPlain, 'utf8')).toString('base64');
  return { aesKeyStr, encryptHeader };
}
export async function encryptedPost(path, body) {
  const { aesKeyStr, encryptHeader } = encHeaders();
  const data = Buffer.from(ecb(new TextEncoder().encode(aesKeyStr)).encrypt(new TextEncoder().encode(JSON.stringify(body)))).toString('base64');
  const headers = { 'Content-Type': 'application/json', clientid: CLIENT_ID, 'encrypt-key': encryptHeader };
  const res = await fetch(BASE + path, { method: 'POST', headers, body: data });
  return { status: res.status, json: await res.json().catch(() => null) };
}
export async function plain(method, path, token, body) {
  const headers = { clientid: CLIENT_ID };
  if (token) headers.Authorization = 'Bearer ' + token;
  if (body !== undefined) headers['Content-Type'] = 'application/json';
  const res = await fetch(BASE + path, { method, headers, body: body === undefined ? undefined : JSON.stringify(body) });
  const text = await res.text();
  let json = null; try { json = JSON.parse(text); } catch {}
  return { status: res.status, json, text };
}
export function sql(q) {
  const out = execFileSync(DB.exe, ['-h', DB.host, '-P', String(DB.port), '-u', DB.user, '-p' + DB.pass,
    '--default-character-set=utf8mb4', '-N', '-B', DB.db, '-e', q], { encoding: 'utf8' });
  return out.trim().split('\n').filter(Boolean);
}
export function sqlTry(q) {
  try {
    const out = execFileSync(DB.exe, ['-h', DB.host, '-P', String(DB.port), '-u', DB.user, '-p' + DB.pass,
      '--default-character-set=utf8mb4', '-N', '-B', DB.db, '-e', q], { encoding: 'utf8', stdio: ['pipe', 'pipe', 'pipe'] });
    return { ok: true, out: out.trim() };
  } catch (e) {
    return { ok: false, err: String(e.stderr || e.message || '') };
  }
}
export const results = [];
export function check(name, cond, detail) {
  results.push({ name, ok: !!cond, detail: detail || '' });
  console.log(`${cond ? 'PASS' : 'FAIL'}  ${name}${detail ? '  | ' + detail : ''}`);
}
export async function loginAs(u, pass = 'admin123') {
  const r = await encryptedPost('/auth/login', { username: u, password: pass, grantType: 'password', clientId: CLIENT_ID, tenantId: '000000', code: '', uuid: '' });
  return r.json?.data?.access_token;
}
export function summary(tag) {
  const pass = results.filter(r => r.ok).length;
  const fail = results.length - pass;
  console.log(`\n===== ${tag}: ${pass} PASS / ${fail} FAIL / ${results.length} 项 =====`);
  return fail === 0;
}