-- Mowork · Phase 1 · 单位字典 + 组织树（对应《数据库设计.md》§13 / §14）
-- 字符集 utf8mb4；菜单权限走系统接口插入，本文件只建业务表

CREATE TABLE IF NOT EXISTS dict_unit (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  code        VARCHAR(32)  NOT NULL                COMMENT '编码，唯一',
  name        VARCHAR(64)  NOT NULL                COMMENT '名称',
  sort        INT          NOT NULL DEFAULT 0      COMMENT '排序',
  status      TINYINT      NOT NULL DEFAULT 1      COMMENT '1 启用 / 0 停用',
  is_builtin  TINYINT      NOT NULL DEFAULT 0      COMMENT '1 内置 4 类（不可删）/ 0 新增',
  remark      VARCHAR(200)          DEFAULT NULL   COMMENT '说明',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  UNIQUE KEY uk_code (code),
  KEY idx_status (status),
  KEY idx_sort (sort)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='单位字典（4 类可扩展）';

CREATE TABLE IF NOT EXISTS dept (
  id          BIGINT       NOT NULL AUTO_INCREMENT COMMENT '主键',
  parent_id   BIGINT                DEFAULT NULL   COMMENT '上级节点；顶层为 NULL',
  unit_id     BIGINT       NOT NULL                COMMENT '所属单位 FK -> dict_unit.id',
  name        VARCHAR(128) NOT NULL                COMMENT '部门/班组名',
  leader_id   BIGINT                DEFAULT NULL   COMMENT '组长/负责人 FK -> member.id（Phase 1 暂不建 member 表，先可为空）',
  path        VARCHAR(512)          DEFAULT NULL   COMMENT '物化路径，如 /1/5/12/；子树查询用 LIKE 前缀',
  sort        INT          NOT NULL DEFAULT 0      COMMENT '排序',
  status      TINYINT      NOT NULL DEFAULT 1      COMMENT '1 启用 / 0 停用',
  created_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at  DATETIME     NOT NULL DEFAULT CURRENT_TIMESTAMP ON UPDATE CURRENT_TIMESTAMP,
  PRIMARY KEY (id),
  KEY idx_parent (parent_id),
  KEY idx_unit (unit_id),
  KEY idx_leader (leader_id),
  KEY idx_path (path)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COMMENT='组织树（单位 -> 部门/班组，自关联）';

-- 预置 4 类单位（走 code 唯一键，可重复执行）
INSERT INTO dict_unit (code, name, sort, status, is_builtin) VALUES
  ('facility_center',     '设施中心', 1, 1, 1),
  ('ops_vendor',          '运维单位', 2, 1, 1),
  ('warranty_vendor',     '质保单位', 3, 1, 1),
  ('maintenance_vendor',  '维保单位', 4, 1, 1)
ON DUPLICATE KEY UPDATE name = VALUES(name), sort = VALUES(sort), status = VALUES(status), is_builtin = VALUES(is_builtin);
