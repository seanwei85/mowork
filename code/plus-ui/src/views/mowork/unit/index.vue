<template>
  <div class="p-2 app-container mowork-unit-page">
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
          <el-form-item label="单位名称" prop="name">
            <el-input v-model="queryParams.name" placeholder="请输入单位名称" clearable @keyup.enter="handleQuery" />
          </el-form-item>
          <el-form-item label="单位编码" prop="code">
            <el-input v-model="queryParams.code" placeholder="请输入单位编码" clearable @keyup.enter="handleQuery" />
          </el-form-item>
          <el-form-item label="状态" prop="status">
            <el-select v-model="queryParams.status" placeholder="状态" clearable style="width: 120px">
              <el-option label="启用" :value="1" />
              <el-option label="停用" :value="0" />
            </el-select>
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
            <span class="panel-kicker">Unit Dictionary</span>
            <h3>单位字典</h3>
            <p>4 类单位（设施中心 / 运维单位 / 质保单位 / 维保单位）可扩展，新增与停用不改代码。</p>
          </div>
          <div class="toolbar-actions">
            <el-button v-hasPermi="['mowork:unit:add']" type="primary" plain icon="Plus" @click="handleAdd">
              新增
            </el-button>
            <right-toolbar v-model:show-search="showSearch" :search="false" @query-table="getList"></right-toolbar>
          </div>
        </div>
      </template>

      <el-table v-loading="loading" class="data-table" :data="unitList" border>
        <el-table-column prop="id" label="ID" width="200" align="center" />
        <el-table-column prop="code" label="单位编码" width="180" />
        <el-table-column prop="name" label="单位名称" min-width="200" />
        <el-table-column prop="sort" label="排序" width="80" align="center" />
        <el-table-column prop="status" label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 1 ? 'success' : 'info'">{{ row.status === 1 ? '启用' : '停用' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="isBuiltin" label="内置" width="80" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.isBuiltin === 1" type="warning">内置</el-tag>
            <span v-else>—</span>
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="说明" min-width="180" show-overflow-tooltip />
        <el-table-column label="操作" width="220" align="center" fixed="right">
          <template #default="{ row }">
            <el-button v-hasPermi="['mowork:unit:edit']" link type="primary" icon="Edit" @click="handleUpdate(row)">
              修改
            </el-button>
            <el-button
              v-hasPermi="['mowork:unit:remove']"
              link
              type="danger"
              icon="Delete"
              :disabled="row.isBuiltin === 1"
              @click="handleDelete(row)"
            >
              删除
            </el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <el-dialog v-model="dialog.visible" :title="dialog.title" width="520px" append-to-body>
      <el-form ref="formRef" :model="form" :rules="rules" label-width="90px">
        <el-form-item label="单位编码" prop="code">
          <el-input v-model="form.code" placeholder="如 facility_center" :disabled="form.id != null && form.isBuiltin === 1" />
        </el-form-item>
        <el-form-item label="单位名称" prop="name">
          <el-input v-model="form.name" placeholder="请输入单位名称" />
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
        <el-form-item label="说明" prop="remark">
          <el-input v-model="form.remark" type="textarea" :rows="2" placeholder="可选" />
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

interface UnitRow {
  id?: number;
  code: string;
  name: string;
  sort: number;
  status: number;
  isBuiltin?: number;
  remark?: string;
}

const loading = ref(false);
const showSearch = ref(true);
const unitList = ref<UnitRow[]>([]);
const queryFormRef = ref();
const formRef = ref();

const queryParams = reactive({ name: '', code: '', status: undefined as number | undefined });

const form = reactive<UnitRow>({
  id: undefined,
  code: '',
  name: '',
  sort: 0,
  status: 1,
  isBuiltin: 0,
  remark: ''
});

const dialog = reactive({ visible: false, title: '', loading: false });

const rules = {
  code: [{ required: true, message: '单位编码不能为空', trigger: 'blur' }],
  name: [{ required: true, message: '单位名称不能为空', trigger: 'blur' }]
};

async function getList() {
  loading.value = true;
  try {
    const params: Record<string, any> = {};
    if (queryParams.name) params.name = queryParams.name;
    if (queryParams.code) params.code = queryParams.code;
    if (queryParams.status !== undefined) params.status = queryParams.status;
    const res: any = await request({ url: '/mowork/unit/list', method: 'get', params });
    unitList.value = res.data ?? res.rows ?? [];
  } finally {
    loading.value = false;
  }
}

function handleQuery() {
  getList();
}

function resetQuery() {
  queryParams.name = '';
  queryParams.code = '';
  queryParams.status = undefined;
  getList();
}

function resetForm() {
  form.id = undefined;
  form.code = '';
  form.name = '';
  form.sort = 0;
  form.status = 1;
  form.isBuiltin = 0;
  form.remark = '';
  formRef.value?.resetFields?.();
}

function handleAdd() {
  resetForm();
  dialog.title = '新增单位';
  dialog.visible = true;
}

function handleUpdate(row: UnitRow) {
  resetForm();
  Object.assign(form, row);
  dialog.title = '修改单位';
  dialog.visible = true;
}

async function submitForm() {
  await formRef.value?.validate?.();
  dialog.loading = true;
  try {
    const payload = { id: form.id, code: form.code, name: form.name, sort: form.sort, status: form.status, remark: form.remark };
    if (form.id) {
      await request({ url: '/mowork/unit', method: 'put', data: payload });
      ElMessage.success('修改成功');
    } else {
      await request({ url: '/mowork/unit', method: 'post', data: payload });
      ElMessage.success('新增成功');
    }
    dialog.visible = false;
    getList();
  } finally {
    dialog.loading = false;
  }
}

function handleDelete(row: UnitRow) {
  ElMessageBox.confirm(`确认删除单位「${row.name}」吗？`, '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/unit/${row.id}`, method: 'delete' });
      ElMessage.success('删除成功');
      getList();
    })
    .catch(() => {});
}

onMounted(getList);
</script>