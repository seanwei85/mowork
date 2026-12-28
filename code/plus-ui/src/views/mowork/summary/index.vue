<template>
  <div class="p-2 app-container mowork-summary-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Weekly &amp; Daily Summary</span>
            <h3>工作小结</h3>
            <p>富文本小结（加粗 / 列表 / 表格），支持导入 Word(.docx) / TXT；可被报表引用。</p>
          </div>
          <div class="toolbar-actions">
            <el-button icon="Refresh" @click="loadList">刷新</el-button>
            <el-button type="primary" icon="Plus" @click="openCreate">写小结</el-button>
            <el-button type="success" plain icon="Upload" @click="openImport">导入 Word/TXT</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="query-form">
        <el-form-item label="日期">
          <el-date-picker v-model="query.date" type="date" value-format="YYYY-MM-DD" placeholder="全部" clearable style="width: 150px" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="query.type" placeholder="全部" clearable style="width: 110px">
            <el-option label="日" value="day" />
            <el-option label="周" value="week" />
            <el-option label="月" value="month" />
            <el-option label="阶段" value="stage" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键词">
          <el-input v-model="query.keyword" placeholder="标题/内容" clearable style="width: 180px" @keyup.enter="loadList" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadList">查询</el-button>
        </el-form-item>
      </el-form>

      <el-table :data="list" border v-loading="loading">
        <el-table-column prop="title" label="标题" min-width="200" show-overflow-tooltip />
        <el-table-column prop="major" label="专业" width="90" />
        <el-table-column prop="summaryDate" label="日期" width="110" />
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">{{ typeName(row.type) }}</template>
        </el-table-column>
        <el-table-column prop="ownerName" label="作者" width="90" />
        <el-table-column label="操作" width="170" align="center">
          <template #default="{ row }">
            <el-button link type="primary" icon="View" @click="openDetail(row)">查看</el-button>
            <el-button link type="primary" icon="Edit" @click="openEdit(row)">编辑</el-button>
            <el-button link type="danger" icon="Delete" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </el-card>

    <!-- 编辑/新建抽屉 -->
    <el-drawer v-model="editVisible" :title="form.id ? '编辑工作小结' : '写工作小结'" size="640px" destroy-on-close>
      <el-form :model="form" label-width="90px">
        <el-form-item label="标题" required>
          <el-input v-model="form.title" placeholder="小结标题" />
        </el-form-item>
        <el-row :gutter="12">
          <el-col :span="8">
            <el-form-item label="专业">
              <el-input v-model="form.major" placeholder="暖通/电气/弱电/消防" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="日期" required>
              <el-date-picker v-model="form.summaryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
            </el-form-item>
          </el-col>
          <el-col :span="8">
            <el-form-item label="类型">
              <el-select v-model="form.type" style="width: 100%">
                <el-option label="日" value="day" />
                <el-option label="周" value="week" />
                <el-option label="月" value="month" />
                <el-option label="阶段" value="stage" />
              </el-select>
            </el-form-item>
          </el-col>
        </el-row>
        <el-form-item label="正文">
          <Editor v-model="form.content" :height="300" :minHeight="300" />
        </el-form-item>
        <el-form-item label="问题与收获">
          <el-input v-model="form.gain" type="textarea" :rows="3" placeholder="问题与收获" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-drawer>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" :title="detail.title" size="640px" destroy-on-close>
      <div class="detail-meta">
        <span>{{ detail.major || '—' }}</span>
        <span>{{ detail.summaryDate }}</span>
        <span>{{ typeName(detail.type) }}</span>
        <span>{{ detail.ownerName || '' }}</span>
      </div>
      <div class="detail-html" v-html="detail.content"></div>
      <div v-if="detail.gain" class="detail-gain">
        <h4>问题与收获</h4>
        <p>{{ detail.gain }}</p>
      </div>
    </el-drawer>

    <!-- 导入 -->
    <el-dialog v-model="importVisible" title="导入 Word / TXT" width="520px">
      <el-form :model="importForm" label-width="80px">
        <el-form-item label="文件">
          <input ref="fileInput" type="file" accept=".docx,.txt" @change="onFileChange" />
        </el-form-item>
        <el-form-item label="日期">
          <el-date-picker v-model="importForm.summaryDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="类型">
          <el-select v-model="importForm.type" style="width: 100%">
            <el-option label="日" value="day" />
            <el-option label="周" value="week" />
            <el-option label="月" value="month" />
            <el-option label="阶段" value="stage" />
          </el-select>
        </el-form-item>
        <el-form-item label="专业">
          <el-input v-model="importForm.major" placeholder="暖通/电气/弱电/消防" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="importVisible = false">取消</el-button>
        <el-button type="primary" :loading="importing" @click="doImport">导入</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import Editor from '@/components/Editor/index.vue';
