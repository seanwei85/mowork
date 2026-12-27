<template>
  <div class="p-2 app-container mowork-member-page">
    <div class="search-wrap">
      <el-card shadow="hover" class="search-panel" :class="{ 'is-collapsed': !showSearch }">
        <template #header>
          <div class="panel-heading search-panel-toggle" @click.stop="showSearch = !showSearch">
            <div>
              <span class="panel-kicker">Search Filters</span>
              <h3>筛选条件</h3>
            </div>
          </div>
        </template>
        <el-form ref="queryFormRef" :model="queryParams" :inline="true" class="query-form">
          <el-form-item label="姓名" prop="name">
            <el-input v-model="queryParams.name" placeholder="请输入姓名" clearable @keyup.enter="getList" />
          </el-form-item>
          <el-form-item label="部门" prop="dept">
            <el-input v-model="queryParams.dept" placeholder="部门文本" clearable @keyup.enter="getList" />
          </el-form-item>
          <el-form-item label="单位" prop="unitId">
            <el-select v-model="queryParams.unitId" placeholder="全部单位" clearable style="width: 160px">
              <el-option v-for="u in unitList" :key="u.id" :label="u.name" :value="u.id" />
            </el-select>
          </el-form-item>
          <el-form-item label="角色" prop="role">
            <el-select v-model="queryParams.role" placeholder="全部" clearable style="width: 120px">
              <el-option label="超管" :value="1" />
              <el-option label="管理员" :value="2" />
              <el-option label="成员" :value="3" />
            </el-select>
          </el-form-item>
          <el-form-item>
            <el-button type="primary" icon="Search" @click="getList">搜索</el-button>
            <el-button icon="Refresh" @click="resetQuery">重置</el-button>
          </el-form-item>
        </el-form>
      </el-card>
    </div>

    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Member Directory</span>
            <h3>成员通讯录</h3>
            <p>
              钉钉通讯录同步落库；单位可标注（4 类可扩展）；离职自动禁用。
              <span v-if="!dingConfigured" style="color: #e6a23c">（钉钉应用未配置，同步不可用）</span>
            </p>
          </div>
          <div class="toolbar-actions">
            <el-button
              v-hasPermi="['mowork:member:sync']"
              type="success"
              plain
              icon="Refresh"
              :disabled="!dingConfigured"
              :loading="syncLoading"
              @click="handleSync"
            >
              钉钉通讯录同步
            </el-button>
            <el-button v-hasPermi="['mowork:member:add']" type="primary" plain icon="Plus" @click="handleAdd">
              新增
            </el-button>
            <right-toolbar v-model:show-search="showSearch" :search="false" @query-table="getList"></right-toolbar>
          </div>
        </div>
      </template>

      <el-table v-loading="loading" class="data-table" :data="memberList" border>
        <el-table-column prop="name" label="姓名" width="120" />
        <el-table-column prop="dept" label="部门" width="160" show-overflow-tooltip />
        <el-table-column prop="unitName" label="所属单位" width="120" />
        <el-table-column prop="title" label="职位" width="110">
          <template #default="{ row }">{{ row.title || '—' }}</template>
        </el-table-column>
        <el-table-column prop="dingtalkUserid" label="钉钉 userId" width="200" show-overflow-tooltip />
        <el-table-column prop="unionid" label="unionId" width="220" show-overflow-tooltip />
        <el-table-column prop="role" label="角色" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.role === 1 ? 'danger' : row.role === 2 ? 'warning' : 'info'">
              {{ row.role === 1 ? '超管' : row.role === 2 ? '管理员' : '成员' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="80" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '在职' : '离职' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="170" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-hasPermi="['mowork:member:edit']" link type="primary" icon="Edit" @click="handleUpdate(row)">
              修改
            </el-button>
            <el-button v-hasPermi="['mowork:member:remove']" link type="danger" icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="560px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="钉钉 userId" prop="dingtalkUserid">
          <el-input v-model="form.dingtalkUserid" placeholder="钉钉 userId" :disabled="!!form.id" />
        </el-form-item>
        <el-form-item label="姓名" prop="name">
          <el-input v-model="form.name" placeholder="姓名" />
        </el-form-item>
        <el-form-item label="部门" prop="dept">
          <el-input v-model="form.dept" placeholder="部门文本（钉钉同步）" />
        </el-form-item>
        <el-form-item label="所属单位" prop="unitId">
          <el-select v-model="form.unitId" placeholder="请选择单位" style="width: 100%">
            <el-option v-for="u in unitList" :key="u.id" :label="u.name" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="职位" prop="title">
          <el-input v-model="form.title" placeholder="可选（钉钉未下发可留空）" />
        </el-form-item>
        <el-form-item label="角色" prop="role">
          <el-radio-group v-model="form.role">
            <el-radio :value="1">超管</el-radio>
            <el-radio :value="2">管理员</el-radio>
            <el-radio :value="3">成员</el-radio>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">在职</el-radio>
            <el-radio :value="0">离职禁用</el-radio>
          </el-radio-group>
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="dialog.visible = false">取消</el-button>
        <el-button type="primary" :loading="dialog.loading" @click="submitForm">确认</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import request from '@/utils/request';

interface UnitOption { id: number; name: string }
interface MemberRow {
  id?: number;
  dingtalkUserid: string;
  unionid?: string;
  name: string;
  dept?: string;
  unitId?: number;
  unitName?: string;
  title?: string;
  role: number;
  status: number;
  sysUserId?: number;
}

const loading = ref(false);
const syncLoading = ref(false);
const showSearch = ref(true);
const dingConfigured = ref(true);
const memberList = ref<MemberRow[]>([]);
const unitList = ref<UnitOption[]>([]);
const queryFormRef = ref();
const formRef = ref();

const queryParams = reactive({
  name: '',
  dept: '',
  unitId: undefined as number | undefined,
  role: undefined as number | undefined
});

const form = reactive<MemberRow>({
  id: undefined,
  dingtalkUserid: '',
  name: '',
  dept: '',
  unitId: undefined,
  title: '',
  role: 3,
  status: 1
});

const dialog = reactive({ visible: false, title: '', loading: false });

const rules = {
  dingtalkUserid: [{ required: true, message: '钉钉 userId 不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '姓名不能为空', trigger: 'blur' }],
  unitId: [{ required: true, message: '所属单位不能为空', trigger: 'change' }]
};

async function loadUnits() {
  const res: any = await request({ url: '/mowork/unit/enabled', method: 'get' });
  unitList.value = res.data ?? [];
}

async function loadStatus() {
  try {
    const res: any = await request({ url: '/mowork/member/dingtalk/status', method: 'get' });
    dingConfigured.value = !!res.data?.configured;
  } catch {
    dingConfigured.value = false;
  }
}

async function getList() {
  loading.value = true;
  try {
    const params: Record<string, any> = {};
    if (queryParams.name) params.name = queryParams.name;
    if (queryParams.dept) params.dept = queryParams.dept;
    if (queryParams.unitId) params.unitId = queryParams.unitId;
    if (queryParams.role !== undefined) params.role = queryParams.role;
    const res: any = await request({ url: '/mowork/member/list', method: 'get', params });
    memberList.value = res.data ?? [];
  } finally {
    loading.value = false;
  }
}

function resetQuery() {
  queryParams.name = '';
  queryParams.dept = '';
  queryParams.unitId = undefined;
  queryParams.role = undefined;
  getList();
}

function resetForm() {
  form.id = undefined;
  form.dingtalkUserid = '';
  form.name = '';
  form.dept = '';
  form.unitId = undefined;
  form.title = '';
  form.role = 3;
  form.status = 1;
  formRef.value?.resetFields?.();
}

function handleAdd() {
  resetForm();
  dialog.title = '新增成员';
  dialog.visible = true;
}

function handleUpdate(row: MemberRow) {
  resetForm();
  Object.assign(form, row);
  dialog.title = '修改成员';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate?.();
  dialog.loading = true;
  try {
    const payload = {
      id: form.id,
      dingtalkUserid: form.dingtalkUserid,
      unionid: form.unionid,
      name: form.name,
      dept: form.dept,
      unitId: form.unitId,
      title: form.title,
      role: form.role,
      status: form.status
    };
    if (form.id) {
      await request({ url: '/mowork/member', method: 'put', data: payload });
      ElMessage.success('修改成功');
    } else {
      await request({ url: '/mowork/member', method: 'post', data: payload });
      ElMessage.success('新增成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    dialog.loading = false;
  }
}

function handleDelete(row: MemberRow) {
  ElMessageBox.confirm(`确认删除成员「${row.name}」吗？`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/member/${row.id}`, method: 'delete' });
      ElMessage.success('删除成功');
      getList();
    })
    .catch(() => {});
}

function handleSync() {
  ElMessageBox.confirm('从钉钉通讯录全量同步成员（新增/更新/离职禁用）？', '钉钉通讯录同步', { type: 'info' })
    .then(async () => {
      syncLoading.value = true;
      try {
        const res: any = await request({ url: '/mowork/member/sync', method: 'post', data: {} });
        const d = res.data || {};
        ElMessage.success(`同步完成：新增 ${d.created ?? 0}，更新 ${d.updated ?? 0}，禁用 ${d.disabled ?? 0}，共 ${d.total ?? 0} 人`);
        getList();
      } finally {
        syncLoading.value = false;
      }
    })
    .catch(() => {});
}

onMounted(async () => {
  await loadUnits();
  await loadStatus();
  await getList();
});
</script>