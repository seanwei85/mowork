<template>
  <div class="p-2 app-container mowork-worklog-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Work Log</span>
            <h3>工作日志</h3>
            <p>自动记录 + 手动补充；按日/周/月一键生成总结（默认规则模板，可配置大模型）。</p>
          </div>
          <div class="toolbar-actions">
            <el-date-picker v-model="dateRange" type="daterange" value-format="YYYY-MM-DD" range-separator="~"
              start-placeholder="开始日期" end-placeholder="结束日期" style="width: 260px" @change="getEntries" />
            <el-button icon="Refresh" @click="getEntries">刷新</el-button>
          </div>
        </div>
      </template>

      <el-row :gutter="16">
        <el-col :span="14">
          <div class="fw-bold">日志时间线</div>
          <div class="mt-2 manual-add">
            <el-input v-model="manual.title" placeholder="标题" style="width: 160px" size="small" />
            <el-input v-model="manual.content" placeholder="手动补充内容" style="flex: 1" size="small" />
            <el-date-picker v-model="manual.logDate" type="date" value-format="YYYY-MM-DD" placeholder="日期" style="width: 130px" size="small" />
            <el-button type="primary" size="small" @click="addManual">添加</el-button>
          </div>
          <el-table :data="entries" border v-loading="loading" size="small" class="mt-2">
            <el-table-column prop="logDate" label="日期" width="110" align="center" />
            <el-table-column label="来源" width="80" align="center">
              <template #default="{ row }">
                <el-tag :type="row.source === 'auto' ? 'info' : 'success'" size="small">{{ row.source === 'auto' ? '自动' : '手动' }}</el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="title" label="标题" min-width="120" show-overflow-tooltip />
            <el-table-column prop="content" label="内容" min-width="180" show-overflow-tooltip />
            <el-table-column label="操作" width="80" align="center">
              <template #default="{ row }">
                <el-button v-if="row.source === 'manual'" link type="danger" size="small" @click="removeEntry(row)">删除</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-col>

        <el-col :span="10">
          <div class="fw-bold">总结</div>
          <div class="mt-2 summary-controls">
            <el-radio-group v-model="summary.kind" size="small" @change="generate">
              <el-radio-button value="day">日</el-radio-button>
              <el-radio-button value="week">周</el-radio-button>
              <el-radio-button value="month">月</el-radio-button>
            </el-radio-group>
            <el-date-picker v-model="summary.date" type="date" value-format="YYYY-MM-DD" style="width: 130px" size="small" />
            <el-checkbox v-model="summary.llm" size="small">用大模型</el-checkbox>
            <el-button type="primary" size="small" @click="generate">生成</el-button>
          </div>
          <el-alert v-if="summary.degradeReason" type="warning" :closable="false" class="mt-2" :title="summary.degradeReason" />
          <el-input v-model="summary.content" type="textarea" :rows="12" class="mt-2" placeholder="点击「生成」得到草稿，可修改后保存" />
          <div class="mt-2 summary-actions">
            <el-button type="success" size="small" @click="saveSummary">保存修订</el-button>
            <span v-if="summary.revision" class="text-muted ml-2">当前修订 v{{ summary.revision }}</span>
            <el-button link type="primary" size="small" @click="loadRevisions">历史版本</el-button>
          </div>

          <el-divider content-position="left">大模型配置</el-divider>
          <el-form :model="llm" label-width="90px" size="small">
            <el-form-item label="启用">
              <el-switch v-model="llm.enabled" :active-value="1" :inactive-value="0" />
            </el-form-item>
            <el-form-item label="Provider">
              <el-input v-model="llm.provider" placeholder="custom / deepseek / qwen" />
            </el-form-item>
            <el-form-item label="Base URL">
              <el-input v-model="llm.baseUrl" placeholder="https://api.example.com/v1" />
            </el-form-item>
            <el-form-item label="模型">
              <el-input v-model="llm.model" placeholder="model name" />
            </el-form-item>
            <el-form-item label="API Key">
              <el-input v-model="llm.apiKey" type="password" :placeholder="llm.apiKeyMasked ? `已配置 ${llm.apiKeyMasked}（留空不改）` : '未配置'" show-password />
            </el-form-item>
            <el-form-item label="超时(秒)">
              <el-input-number v-model="llm.timeoutSec" :min="1" :max="120" controls-position="right" />
            </el-form-item>
            <el-form-item>
              <el-button type="primary" @click="saveLlm">保存配置</el-button>
            </el-form-item>
          </el-form>
        </el-col>
      </el-row>
    </el-card>

    <el-dialog v-model="revVisible" title="历史版本" width="640px" append-to-body>
      <el-table :data="revisions" border size="small" max-height="420">
        <el-table-column prop="revision" label="版本" width="70" align="center" />
        <el-table-column prop="periodKey" label="周期" width="120" />
        <el-table-column prop="generatedBy" label="来源" width="80" align="center" />
        <el-table-column prop="content" label="内容" min-width="260" show-overflow-tooltip />
        <el-table-column prop="createdAt" label="时间" width="160" />
      </el-table>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import request from '@/utils/request';

