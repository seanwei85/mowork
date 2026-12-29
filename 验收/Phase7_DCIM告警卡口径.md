# DCIM 今日告警卡 · 口径文档（Phase 7 定死 / V7-3）

> 对应需求 §5 P5-6「今日告警卡」、§9 P9-5「告警分级展示」。
> 本口径在 Phase 7 定死，Phase 8 灌入真实 DCIM 告警数据后直接沿用，不改口径。

## 1. 接入判据（Phase 7 占位 → Phase 8 真实数据）

| 条件 | 判定 |
|---|---|
| `sys_config` 的 `mowork.dcim.enabled = true` **且** `dcim_alarm` 镜像表有数据 | 已接入：卡片显示真实告警 |
| 任一不满足（开关 false 或表为空） | 未接入：卡片显示「DCIM 未接入」占位文案（不报错、不空白） |

- 占位文案：标题「DCIM 未接入」+ 提示「Phase 8 接入 DCIM 北向 API 后显示真实告警」+ 可点击跳转「DCIM 异常接入」页。
- Phase 8 接入后：同步任务把告警写入 `dcim_alarm` 并将开关置 true → 占位自动被真实数据替换（V8-9），无需改代码。

## 2. 卡片字段口径（接口 `GET /mowork/workspace/alarm-card`）

| 字段 | 口径 |
|---|---|
| `connected` | 是否已接入（见 §1）。`false` 时前端显示占位，不展示条数/级别 |
| `openCount` | **未闭环条数** = `dcim_alarm` 中 `status != 4` 的条数（`status`：1 待处理 / 2 已转工单 / 3 已合并 / 4 已恢复=闭环） |
| `highestLevel` | 未闭环告警中 **最高级别** 的数字值：`severity` 1 紧急 / 2 重要 / 3 提示；无未闭环告警时为 `null` |
| `highestLevelName` | 最高级别中文名：`紧急 / 重要 / 提示`；无未闭环告警时为 `无` |
| `urgentCount` | 未闭环中 `severity=1`（紧急）的条数 |
| `totalCount` | 镜像表全部数据条数（含已恢复） |
| `items` | 未闭环告警列表，按 `alarm_time` 升序，最多取 3 条；每条含 `id/alarmCode/severity/levelName/title/metric/siteId/siteName/deviceId/deviceName/alarmTime/status/woId` |

## 3. 分级颜色（P9-5，Phase 8 V8-5 复用）

| 级别 | severity | 颜色（el-tag type） |
|---|---|---|
| 紧急 | 1 | danger（红） |
| 重要 | 2 | warning（橙） |
| 提示 | 3 | info（灰） |

## 4. 与 V8-5 / V8-9 的对接

- V8-5：造三级告警各一条 → 紧急/重要/提示三色不同；工作台今日告警卡可见 —— 看 `highestLevelName`=紧急、`openCount`=3。
- V8-9：占位卡接真数据 —— 开关置 true 且表有数据后 `connected=true`，`openCount`/`highestLevelName` 与 V8-5 一致。
- 下钻：点卡片或「全部 →」→ `/work/alarm`（DCIM 异常接入页，9 列：告警号/级别/标题/实测值/阈值/机房/设备/时间/处理状态）。

## 5. 数据来源与边界（实事求是）

- Phase 7 **不真实拉取 DCIM**：`dcim_alarm` 中现有 5 条为 V8 种子演示数据（`V8__seed_demo.sql`）；开关 `mowork.dcim.enabled=false` 时卡片走占位。
- 告警镜像表只读：平台侧不提供 `dcim_alarm` 增删改接口，Phase 8 由同步任务写入。
- `dcim_alarm` 表删除受 V7__appendonly 触发器约束，清测试数据不要直接 DELETE。