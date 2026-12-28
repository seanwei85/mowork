<template>
  <div class="p-2 app-container mowork-workitem-page">
    <div class="search-wrap">
      <el-card shadow="hover" class="search-panel" :class="{ 'is-collapsed': !showSearch }">
        <template #header>
          <div class="panel-heading search-panel-toggle" @click.stop="showSearch = !showSearch">
            <div>
              <span class="panel-kicker">Work Items</span>
              <h3>{{ viewTitle }} · 筛选条件</h3>
            </div>
          </div>
        </template>
        <el-form :model="queryParams" :inline="true" class="query-form">
          <el-form-item label="关键字">
            <el-input v-model="queryParams.keyword" placeholder="编号 / 标题" clearable style="width: 220px" @keyup.enter="handleQuery" />
          </el-form-item>
          <el-form-item label="状态">
            <el-select v-model="queryParams.status" placeholder="全部" clearable style="width: 120px">
              <el-option label="在办" :value="1" />
              <el-option label="待验收" :value="2" />
              <el-option label="已闭环" :value="3" />
            </el-select>
          </el-form-item>
          <el-form-item label="优先级">
            <el-select v-model="queryParams.priority" placeholder="全部" clearable style="width: 120px">
              <el-option label="高" :value="1" />
              <el-option label="中" :value="2" />
              <el-option label="低" :value="3" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-checkbox v-model="queryParams.dueTodayOnly">只看今日到期</el-checkbox>
            <el-checkbox v-model="queryParams.meetingTodayOnly">只看今日会议</el-checkbox>
            <el-checkbox v-model="queryParams.overdueOnly">只看逾期</el-checkbox>
            <el-checkbox v-model="queryParams.stalledOnly">只看停滞 7 天+</el-checkbox>
            <el-checkbox v-model="queryParams.openOnly">只看未闭环</el-checkbox>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
            <el-button icon="Refresh" @click="resetQuery">重置</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </div>

    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Work Items</span>
            <h3>{{ viewTitle }}</h3>
            <p>{{ viewHint }}</p>
          </div>
          <div class="toolbar-actions">
            <el-button v-hasPermi="['mowork:item:add']" type="primary" plain icon="Plus" @click="handleAdd">新增</el-button>
            <right-toolbar v-model:show-search="showSearch" :search="false" @query-table="getList"></right-toolbar>
          </div>
        </div>
      </template>

      <el-table v-loading="loading" class="data-table" :data="itemList" border>
        <el-table-column prop="code" label="编号" width="180" />
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="typeTag(row.type)">{{ typeLabel(row.type) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="事项描述" min-width="240" show-overflow-tooltip />
        <el-table-column label="责任人" width="110">
          <template #default="{ row }">{{ row.assigneeName || '—' }}</template>
        </el-table-column>
        <el-table-column label="优先级" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="priorityTag(row.priority)">{{ priorityLabel(row.priority) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <!-- 状态列只读：变更走「状态回写」按钮（V3-3） -->
            <el-tag :type="statusTag(row.status)">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="截止日" width="140" align="center">
          <template #default="{ row }">
            <span :class="{ 'is-overdue': row.overdue }">{{ row.dueDate || '—' }}</span>
            <el-tag v-if="row.overdue" type="danger" size="small" class="ml-1">逾期</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="周期" width="90" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isRepeat === 1" type="warning">周期</el-tag>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column label="参与" width="90" align="center">
          <template #default="{ row }">
            <span v-if="row.assigneeTotal">{{ row.assigneeDone }}/{{ row.assigneeTotal }}</span>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="360" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" icon="View" @click="openDetail(row)">详情</el-button>
            <el-button v-hasPermi="['mowork:item:edit']" link type="primary" icon="Edit" @click="handleUpdate(row)">修改</el-button>
            <el-tooltip
              v-if="row.status !== 3"
              :content="closeBlockReason(row)"
              :disabled="!closeBlockReason(row)"
              placement="top"
            >
              <span>
                <el-button v-hasPermi="['mowork:item:close']" link type="success" icon="CircleCheck"
                  :disabled="!!closeBlockReason(row)" @click="handleClose(row)">闭环</el-button>
              </span>
            </el-tooltip>
            <el-button v-if="row.isRepeat === 1 && row.status !== 3 && row.isOwner !== false" v-hasPermi="['mowork:item:edit']" link type="warning" icon="RefreshRight" @click="handleNextRound(row)">下一轮</el-button>
            <el-button v-hasPermi="['mowork:item:push']" link type="primary" icon="Promotion" @click="handlePush(row)">推钉钉</el-button>
            <el-button v-hasPermi="['mowork:item:remove']" link type="danger" icon="Delete" @click="handleDelete(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 新增 / 修改 -->
    <el-dialog v-model="dialog.visible" :title="dialog.title" width="640px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="100px">
        <el-form-item label="类型" prop="type">
          <el-radio-group v-model="form.type">
            <el-radio :value="1">待办</el-radio>
            <el-radio :value="2">问题</el-radio>
            <el-radio :value="3">工单</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="事项描述" prop="title">
          <el-input v-model="form.title" placeholder="请输入事项描述" />
        </el-form-item>
        <el-form-item label="责任人(成员ID)" prop="assigneeId">
          <el-input v-model="form.assigneeId" placeholder="member.id（雪花ID）" />
        </el-form-item>
        <el-form-item label="优先级" prop="priority">
          <el-radio-group v-model="form.priority">
            <el-radio :value="1">高</el-radio>
            <el-radio :value="2">中</el-radio>
            <el-radio :value="3">低</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="截止日" prop="dueDate">
          <el-date-picker v-model="form.dueDate" type="date" value-format="YYYY-MM-DD" placeholder="选择日期" style="width: 200px" />
        </el-form-item>
        <el-form-item v-if="form.type === 2" label="所属项目ID" prop="projectId">
          <el-input v-model="form.projectId" placeholder="问题类必填 project.id" />
        </el-form-item>
        <el-form-item label="周期">
          <el-switch v-model="form.isRepeat" :active-value="1" :inactive-value="0" />
          <span v-if="form.isRepeat === 1" class="ml-2">
            <el-select v-model="form.repeatUnit" placeholder="周期单位" style="width: 110px">
              <el-option label="周" :value="1" />
              <el-option label="月" :value="2" />
              <el-option label="季度" :value="3" />
              <el-option label="半年" :value="4" />
            </el-select>
          </span>
        </el-form-item>
        <el-form-item v-if="form.isRepeat === 1" label="周期规则">
          <el-input v-model="form.repeatRule" placeholder="如 wd=5;time=17:00 / md=31 / q=2;md=15 / h=2;md=15" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dialog.loading" @click="submitForm">确认</el-button>
      </template>
    </el-dialog>

    <!-- 详情抽屉 -->
    <el-drawer v-model="detail.visible" :title="detail.title" size="620px" append-to-body>
      <div v-loading="detail.loading">
        <el-descriptions :column="2" border>
          <el-descriptions-item label="编号">{{ detail.item.code }}</el-descriptions-item>
          <el-descriptions-item label="类型">{{ typeLabel(detail.item.type) }}</el-descriptions-item>
          <el-descriptions-item label="事项描述" :span="2">{{ detail.item.title }}</el-descriptions-item>
          <el-descriptions-item label="责任人">{{ detail.item.assigneeName || detail.item.assigneeId }}</el-descriptions-item>
          <el-descriptions-item label="状态">{{ statusLabel(detail.item.status) }}</el-descriptions-item>
          <el-descriptions-item label="优先级">{{ priorityLabel(detail.item.priority) }}</el-descriptions-item>
          <el-descriptions-item label="截止日">{{ detail.item.dueDate || '—' }}</el-descriptions-item>
          <el-descriptions-item label="周期">{{ detail.item.isRepeat === 1 ? `${repeatLabel(detail.item.repeatUnit)}:${detail.item.repeatRule}` : '—' }}</el-descriptions-item>
          <el-descriptions-item label="创建时间">{{ detail.item.createdAt }}</el-descriptions-item>
        </el-descriptions>

        <!-- 关联链路：机房 → 设备 → 项目 → 事项（P6-12） -->
        <div class="mt-4 chain-box">
          <div class="fw-bold">关联链路</div>
          <div class="chain-row mt-2">
            <span class="chain-node"><span class="chain-k">机房</span>{{ detail.chain.siteName || '—' }}</span>
            <span class="chain-arrow">→</span>
            <span class="chain-node"><span class="chain-k">设备</span>{{ detail.chain.deviceName || '—' }}</span>
            <span class="chain-arrow">→</span>
            <span class="chain-node"><span class="chain-k">项目</span>{{ detail.chain.projectName || '—' }}</span>
            <span class="chain-arrow">→</span>
            <span class="chain-node chain-self"><span class="chain-k">事项</span>{{ detail.chain.workItemCode || detail.item.code }}</span>
          </div>
        </div>

        <div class="mt-3">
          <span class="fw-bold">状态回写</span>
          <span class="text-muted">（列表状态只读，改状态走此处）</span>
          <div class="mt-2">
            <el-button size="small" type="warning" :disabled="detail.item.status === 3" @click="changeStatus(1)">在办</el-button>
            <el-button size="small" type="primary" :disabled="detail.item.status === 3" @click="changeStatus(2)">待验收</el-button>
            <el-button size="small" type="success" :disabled="detail.item.status === 3" @click="changeStatus(3)">已闭环</el-button>
          </div>
        </div>

        <!-- 工作进展五档（V4-9）+ 追加处理记录（V4-8） -->
        <div class="mt-4">
          <div class="fw-bold">工作进展</div>
          <div class="progress-btns mt-2">
            <el-button size="small" :disabled="detail.item.status === 3" @click="addProgress('advance')">推进</el-button>
            <el-button size="small" :disabled="detail.item.status === 3" @click="addProgress('coordinate')">协调</el-button>
            <el-button size="small" :disabled="detail.item.status === 3" @click="addProgress('wait')">等待</el-button>
            <el-button size="small" type="danger" plain :disabled="detail.item.status === 3" @click="addProgress('blocked')">受阻</el-button>
            <el-button size="small" type="success" plain :disabled="detail.item.status === 3" @click="addProgress('done')">完成</el-button>
          </div>
          <div class="text-muted mt-1">「完成」回写待办状态为待验收；「受阻」只留痕不改状态</div>
        </div>

        <div class="mt-4">
          <div class="fw-bold">参与人进度（{{ detail.progress.done }}/{{ detail.progress.total }}）</div>
          <el-table :data="detail.assignees" size="small" border class="mt-2">
            <el-table-column prop="assigneeName" label="参与人" width="110" />
            <el-table-column prop="subtaskDesc" label="分工" min-width="140" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag :type="row.status === 3 ? 'success' : 'info'" size="small">{{ row.status === 3 ? '已完成' : '未完成' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="120" align="center">
              <template #default="{ row }">
                <el-button v-if="row.status !== 3" link type="success" size="small" @click="finishAssignee(row)">完成</el-button>
                <el-button v-hasPermi="['mowork:item:assign']" link type="danger" size="small" @click="removeAssignee(row)">移除</el-button>
              </template>
            </el-table-column>
          </el-table>
          <div class="mt-2 add-assignee">
            <el-input v-model="detail.newAssigneeId" placeholder="新增参与人 member.id" style="width: 220px" size="small" />
            <el-button size="small" type="primary" @click="addAssignee">添加参与人</el-button>
          </div>
        </div>

        <div class="mt-4">
          <div class="fw-bold">时间线（只追加，不可删改）</div>
          <div class="record-input mt-2">
            <el-input v-model="detail.newRecordNote" size="small" placeholder="追加处理记录：描述（动作可选）" @keyup.enter="appendRecord" />
            <el-button size="small" type="primary" :loading="detail.appending" @click="appendRecord">追加记录</el-button>
          </div>
          <el-timeline class="mt-2">
            <el-timeline-item v-for="rec in detail.records" :key="rec.id" :timestamp="rec.createdAt">
              {{ rec.act }}
              <span v-if="rec.operatorName" class="ml-1 text-muted">— {{ rec.operatorName }}</span>
              <div v-if="rec.note" class="text-muted">{{ rec.note }}</div>
            </el-timeline-item>
          </el-timeline>
        </div>
      </div>
    </el-drawer>
  </div>
</template>

<script setup lang="ts">
import { computed, h, onMounted, reactive, ref, watch } from 'vue';
import { useRoute } from 'vue-router';
import { ElMessage, ElMessageBox, ElNotification } from 'element-plus';
import request from '@/utils/request';

const route = useRoute();

const VIEW_MAP: Record<string, { title: string; hint: string }> = {
  mine: { title: '我的待办', hint: '我是责任人的事项，按截止日与优先级排序' },
  work: { title: '工单中心', hint: '全部工单（type=3），按状态与逾期关注' },
  issue: { title: '问题销项', hint: '全部问题（type=2），闭环销项跟踪' }
};

/** 路由 path → 默认视图（深链/刷新时无 ?view= 参数，不能一律退回 mine） */
function viewFromPath(path: string): string {
  if (path.endsWith('/work-order')) return 'work';
  if (path.endsWith('/issue')) return 'issue';
  return 'mine';
}
const view = computed(() => {
  const q = String(route.query.view || '');
  if (q === 'mine' || q === 'work' || q === 'issue') return q;
  return viewFromPath(route.path);
});
const viewTitle = computed(() => VIEW_MAP[view.value]?.title || '工作项');
const viewHint = computed(() => VIEW_MAP[view.value]?.hint || '');

const loading = ref(false);
const showSearch = ref(true);
const itemList = ref<any[]>([]);
const formRef = ref();

const queryParams = reactive({
  keyword: '',
  status: undefined as number | undefined,
  priority: undefined as number | undefined,
  overdueOnly: false,
  stalledOnly: false,
  openOnly: false,
  dueTodayOnly: false,
  meetingTodayOnly: false
});

const form = reactive<any>({
  id: undefined,
  type: 1,
  title: '',
  assigneeId: '',
  priority: 2,
  dueDate: '',
  projectId: '',
  isRepeat: 0,
  repeatUnit: 2,
  repeatRule: ''
});

const dialog = reactive({ visible: false, title: '', loading: false });
const rules = {
  title: [{ required: true, message: '事项描述不能为空', trigger: 'blur' }],
  assigneeId: [{ required: true, message: '责任人不能为空', trigger: 'blur' }]
};

const detail = reactive<any>({
  visible: false,
  loading: false,
  title: '',
  item: {},
  chain: {},
  assignees: [],
  records: [],
  progress: { total: 0, done: 0, undone: 0 },
  newAssigneeId: '',
  newRecordNote: '',
  appending: false
});

/** 闭环门槛：参与人未全部完成 → 返回提示文案（按钮置灰，V3-10） */
function closeBlockReason(row: any): string {
  const total = Number(row.assigneeTotal || 0);
  const done = Number(row.assigneeDone || 0);
  return total > 0 && done < total ? `还有 ${total - done} 人未完成，不能闭环` : '';
}

function typeLabel(t: number) {
  return t === 2 ? '问题' : t === 3 ? '工单' : '待办';
}
function typeTag(t: number) {
  return t === 2 ? 'danger' : t === 3 ? 'primary' : 'info';
}
function priorityLabel(p: number) {
  return p === 1 ? '高' : p === 3 ? '低' : '中';
}
function priorityTag(p: number) {
  return p === 1 ? 'danger' : p === 3 ? 'info' : 'warning';
}
function statusLabel(s: number) {
  return s === 3 ? '已闭环' : s === 2 ? '待验收' : '在办';
}
function statusTag(s: number) {
  return s === 3 ? 'success' : s === 2 ? 'warning' : 'primary';
}
function repeatLabel(u: number) {
  return u === 1 ? '周' : u === 3 ? '季度' : u === 4 ? '半年' : '月';
}

async function getList() {
  loading.value = true;
  try {
    const params: Record<string, any> = { view: view.value };
    if (queryParams.keyword) params.keyword = queryParams.keyword;
    if (queryParams.status !== undefined) params.status = queryParams.status;
    if (queryParams.priority !== undefined) params.priority = queryParams.priority;
    if (queryParams.overdueOnly) params.overdueOnly = true;
    if (queryParams.stalledOnly) params.stalledOnly = true;
    if (queryParams.openOnly) params.openOnly = true;
    if (queryParams.dueTodayOnly) params.dueTodayOnly = true;
    if (queryParams.meetingTodayOnly) params.meetingTodayOnly = true;
    // 工单中心 / 问题销项 默认看全部（含已闭环）
    if (view.value !== 'mine') params.includeClosed = true;
    const res: any = await request({ url: '/mowork/item/list', method: 'get', params });
    itemList.value = res.data ?? res.rows ?? [];
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  getList();
}
function resetQuery() {
  queryParams.keyword = '';
  queryParams.status = undefined;
  queryParams.priority = undefined;
  queryParams.overdueOnly = false;
  queryParams.stalledOnly = false;
  queryParams.openOnly = false;
  queryParams.dueTodayOnly = false;
  queryParams.meetingTodayOnly = false;
  getList();
}

function resetForm() {
  form.id = undefined;
  form.type = view.value === 'work' ? 3 : view.value === 'issue' ? 2 : 1;
  form.title = '';
  form.assigneeId = '';
  form.priority = 2;
  form.dueDate = '';
  form.projectId = '';
  form.isRepeat = 0;
  form.repeatUnit = 2;
  form.repeatRule = '';
  formRef.value?.resetFields?.();
}

function handleAdd() {
  resetForm();
  dialog.title = '新增事项';
  dialog.visible = true;
}

function handleUpdate(row: any) {
  resetForm();
  Object.assign(form, {
    id: row.id,
    type: row.type,
    title: row.title,
    assigneeId: row.assigneeId,
    priority: row.priority,
    dueDate: row.dueDate || '',
    projectId: row.projectId || '',
    isRepeat: row.isRepeat || 0,
    repeatUnit: row.repeatUnit || 2,
    repeatRule: row.repeatRule || ''
  });
  dialog.title = '修改事项';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate?.();
  dialog.loading = true;
  try {
    const payload: Record<string, any> = {
      id: form.id,
      type: form.type,
      title: form.title,
      assigneeId: form.assigneeId,
      priority: form.priority,
      dueDate: form.dueDate || null,
      isRepeat: form.isRepeat,
      repeatUnit: form.isRepeat === 1 ? form.repeatUnit : null,
      repeatRule: form.isRepeat === 1 ? form.repeatRule : null
    };
    if (form.type === 2) payload.projectId = form.projectId || null;
    if (form.id) {
      await request({ url: '/mowork/item', method: 'put', data: payload });
      ElMessage.success('修改成功');
    } else {
      await request({ url: '/mowork/item', method: 'post', data: payload });
      ElMessage.success('新增成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    dialog.loading = false;
  }
}

function handleDelete(row: any) {
  ElMessageBox.confirm(`确认删除事项「${row.code} ${row.title}」吗？`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/item/${row.id}`, method: 'delete' });
      getList();
      // P6-8 撤销上一次危险操作：通知里给「撤销」按钮，点击还原（8 秒内有效）
      ElNotification({
        title: '已删除',
        type: 'success',
        duration: 8000,
        message: () =>
          h('div', { style: 'display:flex;align-items:center;gap:8px' }, [
            h('span', `「${row.code}」已删除`),
            h(
              'button',
              {
                style:
                  'border:none;background:transparent;color:var(--el-color-primary);cursor:pointer;font-size:13px;padding:0',
                onClick: () => restoreItem(row.id)
              },
              '撤销'
            )
          ])
      });
    })
    .catch(() => {});
}

async function restoreItem(id: any) {
  try {
    await request({ url: `/mowork/item/${id}/restore`, method: 'post' });
    ElMessage.success('已还原');
    getList();
  } catch (e: any) {
    ElMessage.error(e?.message || '还原失败');
  }
}

function handleClose(row: any) {
  ElMessageBox.confirm(`确认验收闭环「${row.code}」吗？`, '提示', { type: 'warning' })
    .then(async () => {
      try {
        await request({ url: `/mowork/item/${row.id}/close`, method: 'post' });
        ElMessage.success('已闭环');
        getList();
      } catch (e: any) {
        ElMessage.error(e?.message || '闭环失败');
      }
    })
    .catch(() => {});
}

function handleNextRound(row: any) {
  ElMessageBox.confirm(`确认开始「${row.code}」下一轮吗？截止日将推到下一个周期日，参与人进度清零。`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/item/${row.id}/next-round`, method: 'post' });
      ElMessage.success('已开始下一轮');
      getList();
    })
    .catch(() => {});
}

/** 推送工作项到钉钉待办（Phase 5；责任人 + 参与人按人推，sourceId 幂等） */
async function handlePush(row: any) {
  try {
    const res: any = await request({ url: `/mowork/item/${row.id}/push`, method: 'post' });
    const data = res?.data || res || {};
    if (data.ok) {
      ElMessage.success(`已推送：新推 ${data.pushed || 0}，合并 ${data.merged || 0}，失败 ${data.failed || 0}`);
    } else {
      ElMessage.warning(`推送完成但有失败：新推 ${data.pushed || 0}，合并 ${data.merged || 0}，失败 ${data.failed || 0}`);
    }
    getList();
  } catch (e: any) {
    ElMessage.error(e?.message || '推送失败');
  }
}

async function openDetail(row: any) {
  detail.visible = true;
  detail.title = `详情 · ${row.code}`;
  detail.item = { ...row };
  detail.newAssigneeId = '';
  await refreshDetail(row.id);
}

async function refreshDetail(id: string | number) {
  detail.loading = true;
  try {
    const [it, as, rec, prog, det]: any[] = await Promise.all([
      request({ url: `/mowork/item/${id}`, method: 'get' }),
      request({ url: `/mowork/item/${id}/assignees`, method: 'get' }),
      request({ url: `/mowork/item/${id}/records`, method: 'get' }),
      request({ url: `/mowork/item/${id}/progress`, method: 'get' }),
      request({ url: `/mowork/workspace/item/${id}/detail`, method: 'get' })
    ]);
    detail.item = it.data || detail.item;
    detail.assignees = as.data || [];
    detail.records = rec.data || [];
    detail.progress = prog.data || { total: 0, done: 0, undone: 0 };
    detail.chain = det.data?.chain || {};
  } finally {
    detail.loading = false;
  }
}

/** 工作进展五档（V4-9）：推进/协调/等待/受阻/完成 */
async function addProgress(progress: string) {
  const note = detail.newRecordNote;
  try {
    await request({ url: `/mowork/item/${detail.item.id}/progress`, method: 'post', data: { progress, note } });
    ElMessage.success('进展已记录');
    detail.newRecordNote = '';
    await refreshDetail(detail.item.id);
    getList();
  } catch (e: any) {
    ElMessage.error(e?.message || '进展记录失败');
  }
}

/** 追加处理记录（V4-8，只追加不可删改） */
async function appendRecord() {
  const note = String(detail.newRecordNote || '').trim();
  if (!note) {
    ElMessage.warning('请填写处理记录内容');
    return;
  }
  detail.appending = true;
  try {
    await request({ url: `/mowork/item/${detail.item.id}/records`, method: 'post', data: { act: '处理记录', note } });
    ElMessage.success('已追加记录');
    detail.newRecordNote = '';
    await refreshDetail(detail.item.id);
  } catch (e: any) {
    ElMessage.error(e?.message || '追加记录失败');
  } finally {
    detail.appending = false;
  }
}

async function changeStatus(status: number) {
  try {
    await request({ url: `/mowork/item/${detail.item.id}/status`, method: 'put', data: { status } });
    ElMessage.success('状态已更新');
    await refreshDetail(detail.item.id);
    getList();
  } catch (e: any) {
    ElMessage.error(e?.message || '状态更新失败');
  }
}

async function addAssignee() {
  if (!detail.newAssigneeId) {
    ElMessage.warning('请输入参与人 member.id');
    return;
  }
  try {
    await request({ url: `/mowork/item/${detail.item.id}/assignees`, method: 'post', data: { assigneeId: detail.newAssigneeId } });
    ElMessage.success('已添加参与人');
    detail.newAssigneeId = '';
    await refreshDetail(detail.item.id);
  } catch (e: any) {
    ElMessage.error(e?.message || '添加失败');
  }
}

async function removeAssignee(row: any) {
  ElMessageBox.confirm(`确认移除参与人「${row.assigneeName}」吗？`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/item/assignees/${row.id}`, method: 'delete' });
      ElMessage.success('已移除');
      await refreshDetail(detail.item.id);
    })
    .catch(() => {});
}

async function finishAssignee(row: any) {
  try {
    await request({ url: `/mowork/item/assignees/${row.id}/finish`, method: 'post', data: {} });
    ElMessage.success('已完成该部分');
    await refreshDetail(detail.item.id);
    getList();
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败（只能完成自己的那部分）');
  }
}

/** 从路由 query 初始化筛选（看板 KPI 点数字下钻会带 overdueOnly/stalledOnly/status） */
function syncQueryFromRoute() {
  const q = route.query;
  queryParams.keyword = q.keyword ? String(q.keyword) : '';
  queryParams.status = q.status !== undefined ? Number(q.status) : undefined;
  queryParams.priority = q.priority !== undefined ? Number(q.priority) : undefined;
  queryParams.overdueOnly = q.overdueOnly === 'true' || q.overdueOnly === '1';
  queryParams.stalledOnly = q.stalledOnly === 'true' || q.stalledOnly === '1';
  queryParams.openOnly = q.openOnly === 'true' || q.openOnly === '1';
  queryParams.dueTodayOnly = q.dueToday === 'true' || q.dueToday === '1';
  queryParams.meetingTodayOnly = q.meetingToday === 'true' || q.meetingToday === '1';
}

onMounted(() => {
  syncQueryFromRoute();
  getList();
});
watch(
  [() => route.query.view, () => route.path, () => route.query.keyword, () => route.query.overdueOnly, () => route.query.stalledOnly, () => route.query.openOnly, () => route.query.dueToday, () => route.query.meetingToday, () => route.query.status, () => route.query.priority],
  () => {
    syncQueryFromRoute();
    getList();
  }
);
</script>

<style scoped>
.is-overdue {
  color: var(--el-color-danger);
  font-weight: 600;
}
.add-assignee {
  display: flex;
  gap: 8px;
  align-items: center;
}
.record-input {
  display: flex;
  gap: 8px;
  align-items: flex-start;
}
.record-input .el-textarea,
.record-input .el-input {
  flex: 1;
}
.chain-row {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  font-size: 13px;
}
.chain-node {
  background: var(--el-fill-color-light);
  border-radius: 4px;
  padding: 4px 10px;
}
.chain-node.chain-self {
  background: var(--el-color-primary-light-9);
  color: var(--el-color-primary);
  font-weight: 600;
}
.chain-k {
  color: var(--el-text-color-secondary);
  margin-right: 6px;
  font-size: 12px;
}
.chain-arrow {
  color: var(--el-text-color-secondary);
}
.progress-btns {
  display: flex;
  gap: 8px;
  flex-wrap: wrap;
}
</style>