const loading = ref(false);
const entries = ref<any[]>([]);
const dateRange = ref<[string, string] | null>(null);

const manual = reactive({ title: '', content: '', logDate: new Date().toISOString().slice(0, 10) });

const summary = reactive<any>({ kind: 'day', date: new Date().toISOString().slice(0, 10), llm: false, content: '', revision: 0, periodKey: '', generatedBy: 'rule', degradeReason: '' });

const llm = reactive<any>({ enabled: 0, provider: '', baseUrl: '', model: '', apiKey: '', apiKeyMasked: '', timeoutSec: 30 });

const revVisible = ref(false);
const revisions = ref<any[]>([]);

async function getEntries() {
  loading.value = true;
  try {
    const params: Record<string, any> = {};
    if (dateRange.value?.length === 2) {
      params.from = dateRange.value[0];
      params.to = dateRange.value[1];
    }
    const res: any = await request({ url: '/mowork/log/entries', method: 'get', params });
    entries.value = res.data || [];
  } finally {
    loading.value = false;
  }
}

async function addManual() {
  if (!manual.title) {
    ElMessage.warning('请填写标题');
    return;
  }
  await request({ url: '/mowork/log/entries', method: 'post', data: { title: manual.title, content: manual.content, logDate: manual.logDate } });
  ElMessage.success('已添加');
  manual.title = '';
  manual.content = '';
  getEntries();
}

function removeEntry(row: any) {
  ElMessageBox.confirm('确认删除该手动条目吗？', '提示', { type: 'warning' })
    .then(async () => {
      await request({ url: `/mowork/log/entries/${row.id}`, method: 'delete' });
      ElMessage.success('已删除');
      getEntries();
    })
    .catch(() => {});
}

async function generate() {
  const res: any = await request({ url: '/mowork/log/summary/generate', method: 'get', params: { kind: summary.kind, date: summary.date, llm: summary.llm } });
  const d = res.data || {};
  summary.content = d.content || '';
  summary.degradeReason = d.degradeReason || '';
  summary.periodKey = d.periodKey || '';
  summary.generatedBy = d.generatedBy || 'rule';
  summary.revision = 0;
}

async function saveSummary() {
  if (!summary.content) {
    ElMessage.warning('请先生成总结');
    return;
  }
  const res: any = await request({ url: '/mowork/log/summary/save', method: 'post', data: { kind: summary.kind, periodKey: summary.periodKey, content: summary.content, generatedBy: summary.generatedBy } });
  summary.revision = res.data?.revision || 0;
  ElMessage.success('已保存修订 v' + summary.revision);
}

async function loadRevisions() {
  const res: any = await request({ url: '/mowork/log/summary/revisions', method: 'get', params: { kind: summary.kind, periodKey: summary.periodKey } });
  revisions.value = res.data || [];
  revVisible.value = true;
}

async function getLlm() {
  const res: any = await request({ url: '/mowork/log/llm', method: 'get' });
  const d = res.data || {};
  llm.enabled = d.enabled ?? 0;
  llm.provider = d.provider || '';
  llm.baseUrl = d.baseUrl || '';
  llm.model = d.model || '';
  llm.apiKey = '';
  llm.apiKeyMasked = d.apiKeyMasked || '';
  llm.timeoutSec = d.timeoutSec || 30;
}

async function saveLlm() {
  await request({ url: '/mowork/log/llm', method: 'put', data: { enabled: llm.enabled, provider: llm.provider, baseUrl: llm.baseUrl, model: llm.model, apiKey: llm.apiKey || undefined, timeoutSec: llm.timeoutSec } });
  ElMessage.success('配置已保存');
  getLlm();
}

onMounted(() => {
  getEntries();
  getLlm();
});
</script>

<style scoped>
.manual-add,
.summary-controls,
.summary-actions {
  display: flex;
  gap: 8px;
  align-items: center;
  flex-wrap: wrap;
}
</style>