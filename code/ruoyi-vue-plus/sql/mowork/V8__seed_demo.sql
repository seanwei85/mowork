-- =====================================================================
-- Phase 2 · 2.7 演示数据 seed（同原型：10 条事项 + 3 项目 + 5 告警 + 机房/设备/参与人/记录/会议）
-- 幂等：全部 INSERT ... ON DUPLICATE KEY UPDATE 或先删后插的固定 id
-- 成员：取 member 表里前若干条（56 人由钉钉同步而来），按顺序映射为原型角色
-- =====================================================================
SELECT id INTO @u_a FROM member ORDER BY id LIMIT 1 OFFSET 0;
SELECT id INTO @u_b FROM member ORDER BY id LIMIT 1 OFFSET 1;
SELECT id INTO @u_c FROM member ORDER BY id LIMIT 1 OFFSET 2;
SELECT id INTO @u_d FROM member ORDER BY id LIMIT 1 OFFSET 3;
SELECT id INTO @u_e FROM member ORDER BY id LIMIT 1 OFFSET 4;
SELECT id INTO @u_f FROM member ORDER BY id LIMIT 1 OFFSET 5;
SELECT id INTO @u_g FROM member ORDER BY id LIMIT 1 OFFSET 6;

-- 2. site 机房（原型 4 个位置）
-- seed 幂等：site 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `site` (id, dcim_id, name, building, floor, sync_at) VALUES
 (2001, 'DCIM-SITE-A3', 'A栋 3F 主机房', 'A栋', '3F', NOW()),
 (2002, 'DCIM-SITE-B2', 'B栋 2F 电力室', 'B栋', '2F', NOW()),
 (2003, 'DCIM-SITE-C1', 'C栋 1F 主机房', 'C栋', '1F', NOW()),
 (2004, 'DCIM-SITE-C3', 'C栋 3F 主机房', 'C栋', '3F', NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 3. device 设备
-- seed 幂等：device 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `device` (id, dcim_id, site_id, name, type, owner_id, sync_at) VALUES
 (3001, 'DCIM-DEV-CRAH07', 2001, 'CRAH-07', '精密空调', @u_a, NOW()),
 (3002, 'DCIM-DEV-UPS2',   2002, 'UPS-2',   'UPS',      @u_b, NOW()),
 (3003, 'DCIM-DEV-DP31',   2001, 'DP-31 压差传感器', '传感器', @u_c, NOW()),
 (3004, 'DCIM-DEV-PDUC108',2003, 'PDU-C1-08', 'PDU',    @u_d, NOW()),
 (3005, 'DCIM-DEV-CRAH03', 2002, 'CRAH-03', '精密空调', @u_e, NOW()),
 (3006, 'DCIM-DEV-TH22',   2003, 'TH-22 温度传感器', '传感器', @u_f, NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 4. project 项目（原型 3 个）
-- seed 幂等：project 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `project` (id, name, type, budget, owner_id, plan_start, plan_end, progress, status, created_at, updated_at) VALUES
 (4001, 'A栋3F高密机柜扩容改造', 2, 480.00,  @u_a, '2026-11-01', '2027-03-31', 38, 1, NOW(), NOW()),
 (4002, 'B栋 UPS 及配电系统升级', 2, 1260.00, @u_a, '2026-10-15', '2027-02-28', 26, 1, NOW(), NOW()),
 (4003, 'C栋 新建模块化机房（一期）', 1, 3200.00, @u_a, '2026-09-01', '2027-06-30', 18, 1, NOW(), NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 5. project_phase 项目阶段（同原型甘特阶段）
-- seed 幂等：project_phase 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `project_phase` (id, project_id, name, seq, plan_start, plan_end, actual_start, actual_end, progress) VALUES
 (5001, 4001, '方案设计', 1, '2026-11-01', '2026-12-10', '2026-11-01 09:00:00', '2026-12-09 18:00:00', 100),
 (5002, 4001, '施工实施', 2, '2026-12-10', '2027-01-31', '2026-12-10 09:00:00', NULL, 40),
 (5003, 4001, '系统调试', 3, '2027-01-31', '2027-02-28', NULL, NULL, 0),
 (5004, 4001, '验收移交', 4, '2027-02-28', '2027-03-31', NULL, NULL, 0),
 (5005, 4002, '方案设计', 1, '2026-10-15', '2026-11-20', '2026-10-15 09:00:00', '2026-11-19 18:00:00', 100),
 (5006, 4002, '设备采购', 2, '2026-11-20', '2026-12-31', '2026-11-20 09:00:00', NULL, 50),
 (5007, 4002, '安装施工', 3, '2026-12-31', '2027-01-31', NULL, NULL, 0),
 (5008, 4002, '带电割接', 4, '2027-01-31', '2027-02-28', NULL, NULL, 0),
 (5009, 4003, '可研与初设', 1, '2026-09-01', '2026-11-30', '2026-09-01 09:00:00', '2026-11-28 18:00:00', 100),
 (5010, 4003, '土建与装修', 2, '2026-11-30', '2027-03-31', '2026-11-30 09:00:00', NULL, 30),
 (5011, 4003, '机电安装', 3, '2027-03-31', '2027-06-30', NULL, NULL, 0) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 6. work_item 工作项：10 条（同原型：4 工单 + 4 问题 + 2 待办）
-- seed 幂等：work_item 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `work_item` (id, code, type, title, priority, status, site_id, device_id, project_id, assignee_id, created_by, due_date, source, src_ref, dd_status, is_repeat, repeat_unit, repeat_rule, meeting_id, deleted, created_at, updated_at) VALUES
 (6001, 'WO-20261208-004', 3, 'A栋3F 精密空调 CRAH-07 回风温度持续偏高', 1, 1, 2001, 3001, NULL, @u_a, @u_g, '2026-12-08', 'DCIM告警', 'AG-20261208-0911', 1, 0, NULL, NULL, NULL, 0, '2026-12-08 09:11:00', '2026-12-08 09:11:00'),
 (6002, 'WO-20261207-018', 3, 'B栋 2F UPS-2 电池组单体电压偏差超限', 1, 1, 2002, 3002, NULL, @u_b, @u_g, '2026-12-09', 'DCIM告警', 'AG-20261208-0942', 1, 0, NULL, NULL, NULL, 0, '2026-12-08 09:42:00', '2026-12-08 09:42:00'),
 (6003, 'WO-20261206-011', 3, 'C栋 冷通道温度传感器 TH-22 数据跳变', 2, 2, 2003, 3006, NULL, @u_c, @u_g, '2026-12-10', '人工登记', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-06 10:00:00', '2026-12-07 10:00:00'),
 (6004, 'WO-20261206-014', 3, 'C栋 3F 新风口过滤网堵塞', 2, 3, 2004, NULL, NULL, @u_d, @u_g, '2026-12-07', '巡检计划', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-06 14:00:00', '2026-12-07 16:00:00'),
 (6005, 'IS-20261205-003', 2, 'B栋 2F 配电柜 A 路断路器频繁跳闸（质保期内）', 1, 1, 2002, NULL, 4002, @u_e, @u_g, '2026-12-15', '项目拆解', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-05 09:00:00', '2026-12-05 09:00:00'),
 (6006, 'IS-20261204-007', 2, 'A栋 3F 冷通道封闭门安装缝隙超标（施工遗留）', 2, 1, 2001, NULL, 4001, @u_f, @u_g, '2026-12-20', '项目拆解', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-04 09:00:00', '2026-12-04 09:00:00'),
 (6007, 'IS-20261206-015', 2, 'A栋 3F 机柜 PDU 支路负载不均衡', 2, 1, 2001, NULL, 4001, @u_a, @u_g, '2026-12-18', '项目拆解', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-06 11:00:00', '2026-12-06 11:00:00'),
 (6008, 'IS-20261208-009', 2, 'C栋 3F 精密空调冷凝水泵异响', 2, 1, 2004, NULL, NULL, @u_b, @u_g, '2026-12-12', '人工登记', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-08 08:30:00', '2026-12-08 08:30:00'),
 (6009, 'TK-20261207-012', 1, '完成 C栋 机房一期 制冷冗余方案复核', 2, 1, NULL, NULL, 4003, @u_c, @u_g, '2026-12-14', '项目拆解', NULL, 0, 0, NULL, NULL, NULL, 0, '2026-12-07 09:00:00', '2026-12-07 09:00:00'),
 (6010, 'TK-20261208-004', 1, '安排月末备件盘点（A栋 / B栋 / C栋）', 3, 1, NULL, NULL, NULL, @u_d, @u_g, '2026-12-31', '人工登记', NULL, 0, 1, 2, 'md=31', NULL, 0, '2026-12-08 08:00:00', '2026-12-08 08:00:00') ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 7. work_item_assignee 参与人（给 6001 一张 4 人工单，其余单人工单不写）
-- seed 幂等：work_item_assignee 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `work_item_assignee` (id, work_item_id, assignee_id, subtask_desc, status, finished_at, finish_note, created_at, updated_at) VALUES
 (7001, 6001, @u_a, '现场排查 CRAH-07 机组', 3, '2026-12-08 10:20:00', '回风温度 27.8℃，已清理回风滤网、复位冷通道封闭门', NOW(), NOW()),
 (7002, 6001, @u_b, '复核送风温度设定值', 3, '2026-12-08 11:05:00', '设定值 22℃ 正常，已确认非设定漂移', NOW(), NOW()),
 (7003, 6001, @u_c, '核查压缩机运行参数', 2, NULL, NULL, NOW(), NOW()),
 (7004, 6001, @u_d, '检查冷通道封闭门密封', 1, NULL, NULL, NOW(), NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 8. record 处理记录（同原型 6001 的时间线 + 其他几条各 1 条）
-- seed 幂等：record 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `record` (id, work_item_id, type, act, note, operator_id, operator_name, created_at) VALUES
 (8001, 6001, 2, '由 DCIM 告警 AG-0911 自动生成', '回风温度 27.8℃，阈值 26℃，持续 12 分钟', NULL, '系统', '2026-12-08 09:11:00'),
 (8002, 6001, 3, '已推送钉钉待办给 4 名参与人', 'sourceId = WO-20261208-004_a1 ~ a4，各自一条', NULL, '系统', '2026-12-08 09:12:00'),
 (8003, 6001, 1, '接单并到场', '检查发现 3F 冷通道封闭门未关严，已复位', @u_a, '李伟', '2026-12-08 09:40:00'),
 (8004, 6002, 2, '由 DCIM 告警 AG-0942 自动生成', 'UPS-2 电池单体电压 2.08V / 告警线 2.10V', NULL, '系统', '2026-12-08 09:42:00'),
 (8005, 6003, 1, '提交验收', 'TH-22 数据跳变，已换传感器', @u_c, '王强', '2026-12-07 10:00:00'),
 (8006, 6004, 4, '验收通过并销项', '过滤网已清洗', @u_g, '张明', '2026-12-07 16:00:00') ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 9. meeting 会议（原型 5 场，先落 2 场代表性）
-- seed 幂等：meeting 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `meeting` (id, code, title, project_id, host_id, start_at, end_at, location, dingtalk_event_id, x_client_token, dd_sync, created_at, updated_at) VALUES
 (9001, 'ME-20261209-001', 'A栋改造 施工周例会', 4001, @u_g, '2026-12-09 09:30:00', '2026-12-09 11:00:00', 'A栋 3F 会议室', NULL, NULL, 0, NOW(), NOW()),
 (9002, 'ME-20261210-002', 'B栋 UPS 割接方案评审', 4002, @u_g, '2026-12-10 14:00:00', '2026-12-10 16:00:00', 'B栋 2F 会议室', NULL, NULL, 0, NOW(), NOW()),
 (9003, 'ME-20261212-003', 'C栋 机房一期 设计交底', 4003, @u_g, '2026-12-12 10:00:00', '2026-12-12 11:30:00', 'C栋 1F 会议室', NULL, NULL, 0, NOW(), NOW()),
 (9004, 'ME-20261215-004', '月度运维例会', NULL, @u_g, '2026-12-15 09:00:00', '2026-12-15 10:00:00', '综合楼会议室', NULL, NULL, 0, NOW(), NOW()),
 (9005, 'ME-20261205-005', 'A栋 CRAH-07 高温问题专题会', 4001, @u_a, '2026-12-05 15:00:00', '2026-12-05 16:10:00', 'A栋 3F 会议室', NULL, NULL, 0, NOW(), NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 10. meeting_attendee 会议参与人
-- seed 幂等：meeting_attendee 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `meeting_attendee` (id, meeting_id, member_id, status) VALUES
 (10001, 9001, @u_a, 1), (10002, 9001, @u_b, 1), (10003, 9001, @u_c, 1), (10004, 9001, @u_d, 1), (10005, 9001, @u_e, 1),
 (10006, 9002, @u_b, 1), (10007, 9002, @u_d, 1), (10008, 9002, @u_e, 1) ON DUPLICATE KEY UPDATE id=VALUES(id);

-- 11. dcim_alarm DCIM 告警（原型 5 条）
-- seed 幂等：dcim_alarm 不删（含只读触发器），用 INSERT ... ON DUPLICATE KEY UPDATE
INSERT INTO `dcim_alarm` (id, alarm_code, severity, level_name, title, metric, site_id, device_id, alarm_time, status, wo_id, merged_to, created_at) VALUES
 (11001, 'AG-20261208-0911', 1, '紧急', 'CRAH-07 回风温度高', '27.8℃ / 阈值 26℃', 2001, 3001, '2026-12-08 09:11:00', 2, 6001, NULL, NOW()),
 (11002, 'AG-20261208-0942', 1, '紧急', 'UPS-2 电池单体电压低', '2.08V / 告警线 2.10V', 2002, 3002, '2026-12-08 09:42:00', 2, 6002, NULL, NOW()),
 (11003, 'AG-20261208-1008', 2, '重要', 'A栋 3F 冷通道压差异常', '-8Pa / 正常 5~15Pa', 2001, 3003, '2026-12-08 10:08:00', 2, 6001, NULL, NOW()),
 (11004, 'AG-20261208-1035', 2, '重要', 'C栋 PDU 支路负载率偏高', '86% / 告警线 80%', 2003, 3004, '2026-12-08 10:35:00', 1, NULL, NULL, NOW()),
 (11005, 'AG-20261208-1102', 3, '提示', 'B栋 2F 空调滤网压差提示', '运行 2100h', 2002, 3005, '2026-12-08 11:02:00', 1, NULL, NULL, NOW()) ON DUPLICATE KEY UPDATE id=VALUES(id);