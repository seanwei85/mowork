-- Phase 1 1.4：member 成员表（对应《数据库设计.md》§1）
-- 钉钉通讯录同步落库；dingtalk_userid 唯一（免登主键）；unit_id → dict_unit；dept_id → dept
CREATE TABLE IF NOT EXISTS `member` (
  `id` bigint NOT NULL COMMENT '主键',
  `dingtalk_userid` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '钉钉 userId（免登主键）',
  `unionid` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '钉钉 unionId（待办接口用）',
  `name` varchar(64) COLLATE utf8mb4_general_ci NOT NULL COMMENT '姓名',
  `dept` varchar(128) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '部门（展示文本，钉钉同步）',
  `dept_id` bigint DEFAULT NULL COMMENT '组织树归属（dept.id）',
  `title` varchar(64) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '职位',
  `unit_id` bigint NOT NULL COMMENT '所属单位（dict_unit.id）',
  `role` tinyint NOT NULL DEFAULT '3' COMMENT '1 超管 / 2 管理员 / 3 成员',
  `status` tinyint NOT NULL DEFAULT '1' COMMENT '1 在职 / 0 离职禁用',
  `avatar` varchar(512) COLLATE utf8mb4_general_ci DEFAULT NULL COMMENT '头像',
  `active` tinyint NOT NULL DEFAULT '1' COMMENT '钉钉侧 active 标记 1/0',
  `hired_date` datetime DEFAULT NULL COMMENT '入职时间（钉钉同步）',
  `sys_user_id` bigint DEFAULT NULL COMMENT '关联平台账号 sys_user.user_id（免登匹配）',
  `created_at` datetime DEFAULT NULL COMMENT '创建时间',
  `updated_at` datetime DEFAULT NULL COMMENT '更新时间',
  PRIMARY KEY (`id`),
  UNIQUE KEY `uk_member_dingtalk_userid` (`dingtalk_userid`),
  UNIQUE KEY `uk_member_unionid` (`unionid`),
  KEY `idx_member_unit_id` (`unit_id`),
  KEY `idx_member_dept_id` (`dept_id`),
  KEY `idx_member_role` (`role`),
  KEY `idx_member_sys_user_id` (`sys_user_id`)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_general_ci COMMENT='成员（钉钉通讯录同步）';
