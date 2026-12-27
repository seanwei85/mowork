<template>
  <div class="p-2 app-container mowork-dept-page">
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
          <el-form-item label="部门名称" prop="name">
            <el-input v-model="queryParams.name" placeholder="请输入部门名称" clearable @keyup.enter="getList" />
          </el-form-item>
          <el-form-item label="所属单位" prop="unitId">
            <el-select v-model="queryParams.unitId" placeholder="全部单位" clearable style="width: 200px">
              <el-option v-for="u in unitList" :key="u.id" :label="u.name" :value="u.id" />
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
            <span class="panel-kicker">Organization Tree</span>
            <h3>组织树</h3>
            <p>单位 → 部门 → 班组；path 前缀存全路径，子树按前缀查询。</p>
          </div>
          <div class="toolbar-actions">
            <el-button v-hasPermi="['mowork:dept:add']" type="primary" plain icon="Plus" @click="handleAdd()">
              新增
            </el-button>
            <el-button type="info" plain icon="Sort" @click="isExpandAll = !isExpandAll">
              {{ isExpandAll ? '折叠' : '展开' }}
            </el-button>
            <right-toolbar v-model:show-search="showSearch" :search="false" @query-table="getList"></right-toolbar>
          </div>
        </div>
      </template>

      <el-table
        ref="deptTableRef"
        v-loading="loading"
        class="data-table"
        :data="deptList"
        row-key="id"
        border
        :tree-props="{ children: 'children', hasChildren: 'hasChildren' }"
        :default-expand-all="isExpandAll"
      >
        <el-table-column prop="name" label="部门 / 班组名称" min-width="240" />
        <el-table-column prop="unitName" label="所属单位" width="160" />
        <el-table-column prop="leaderId" label="负责人ID" width="180" align="center">
          <template #default="{ row }">{{ row.leaderId || '—' }}</template>
        </el-table-column>
        <el-table-column prop="status" label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="sort" label="排序" width="80" align="center" />
        <el-table-column prop="path" label="path" min-width="240" show-overflow-tooltip />
        <el-table-column label="操作" width="260" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-hasPermi="['mowork:dept:add']" link type="primary" icon="Plus" @click="handleAdd(row)">
              新增下级
            </el-button>
            <el-button v-hasPermi="['mowork:dept:edit']" link type="primary" icon="Edit" @click="handleUpdate(row)">
              修改
            </el-button>
            <el-button v-hasPermi="['mowork:dept:remove']" link type="danger" icon="Delete" @click="handleDelete(row)">
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="560px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="96px">
        <el-form-item label="上级节点" prop="parentName">
          <el-input v-model="form.parentName" disabled placeholder="顶层节点（无上级）" />
        </el-form-item>
        <el-form-item label="所属单位" prop="unitId">
          <el-select v-model="form.unitId" placeholder="请选择所属单位" style="width: 100%" :disabled="!!form.id">
            <el-option v-for="u in unitList" :key="u.id" :label="u.name" :value="u.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="名称" prop="name">
          <el-input v-model="form.name" placeholder="如 电气运维部 / 暖通班组" />
        </el-form-item>
        <el-form-item label="负责人ID" prop="leaderId">
          <el-input-number v-model="form.leaderId" :min="0" controls-position="right" style="width: 220px" />
        </el-form-item>
        <el-form-item label="排序" prop="sort">
          <el-input-number v-model="form.sort" :min="0" controls-position="right" />
        </el-form-item>
        <el-form-item label="状态" prop="status">
          <el-radio-group v-model="form.status">
            <el-radio :value="1">启用</el-radio>
            <el-radio :value="0">停用</el-radio>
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

interface UnitOption {
  id: number;
  name: string;
}

interface DeptRow {
  id?: number;
  parentId?: number | null;
  unitId?: number;
  unitName?: string;
  name: string;
  leaderId?: number;
  sort: number;
  status: number;
  path?: string;
  children?: DeptRow[];
  parentName?: string;
}

const loading = ref(false);
const showSearch = ref(false);
const isExpandAll = ref(true);
const deptList = ref<DeptRow[]>([]);
const unitList = ref<UnitOption[]>([]);
const queryFormRef = ref();
const formRef = ref();
const deptTableRef = ref();

const queryParams = reactive({ name: '', unitId: undefined as number | undefined });

const form = reactive<DeptRow>({
  id: undefined,
  parentId: null,
  parentName: '',
  unitId: undefined,
  name: '',
  leaderId: undefined,
  sort: 0,
  status: 1
});

const dialog = reactive({ visible: false, title: '', loading: false });

const rules = {
  name: [{ required: true, message: '名称不能为空', trigger: 'blur' }],
  unitId: [{ required: true, message: '所属单位不能为空', trigger: 'change' }]
};

async function loadUnits() {
  const res: any = await request({ url: '/mowork/unit/enabled', method: 'get' });
  unitList.value = res.data ?? [];
}

async function getList() {
  loading.value = true;
  try {
    const params: Record<string, any> = {};
    if (queryParams.name) params.name = queryParams.name;
    if (queryParams.unitId) params.unitId = queryParams.unitId;
    const res: any = await request({ url: '/mowork/dept/tree', method: 'get', params });
    deptList.value = res.data ?? [];
  } finally {
    loading.value = false;
  }
}

function resetQuery() {
  queryParams.name = '';
  queryParams.unitId = undefined;
  getList();
}

function resetForm() {
  form.id = undefined;
  form.parentId = null;
  form.parentName = '';
  form.unitId = undefined;
  form.name = '';
  form.leaderId = undefined;
  form.sort = 0;
  form.status = 1;
  formRef.value?.resetFields?.();
}

function handleAdd(parent?: DeptRow) {
  resetForm();
  if (parent) {
    form.parentId = parent.id;
    form.parentName = parent.name;
    form.unitId = parent.unitId;
  }
  dialog.title = parent ? `新增下级（上级：${parent.name}）` : '新增顶层节点';
  dialog.visible = true;
}

function handleUpdate(row: DeptRow) {
  resetForm();
  Object.assign(form, row);
  form.parentName = row.parentId ? '（保持上级不变）' : '顶层节点（无上级）';
  dialog.title = '修改节点';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate?.();
  dialog.loading = true;
  try {
    const payload = {
      id: form.id,
      parentId: form.parentId ?? null,
      unitId: form.unitId,
      name: form.name,
      leaderId: form.leaderId,
      sort: form.sort,
      status: form.status
    };
    if (form.id) {
      await request({ url: '/mowork/dept', method: 'put', data: payload });
      ElMessage.success('修改成功');
    } else {
      await request({ url: '/mowork/dept', method: 'post', data: payload });
      ElMessage.success('新增成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    dialog.loading = false;
  }
}

function handleDelete(row: DeptRow) {
  ElMessageBox.confirm(`确认删除节点「${row.name}」吗？有下级时会被拒绝。`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/dept/${row.id}`, method: 'delete' });
      ElMessage.success('删除成功');
      getList();
    })
    .catch(() => {});
}

onMounted(async () => {
  await loadUnits();
  await getList();
});
</script>