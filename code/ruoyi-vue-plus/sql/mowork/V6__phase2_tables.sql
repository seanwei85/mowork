-- =====================================================================
-- Phase 2 数据模型：补建缺失 16 张核心表（dict_unit / dept / member 已在 V1/V3 建）
-- 对应《数据库设计.md》§2~§15.4；共 19 张 = 3 已有 + 16 本脚本
-- 约定：id 由应用侧雪花生成（与 dict_unit/dept 一致，不设 AUTO_INCREMENT）
-- =====================================================================

-- 2. site 机房（DCIM 只读）
CREATE TABLE IF NOT EXISTS `site` (
  `id` bigint NOT NULL,
  `dcim_id` varchar(64) NOT NULL COMMENT 'DCIM 侧机房编号',
  `name` varchar(128) NOT NULL COMMENT '机房名',
  `building` varchar(64) DEFAULT NULL COMMENT '楼栋',
  `floor` varchar(16) DEFAULT NULL COMMENT '楼层',
  `sync_at` datetime DEFAULT NULL COMMENT '最近同步时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_site_dcim_id` (`dcim_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='机房（DCIM 只读镜像）';

-- 3. device 设备（DCIM 只读）
CREATE TABLE IF NOT EXISTS `device` (
  `id` bigint NOT NULL,
  `dcim_id` varchar(64) NOT NULL COMMENT 'DCIM 侧设备编号',
  `site_id` bigint DEFAULT NULL COMMENT '归属机房',
  `name` varchar(128) NOT NULL COMMENT '设备名',
  `type` varchar(64) DEFAULT NULL COMMENT '设备类型',
  `model` varchar(64) DEFAULT NULL COMMENT '型号',
  `owner_id` bigint DEFAULT NULL COMMENT '责任人',
  `sync_at` datetime DEFAULT NULL COMMENT '最近同步时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_device_dcim_id` (`dcim_id`),
  KEY `idx_device_site_id` (`site_id`),
  KEY `idx_device_owner_id` (`owner_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='设备（DCIM 只读镜像）';

-- 4. project 项目
CREATE TABLE IF NOT EXISTS `project` (
  `id` bigint NOT NULL,
  `name` varchar(200) NOT NULL COMMENT '项目名',
  `type` tinyint NOT NULL COMMENT '1 新建 / 2 改造',
  `budget` decimal(14,2) DEFAULT NULL COMMENT '预算（万元）',
  `owner_id` bigint NOT NULL COMMENT '项目负责人 member.id',
  `plan_start` date DEFAULT NULL COMMENT '计划开始',
  `plan_end` date DEFAULT NULL COMMENT '计划结束',
  `progress` tinyint DEFAULT '0' COMMENT '总进度 %（由阶段汇总）',
  `status` tinyint DEFAULT '1' COMMENT '1 在建 / 2 已完工 / 0 暂停',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_project_owner_id` (`owner_id`),
  KEY `idx_project_status` (`status`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='项目';

-- 5. project_phase 项目阶段
CREATE TABLE IF NOT EXISTS `project_phase` (
  `id` bigint NOT NULL,
  `project_id` bigint NOT NULL COMMENT '所属项目',
  `name` varchar(64) NOT NULL COMMENT '阶段名',
  `seq` int DEFAULT '0' COMMENT '顺序号',
  `plan_start` date DEFAULT NULL,
  `plan_end` date DEFAULT NULL,
  `actual_start` datetime DEFAULT NULL,
  `actual_end` datetime DEFAULT NULL,
  `progress` tinyint DEFAULT '0' COMMENT '阶段进度 %',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_project_phase_seq` (`project_id`, `seq`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='项目阶段';

-- 6. work_item 工作项（核心：待办/问题/工单三合一）
CREATE TABLE IF NOT EXISTS `work_item` (
  `id` bigint NOT NULL,
  `code` varchar(32) NOT NULL COMMENT '编号 WO-/IS-/TK-',
  `type` tinyint NOT NULL COMMENT '1 待办 / 2 问题 / 3 工单',
  `title` varchar(300) NOT NULL COMMENT '事项描述',
  `priority` tinyint DEFAULT '2' COMMENT '1 高 / 2 中 / 3 低',
  `status` tinyint DEFAULT '1' COMMENT '1 在办 / 2 待验收 / 3 已闭环',
  `site_id` bigint DEFAULT NULL COMMENT '所属机房',
  `device_id` bigint DEFAULT NULL COMMENT '关联设备',
  `project_id` bigint DEFAULT NULL COMMENT '所属项目（日常运维为空）',
  `assignee_id` bigint NOT NULL COMMENT '责任人',
  `created_by` bigint DEFAULT NULL COMMENT '派单人（业务树口径）',
  `due_date` date DEFAULT NULL COMMENT '截止日',
  `source` varchar(32) DEFAULT NULL COMMENT '来源',
  `src_ref` varchar(64) DEFAULT NULL COMMENT '来源引用（告警号）',
  `dd_status` tinyint DEFAULT '0' COMMENT '钉钉推送 0 未推 / 1 已推 / 2 失败',
  `is_repeat` tinyint DEFAULT '0' COMMENT '是否周期 0 否 / 1 是（列名避开 MySQL 保留字 repeat）',
  `repeat_unit` tinyint DEFAULT NULL COMMENT '1 周 / 2 月 / 3 季度 / 4 半年',
  `repeat_rule` varchar(32) DEFAULT NULL COMMENT '周期规则',
  `meeting_id` bigint DEFAULT NULL COMMENT '由会议决议产生时回引',
  `deleted` tinyint DEFAULT '0' COMMENT '软删除',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_work_item_code` (`code`),
  KEY `idx_work_item_status_assignee` (`status`, `assignee_id`),
  KEY `idx_work_item_project_id` (`project_id`),
  KEY `idx_work_item_type` (`type`),
  KEY `idx_work_item_due_date` (`due_date`),
  KEY `idx_work_item_meeting_id` (`meeting_id`),
  KEY `idx_work_item_created_by` (`created_by`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工作项（待办/问题/工单三合一）';

-- 7. work_item_assignee 工单参与人（多人协作）
CREATE TABLE IF NOT EXISTS `work_item_assignee` (
  `id` bigint NOT NULL,
  `work_item_id` bigint NOT NULL COMMENT '所属工单',
  `assignee_id` bigint NOT NULL COMMENT '参与人 member.id',
  `subtask_desc` varchar(200) DEFAULT NULL COMMENT '分工说明',
  `status` tinyint DEFAULT '1' COMMENT '1 待处理 / 2 处理中 / 3 已完成',
  `finished_at` datetime DEFAULT NULL,
  `finish_note` text,
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_work_item_assignee` (`work_item_id`, `assignee_id`),
  KEY `idx_assignee_id` (`assignee_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工单参与人（多人协作）';

-- 8. record 处理记录（只追加）
CREATE TABLE IF NOT EXISTS `record` (
  `id` bigint NOT NULL,
  `work_item_id` bigint NOT NULL COMMENT '所属工作项',
  `type` tinyint DEFAULT '1' COMMENT '1 记录 / 2 状态变更 / 3 推送 / 4 验收',
  `act` varchar(200) NOT NULL COMMENT '动作',
  `note` text,
  `operator_id` bigint DEFAULT NULL COMMENT '操作人 member.id',
  `operator_name` varchar(64) DEFAULT NULL COMMENT '操作人姓名快照',
  `created_at` datetime NOT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_record_work_item_id` (`work_item_id`),
  KEY `idx_record_created_at` (`created_at`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='处理记录（只追加）';

-- 9. meeting 会议
CREATE TABLE IF NOT EXISTS `meeting` (
  `id` bigint NOT NULL,
  `code` varchar(32) NOT NULL COMMENT '会议号 ME-',
  `title` varchar(200) NOT NULL COMMENT '会议主题',
  `project_id` bigint DEFAULT NULL COMMENT '关联项目',
  `host_id` bigint NOT NULL COMMENT '主持人 member.id',
  `start_at` datetime NOT NULL COMMENT '开始时间',
  `end_at` datetime NOT NULL COMMENT '结束时间',
  `location` varchar(200) DEFAULT NULL COMMENT '地点',
  `dingtalk_event_id` varchar(64) DEFAULT NULL COMMENT '钉钉日程事件 ID',
  `x_client_token` varchar(64) DEFAULT NULL COMMENT '钉钉幂等 token',
  `dd_sync` tinyint DEFAULT '0' COMMENT '0 未同步 / 1 已同步 / 2 失败',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_meeting_code` (`code`),
  KEY `idx_meeting_project_id` (`project_id`),
  KEY `idx_meeting_host_id` (`host_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='会议';

-- 10. meeting_attendee 会议参与人
CREATE TABLE IF NOT EXISTS `meeting_attendee` (
  `id` bigint NOT NULL,
  `meeting_id` bigint NOT NULL COMMENT '会议',
  `member_id` bigint NOT NULL COMMENT '参与人',
  `status` tinyint DEFAULT '1' COMMENT '1 待参加 / 2 已参加 / 3 已取消',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_meeting_attendee` (`meeting_id`, `member_id`),
  KEY `idx_meeting_attendee_member` (`member_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='会议参与人';

-- 11. dcim_alarm DCIM 告警镜像
CREATE TABLE IF NOT EXISTS `dcim_alarm` (
  `id` bigint NOT NULL,
  `alarm_code` varchar(64) NOT NULL COMMENT '告警号 AG-',
  `severity` tinyint DEFAULT NULL COMMENT '1 紧急 / 2 重要 / 3 提示',
  `level_name` varchar(16) DEFAULT NULL COMMENT '级别名',
  `title` varchar(200) NOT NULL COMMENT '告警标题',
  `metric` varchar(100) DEFAULT NULL COMMENT '实测值/阈值',
  `site_id` bigint DEFAULT NULL COMMENT '匹配到的机房',
  `device_id` bigint DEFAULT NULL COMMENT '匹配到的设备',
  `alarm_time` datetime DEFAULT NULL COMMENT '告警时间',
  `status` tinyint DEFAULT '1' COMMENT '1 待处理 / 2 已转工单 / 3 已合并 / 4 已恢复',
  `wo_id` bigint DEFAULT NULL COMMENT '转化出的工单',
  `merged_to` varchar(64) DEFAULT NULL COMMENT '合并目标告警号',
  `created_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_dcim_alarm_code` (`alarm_code`),
  KEY `idx_dcim_alarm_severity` (`severity`),
  KEY `idx_dcim_alarm_status` (`status`),
  KEY `idx_dcim_alarm_site_id` (`site_id`),
  KEY `idx_dcim_alarm_device_id` (`device_id`),
  KEY `idx_dcim_alarm_time` (`alarm_time`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='DCIM 告警镜像';

-- 12. integration_log 集成日志
CREATE TABLE IF NOT EXISTS `integration_log` (
  `id` bigint NOT NULL,
  `channel` varchar(16) DEFAULT NULL COMMENT 'todo / calendar / message / dcim',
  `biz_type` varchar(32) DEFAULT NULL COMMENT 'work_item / meeting / alarm',
  `biz_id` bigint DEFAULT NULL,
  `biz_code` varchar(64) DEFAULT NULL COMMENT '业务编号',
  `receiver` varchar(200) DEFAULT NULL COMMENT '接收人',
  `result` varchar(8) DEFAULT NULL COMMENT 'success / fail / merged',
  `err_code` varchar(32) DEFAULT NULL COMMENT '错误码',
  `err_msg` varchar(300) DEFAULT NULL COMMENT '错误详情',
  `created_at` datetime DEFAULT NULL COMMENT '调用时间',
  PRIMARY KEY (`id`),
  KEY `idx_integration_log_created_at` (`created_at`),
  KEY `idx_integration_log_result` (`result`),
  KEY `idx_integration_log_channel` (`channel`),
  KEY `idx_integration_log_biz_code` (`biz_code`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='集成日志';

-- 15.1 log_entry 工作日志条目
CREATE TABLE IF NOT EXISTS `log_entry` (
  `id` bigint NOT NULL,
  `owner_id` bigint NOT NULL COMMENT '归属人 member.id',
  `log_date` date NOT NULL COMMENT '日志日期',
  `source` varchar(8) NOT NULL COMMENT 'auto / manual',
  `work_item_id` bigint DEFAULT NULL COMMENT '关联事项（auto 必带）',
  `title` varchar(200) NOT NULL COMMENT '标题',
  `content` text,
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_log_entry` (`owner_id`, `log_date`, `source`, `work_item_id`),
  KEY `idx_log_entry_owner_id` (`owner_id`),
  KEY `idx_log_entry_log_date` (`log_date`),
  KEY `idx_log_entry_work_item_id` (`work_item_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工作日志条目';

-- 15.2 log_summary 工作日志总结
CREATE TABLE IF NOT EXISTS `log_summary` (
  `id` bigint NOT NULL,
  `owner_id` bigint NOT NULL COMMENT '归属人（个人）',
  `kind` varchar(8) NOT NULL COMMENT 'day / week / month',
  `period_key` varchar(32) NOT NULL COMMENT '周期键',
  `content` text NOT NULL COMMENT '总结正文（Markdown）',
  `revision` int DEFAULT '1' COMMENT '修订版本号，每次保存 +1',
  `generated_by` varchar(8) DEFAULT 'rule' COMMENT 'rule / llm',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_log_summary` (`owner_id`, `kind`, `period_key`, `revision`),
  KEY `idx_log_summary_owner_id` (`owner_id`),
  KEY `idx_log_summary_period_key` (`period_key`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='工作日志总结';

-- 15.3 llm_config 大模型配置（api_key 仅后端存）
CREATE TABLE IF NOT EXISTS `llm_config` (
  `id` bigint NOT NULL,
  `owner_id` bigint DEFAULT NULL COMMENT '归属人；全局配置可空',
  `scope` varchar(8) DEFAULT 'personal' COMMENT 'personal / global',
  `enabled` tinyint DEFAULT '0' COMMENT '是否启用大模型生成',
  `provider` varchar(32) DEFAULT NULL COMMENT '提供商',
  `base_url` varchar(255) DEFAULT NULL COMMENT '接口地址',
  `model` varchar(128) DEFAULT NULL COMMENT '模型名',
  `api_key` varchar(255) DEFAULT NULL COMMENT '密钥（仅后端存）',
  `timeout_sec` int DEFAULT '30' COMMENT '超时秒数',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_llm_config_owner_id` (`owner_id`),
  KEY `idx_llm_config_scope` (`scope`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='大模型配置（用户自配）';

-- 15.4 milestone 大事记
CREATE TABLE IF NOT EXISTS `milestone` (
  `id` bigint NOT NULL,
  `year` int NOT NULL COMMENT '年度',
  `event_date` date NOT NULL COMMENT '发生日期',
  `type` varchar(16) NOT NULL COMMENT 'milestone/launch/alarm/incident/policy/external',
  `level` varchar(8) NOT NULL DEFAULT 'normal' COMMENT 'major/important/normal',
  `title` varchar(200) NOT NULL COMMENT '标题',
  `content` text,
  `source` varchar(8) NOT NULL COMMENT 'auto / manual',
  `ref_key` varchar(64) DEFAULT NULL COMMENT 'auto 去重键（事项号/项目号/告警号）',
  `work_item_id` bigint DEFAULT NULL,
  `project_id` bigint DEFAULT NULL,
  `alarm_id` bigint DEFAULT NULL,
  `attachments` json DEFAULT NULL COMMENT '佐证附件',
  `created_by` bigint DEFAULT NULL COMMENT '创建人',
  `created_at` datetime DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  `deleted` tinyint DEFAULT '0',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_milestone` (`source`, `ref_key`, `year`),
  KEY `idx_milestone_year` (`year`),
  KEY `idx_milestone_event_date` (`event_date`),
  KEY `idx_milestone_type` (`type`),
  KEY `idx_milestone_level` (`level`),
  KEY `idx_milestone_work_item_id` (`work_item_id`),
  KEY `idx_milestone_project_id` (`project_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='大事记';

-- 15.4 milestone_rule 大事记收录门槛
CREATE TABLE IF NOT EXISTS `milestone_rule` (
  `id` bigint NOT NULL,
  `type` varchar(16) NOT NULL COMMENT '规则所属类型',
  `condition` json NOT NULL COMMENT '触发条件',
  `enabled` tinyint DEFAULT '1',
  `remark` varchar(200) DEFAULT NULL,
  `updated_at` datetime DEFAULT NULL,
  PRIMARY KEY (`id`),
  KEY `idx_milestone_rule_type` (`type`),
  KEY `idx_milestone_rule_enabled` (`enabled`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='大事记收录门槛';