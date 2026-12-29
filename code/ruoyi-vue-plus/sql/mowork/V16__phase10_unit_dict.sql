-- V16__phase10_unit_dict.sql
-- Phase 10 A2：单位字典 dict_unit 收敛到若依字典（sys_dict_type / sys_dict_data）
-- 约定：dict_type = 'mowork_unit'；dict_value = 单位编码（facility_center 等）；dict_label = 单位名称

-- 1) 字典类型
INSERT IGNORE INTO sys_dict_type (dict_id, dict_name, dict_type, remark, create_dept, create_by, create_time, update_by, update_time)
VALUES (1761500000000000101, '单位类型（Mowork）', 'mowork_unit', 'Phase10: 原 dict_unit 收敛，编码=facility_center/ops_vendor/warranty_vendor/maintenance_vendor', 103, 1, NOW(), 1, NOW());

-- 2) 四条字典数据（值与 dict_unit 一一对应；sort 沿用原顺序）
INSERT IGNORE INTO sys_dict_data (dict_code, dict_sort, dict_label, dict_value, dict_type, css_class, list_class, is_default, remark, create_dept, create_by, create_time, update_by, update_time)
VALUES
  (1761500000000000201, 1, '设施中心', 'facility_center',    'mowork_unit', '', 'primary', 'N', '内置单位', 103, 1, NOW(), 1, NOW()),
  (1761500000000000202, 2, '运维单位', 'ops_vendor',         'mowork_unit', '', 'success', 'N', '内置单位', 103, 1, NOW(), 1, NOW()),
  (1761500000000000203, 3, '质保单位', 'warranty_vendor',    'mowork_unit', '', 'warning', 'N', '内置单位', 103, 1, NOW(), 1, NOW()),
  (1761500000000000204, 4, '维保单位', 'maintenance_vendor', 'mowork_unit', '', 'danger',  'N', '内置单位', 103, 1, NOW(), 1, NOW());

-- 3) dict_unit 保留为兼容读（Page1 验收 P1-4/P1-6 断言仍读 dict_unit；A2 之后它是若依字典的镜像）
--    以后新增单位一律走 sys_dict_data（mowork_unit），dict_unit 不再写入。