import request from '@/utils/request';

const loading = ref(false);
const list = ref<any[]>([]);
const query = reactive({ date: '', type: '', keyword: '' });

const editVisible = ref(false);
const form = reactive<any>({ id: null, title: '', major: '', summaryDate: new Date().toISOString().slice(0, 10), type: 'day', content: '', gain: '' });

const detailVisible = ref(false);
const detail = reactive<any>({});

const importVisible = ref(false);
const importing = ref(false);
const importForm = reactive<any>({ summaryDate: new Date().toISOString().slice(0, 10), type: 'day', major: '' });
const fileInput = ref<HTMLInputElement>();
let importFile: File | null = null;

function typeName(t: string) {
  return t === 'day' ? '日' : t === 'week' ? '周' : t === 'month' ? '月' : t === 'stage' ? '阶段' : t || '';
}

async function loadList() {
  loading.value = true;
  try {
    const res: any = await request({ url: '/mowork/report/summary/list', method: 'get', params: { ...query } });
    list.value = res.data || [];
  } finally {
    loading.value = false;
  }
}

function openCreate() {
  Object.assign(form, { id: null, title: '', major: '', summaryDate: new Date().toISOString().slice(0, 10), type: 'day', content: '', gain: '' });
  editVisible.value = true;
}

function openEdit(row: any) {
  Object.assign(form, { id: row.id, title: row.title, major: row.major, summaryDate: row.summaryDate, type: row.type, content: row.content || '', gain: row.gain || '' });
  editVisible.value = true;
}

function openDetail(row: any) {
  Object.assign(detail, row);
  detailVisible.value = true;
}

async function save() {
  if (!form.title) {
    ElMessage.warning('请填写标题');
    return;
  }
  const body = { id: form.id, title: form.title, major: form.major, summaryDate: form.summaryDate, type: form.type, content: form.content, gain: form.gain };
  const res: any = await request({ url: '/mowork/report/summary', method: form.id ? 'put' : 'post', data: body });
  if (res.code === 200) {
    ElMessage.success('已保存');
    editVisible.value = false;
    loadList();
  }
}

async function remove(row: any) {
  await ElMessageBox.confirm(`确定删除「${row.title}」？`, '提示', { type: 'warning' });
  const res: any = await request({ url: `/mowork/report/summary/${row.id}`, method: 'delete' });
  if (res.code === 200) {
    ElMessage.success('已删除');
    loadList();
  }
}

function openImport() {
  importFile = null;
  importVisible.value = true;
}

function onFileChange(e: Event) {
  const f = (e.target as HTMLInputElement).files?.[0];
  importFile = f || null;
}

async function doImport() {
  if (!importFile) {
    ElMessage.warning('请选择 .docx 或 .txt 文件');
    return;
  }
  importing.value = true;
  try {
    const fd = new FormData();
    fd.append('file', importFile);
    fd.append('type', importForm.type);
    if (importForm.major) fd.append('major', importForm.major);
    fd.append('summaryDate', importForm.summaryDate);
    const res: any = await request({ url: '/mowork/report/summary/import/file', method: 'post', data: fd, headers: { 'Content-Type': 'multipart/form-data' } });
    if (res.code === 200) {
      ElMessage.success('导入成功');
      importVisible.value = false;
      loadList();
    }
  } finally {
    importing.value = false;
  }
}

onMounted(() => {
  loadList();
});
</script>

<style scoped>
.detail-meta { display: flex; gap: 12px; color: #6b7280; font-size: 12px; margin-bottom: 10px; }
.detail-html { border: 1px solid #e4e6eb; border-radius: 4px; padding: 12px; min-height: 120px; }
.detail-html :deep(table) { border-collapse: collapse; width: 100%; }
.detail-html :deep(td) { border: 1px solid #d9dce1; padding: 4px 8px; }
.detail-gain { margin-top: 14px; }
.detail-gain h4 { margin: 0 0 6px; font-size: 13px; }
</style>