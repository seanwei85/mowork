-- V17__phase10_broadcast_notice.sql
-- Phase 10 A1：广播 Broadcast 收敛到若依「通知公告 sys_notice + 消息盒子 sys_message」
--
-- 做法（保留 Mowork 特有语义，不丢需求 §12 的 跑马灯/有效期/范围/置顶/撤回）：
--   1. broadcast 新增 notice_id 关联列（指向 sys_notice.notice_id）
--   2. 以后发广播：先插 sys_notice（公告主体，写 sys_notice.notice_title/notice_content）→ 再插 broadcast（跑马灯属性）→ 走 MessageService 推送（SSE）
--   3. 撤回广播 = sys_notice.status='1'（关闭）+ broadcast.status=0
--   4. 历史数据：broadcast 里 notice_id 为空的行，回填一条 sys_notice

ALTER TABLE broadcast ADD COLUMN notice_id BIGINT NULL COMMENT '关联 sys_notice.notice_id（Phase10 A1：公告主体在 sys_notice）' AFTER id;
CREATE INDEX idx_broadcast_notice ON broadcast (notice_id);

-- 回填历史广播（当前 0 行；有数据时每条生成一条公告）
-- sys_notice.notice_id 为雪花，这里用 broadcast.id + 固定段错位生成，避免冲突：1761900000000000000 + id
INSERT INTO sys_notice (notice_id, notice_title, notice_type, notice_content, status, create_dept, create_by, create_time, update_by, update_time, remark)
SELECT 1761900000000000000 + b.id, LEFT(b.title, 50), '2', b.content,
       CASE WHEN b.status = 1 THEN '0' ELSE '1' END,
       103, 1, b.created_at, 1, b.updated_at, 'Phase10 A1 广播回填'
FROM broadcast b
WHERE b.notice_id IS NULL
  AND NOT EXISTS (SELECT 1 FROM sys_notice n WHERE n.notice_id = 1761900000000000000 + b.id);

UPDATE broadcast b
JOIN sys_notice n ON n.notice_id = 1761900000000000000 + b.id
SET b.notice_id = n.notice_id
WHERE b.notice_id IS NULL;