<template>
  <div class="p-2 app-container mowork-milestone-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Milestone</span>
            <h3>大事记</h3>
            <p>年度台账：系统按门槛自动收录 + 手动添加；全平台可见。</p>
          </div>
          <div class="toolbar-actions">
            <el-select v-model="year" style="width: 100px" @change="refreshAll">
              <el-option v-for="y in years" :key="y" :label="y + ' 年'" :value="y" />
            </el-select>
            <el-button icon="Refresh" @click="refreshAll">刷新</el-button>
            <el-button v-hasPermi="['mowork:milestone:edit']" type="primary" icon="Plus" @click="openCreate">手动添加</el-button>
            <el-button v-hasPermi="['mowork:milestone:edit']" type="warning" plain icon="RefreshRight" @click="collect">自动收录扫描</el-button>
            <el-button v-hasPermi="['mowork:milestone:edit']" plain icon="Setting" @click="openRules">门槛规则</el-button>
          </div>
        </div>
      </template>

      <!-- KPI（P9-15） -->
      <div class="kpi-row">
        <el-card shadow="never" class="kpi-card">
          <div class="kpi-value">{{ kpi.total ?? 0 }}</div>
          <div class="kpi-label">本年大事数</div>
        </el-card>
        <el-card shadow="never" class="kpi-card">
          <div class="kpi-value">{{ kpi.autoCount ?? 0 }} / {{ kpi.manualCount ?? 0 }}</div>
          <div class="kpi-label">自动 / 手动</div>
        </el-card>
        <el-card shadow="never" class="kpi-card">
          <div class="kpi-value">{{ kpi.typeCount ?? 0 }}</div>
          <div class="kpi-label">涉及类型数</div>
        </el-card>
        <el-card shadow="never" class="kpi-card">
          <div class="kpi-value is-major">{{ kpi.majorCount ?? 0 }}</div>
          <div class="kpi-label">重大级条数</div>
        </el-card>
      </div>

      <!-- 筛选（P9-12） -->
      <el-form :inline="true" class="query-form">
        <el-form-item label="类型">
          <el-select v-model="query.type" placeholder="全部" clearable style="width: 120px" @change="loadList">
            <el-option v-for="t in typeOptions" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="级别">
          <el-select v-model="query.level" placeholder="全部" clearable style="width: 110px" @change="loadList">
            <el-option label="重大" value="major" />
            <el-option label="重要" value="important" />
            <el-option label="一般" value="normal" />
          </el-select>
        </el-form-item>
        <el-form-item label="检索">
          <el-input v-model="query.keyword" placeholder="标题/内容" clearable style="width: 170px" @keyup.enter="loadList" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="loadList">查询</el-button>
        </el-form-item>
        <el-form-item>
          <el-radio-group v-model="view" size="small">
            <el-radio-button value="list">列表</el-radio-button>
            <el-radio-button value="timeline">时间轴</el-radio-button>
          </el-radio-group>
        </el-form-item>
      </el-form>

      <!-- 列表视图 -->
      <el-table v-if="view === 'list'" :data="list" border v-loading="loading">
        <el-table-column prop="eventDate" label="日期" width="110" />
        <el-table-column label="类型" width="90" align="center">
          <template #default="{ row }">{{ typeName(row.type) }}</template>
        </el-table-column>
        <el-table-column label="级别" width="76" align="center">
          <template #default="{ row }">
            <el-tag :type="row.level === 'major' ? 'danger' : row.level === 'important' ? 'warning' : 'info'" size="small">{{ levelName(row.level) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="标题" min-width="220" show-overflow-tooltip />
        <el-table-column label="来源" width="82" align="center">
          <template #default="{ row }">{{ row.source === 'auto' ? '自动' : '手动' }}</template>
        </el-table-column>
        <el-table-column prop="refLabel" label="关联" width="150" show-overflow-tooltip />
        <el-table-column prop="createdByName" label="创建人" width="90" />
        <el-table-column label="操作" width="150" align="center">
          <template #default="{ row }">
            <el-button link type="primary" icon="View" @click="openDetail(row)">查看</el-button>
            <template v-if="row.source === 'manual'">
              <el-button link type="primary" icon="Edit" @click="openEdit(row)">编辑</el-button>
              <el-button link type="danger" icon="Delete" @click="remove(row)">删除</el-button>
            </template>
            <el-tag v-else type="info" size="small" class="ml-1">只读</el-tag>
          </template>
        </el-table-column>
      </el-table>

      <!-- 时间轴视图（P9-13）：按季度分组，重大在前 -->
      <div v-else v-loading="loading" class="timeline-shell">
        <div v-for="q in timeline" :key="q.quarter" class="timeline-quarter">
          <div class="quarter-title">{{ q.label }}（{{ q.count }} 条）</div>
          <div v-if="q.items && q.items.length" class="quarter-items">
            <div v-for="it in q.items" :key="it.id" class="tl-item" :class="'lv-' + (it.level || 'normal')">
              <div class="tl-date">{{ it.eventDate }}</div>
              <div class="tl-body">
                <div class="tl-head">
                  <el-tag :type="it.level === 'major' ? 'danger' : it.level === 'important' ? 'warning' : 'info'" size="small">{{ levelName(it.level) }}</el-tag>
                  <span class="tl-type">{{ typeName(it.type) }}</span>
                  <span class="tl-title">{{ it.title }}</span>
                  <span class="tl-source">{{ it.source === 'auto' ? '自动' : '手动' }}</span>
                </div>
                <div v-if="it.content" class="tl-content">{{ it.content }}</div>
              </div>
            </div>
          </div>
          <div v-else class="timeline-empty">本季度未记录</div>
        </div>
      </div>

      <!-- 类型分布图（P9-14） -->
      <el-divider content-position="left">类型分布 · 年度帕累托</el-divider>
      <el-row :gutter="16">
        <el-col :span="10">
          <div ref="chartRef" class="dist-chart"></div>
        </el-col>
        <el-col :span="14">
          <el-table :data="dist.pareto || []" border size="small">
            <el-table-column prop="typeName" label="类型" width="100" />
            <el-table-column prop="count" label="条数" width="80" align="center" />
            <el-table-column prop="percent" label="占比 %" width="100" align="center" />
            <el-table-column prop="cumPercent" label="累计 %" width="100" align="center" />
          </el-table>
        </el-col>
      </el-row>
    </el-card>

    <!-- 手动添加/编辑 -->
    <el-dialog v-model="editVisible" :title="form.id ? '编辑大事记' : '手动添加大事记'" width="560px" destroy-on-close>
      <el-form :model="form" label-width="80px">
        <el-form-item label="日期" required>
          <el-date-picker v-model="form.eventDate" type="date" value-format="YYYY-MM-DD" style="width: 100%" />
        </el-form-item>
        <el-form-item label="类型" required>
          <el-select v-model="form.type" style="width: 100%">
            <el-option v-for="t in typeOptions" :key="t.value" :label="t.label" :value="t.value" />
          </el-select>
        </el-form-item>
        <el-form-item label="级别">
          <el-select v-model="form.level" style="width: 100%">
            <el-option label="重大" value="major" />
            <el-option label="重要" value="important" />
            <el-option label="一般" value="normal" />
          </el-select>
        </el-form-item>
        <el-form-item label="标题" required>
          <el-input v-model="form.title" placeholder="发生了什么" />
        </el-form-item>
        <el-form-item label="内容">
          <el-input v-model="form.content" type="textarea" :rows="4" placeholder="发生了什么 + 影响 + 结果" />
        </el-form-item>
        <el-form-item label="佐证附件">
          <FileUpload v-model="form.attachments" :limit="5" :file-size="10" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 详情 -->
    <el-drawer v-model="detailVisible" :title="detail.title" size="560px" destroy-on-close>
      <div class="detail-meta">
        <span>{{ detail.eventDate }}</span>
        <span>{{ typeName(detail.type) }}</span>
        <span>{{ levelName(detail.level) }}</span>
        <span>{{ detail.source === 'auto' ? '系统自动收录' : '手动添加' }}</span>
      </div>
      <p class="detail-content">{{ detail.content || '（无内容）' }}</p>
      <div v-if="detail.refLabel" class="detail-ref">
        关联：{{ detail.refLabel }}<template v-if="detail.refTitle"> · {{ detail.refTitle }}</template>
      </div>
      <div class="detail-meta mt-3">
        <span>创建：{{ detail.createdByName || '' }}</span>
        <span>{{ detail.createdAt }}</span>
      </div>
      <div v-if="detail.attachments" class="mt-3">
        <div class="mb-1 text-gray-500">佐证附件</div>
        <FileUpload v-model="detail.attachments" disabled />
      </div>
    </el-drawer>

    <!-- 门槛规则（P9-17） -->
    <el-dialog v-model="rulesVisible" title="大事记收录门槛规则" width="680px" destroy-on-close>
      <el-table :data="rules" border size="small">
        <el-table-column prop="type" label="类型" width="100" />
        <el-table-column prop="condition" label="条件 JSON" min-width="240" />
        <el-table-column label="启用" width="70" align="center">
          <template #default="{ row }">
            <el-switch :model-value="row.enabled === 1" @change="(v: boolean) => toggleRule(row, v)" />
          </template>
        </el-table-column>
        <el-table-column prop="remark" label="说明" min-width="160" />
        <el-table-column label="操作" width="80" align="center">
          <template #default="{ row }">
            <el-button link type="primary" @click="editRule(row)">改条件</el-button>
          </template>
        </el-table-column>
      </el-table>
      <el-alert type="info" :closable="false" class="mt-3"
        title="改 condition 里的 value 即可改变门槛（如 alarm_lv 紧急 → 重要），改完点「自动收录扫描」立即按新规则捕获，不改代码。" />
    </el-dialog>

    <el-dialog v-model="ruleEditVisible" title="修改门槛条件" width="480px">
      <el-form :model="ruleForm" label-width="60px">
        <el-form-item label="条件">
          <el-input v-model="ruleForm.condition" type="textarea" :rows="3" placeholder='{"field":"alarm_lv","op":"=","value":"紧急"}' />
        </el-form-item>
        <el-form-item label="说明">
          <el-input v-model="ruleForm.remark" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="ruleEditVisible = false">取消</el-button>
        <el-button type="primary" @click="saveRule">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup lang="ts">
import { nextTick, onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import * as echarts from 'echarts';
import request from '@/utils/request';

const loading = ref(false);
const years = ref<number[]>([new Date().getFullYear()]);
const year = ref(new Date().getFullYear());
const view = ref<'list' | 'timeline'>('list');
const query = reactive({ type: '', level: '', keyword: '' });

const list = ref<any[]>([]);
const timeline = ref<any[]>([]);
const kpi = reactive<any>({});
const dist = reactive<any>({});

const typeOptions = [
  { value: 'milestone', label: '里程碑' },
  { value: 'launch', label: '投运' },
  { value: 'alarm', label: '告警' },
  { value: 'incident', label: '违规事故' },
  { value: 'policy', label: '制度人事' },
  { value: 'external', label: '外事检查' }
];

const editVisible = ref(false);
const form = reactive<any>({ id: null, eventDate: new Date().toISOString().slice(0, 10), type: 'milestone', level: 'normal', title: '', content: '', attachments: '' });

const detailVisible = ref(false);
const detail = reactive<any>({});

const rulesVisible = ref(false);
const rules = ref<any[]>([]);
const ruleEditVisible = ref(false);
const ruleForm = reactive<any>({ id: null, condition: '', remark: '' });

const chartRef = ref<HTMLElement>();
let chart: echarts.ECharts | undefined;

function typeName(t: string) {
  return typeOptions.find(x => x.value === t)?.label || t || '';
}
function levelName(l: string) {
  return l === 'major' ? '重大' : l === 'important' ? '重要' : l === 'normal' ? '一般' : l || '';
}

async function loadYears() {
  const res: any = await request({ url: '/mowork/milestone/years', method: 'get' });
  if (Array.isArray(res.data) && res.data.length) {
    years.value = res.data;
  }
}

async function loadList() {
  loading.value = true;
  try {
    const [l, k, d, tl]: any[] = await Promise.all([
      request({ url: '/mowork/milestone/list', method: 'get', params: { year: year.value, ...query } }),
      request({ url: '/mowork/milestone/kpi', method: 'get', params: { year: year.value } }),
      request({ url: '/mowork/milestone/distribution', method: 'get', params: { year: year.value } }),
      request({ url: '/mowork/milestone/timeline', method: 'get', params: { year: year.value } })
    ]);
    list.value = l.data || [];
    Object.assign(kpi, k.data || {});
    Object.assign(dist, d.data || {});
    timeline.value = tl.data || [];
    await nextTick();
    renderChart();
  } finally {
    loading.value = false;
  }
}

function refreshAll() {
  loadList();
}

function renderChart() {
  if (!chartRef.value) return;
  if (!chart) {
    chart = echarts.init(chartRef.value);
  }
  const byType = dist.byType || {};
  const data = typeOptions.map(t => ({ name: t.label, value: byType[t.value] || 0 }));
  chart.setOption({
    tooltip: { trigger: 'item' },
    legend: { bottom: 0, type: 'scroll' },
    series: [
      {
        name: '类型分布',
        type: 'pie',
        radius: ['38%', '68%'],
        center: ['50%', '46%'],
        label: { formatter: '{b}: {c}' },
        data
      }
    ]
  });
  chart.resize();
}

function openCreate() {
  Object.assign(form, { id: null, eventDate: new Date().toISOString().slice(0, 10), type: 'milestone', level: 'normal', title: '', content: '', attachments: '' });
  editVisible.value = true;
}

function openEdit(row: any) {
  Object.assign(form, { id: row.id, eventDate: row.eventDate, type: row.type, level: row.level, title: row.title, content: row.content || '', attachments: row.attachments || '' });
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
  const res: any = await request({ url: '/mowork/milestone', method: form.id ? 'put' : 'post', data: { ...form } });
  if (res.code === 200) {
    ElMessage.success('已保存');
    editVisible.value = false;
    loadList();
  }
}

async function remove(row: any) {
  await ElMessageBox.confirm(`确定删除「${row.title}」？`, '提示', { type: 'warning' });
  const res: any = await request({ url: `/mowork/milestone/${row.id}`, method: 'delete' });
  if (res.code === 200) {
    ElMessage.success('已删除');
    loadList();
  }
}

async function collect() {
  const res: any = await request({ url: '/mowork/milestone/collect', method: 'post' });
  ElMessage.success(`自动收录扫描完成：新收录 ${res.data?.created ?? 0} 条`);
  loadList();
}

async function openRules() {
  const res: any = await request({ url: '/mowork/milestone/rules', method: 'get' });
  rules.value = res.data || [];
  rulesVisible.value = true;
}

async function toggleRule(row: any, v: boolean) {
  await request({ url: '/mowork/milestone/rules', method: 'put', data: { id: row.id, enabled: v ? 1 : 0 } });
  row.enabled = v ? 1 : 0;
  ElMessage.success('已更新');
}

function editRule(row: any) {
  Object.assign(ruleForm, { id: row.id, condition: row.condition, remark: row.remark || '' });
  ruleEditVisible.value = true;
}

async function saveRule() {
  const res: any = await request({ url: '/mowork/milestone/rules', method: 'put', data: { ...ruleForm } });
  if (res.code === 200) {
    ElMessage.success('规则已更新');
    ruleEditVisible.value = false;
    openRules();
  }
}

onMounted(async () => {
  await loadYears();
  await loadList();
});
</script>

<style scoped>
.kpi-row { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; margin-bottom: 12px; }
.kpi-card { text-align: center; }
.kpi-value { font-size: 22px; font-weight: 600; }
.kpi-value.is-major { color: #d93f3f; }
.kpi-label { color: #6b7280; font-size: 12px; margin-top: 4px; }
.dist-chart { height: 240px; }
.timeline-quarter { margin-bottom: 14px; }
.quarter-title { font-weight: 600; font-size: 13px; padding: 6px 0; border-bottom: 1px solid #e4e6eb; margin-bottom: 8px; }
.quarter-items { padding-left: 6px; }
.tl-item { display: flex; gap: 12px; padding: 8px 10px; border-left: 3px solid #d9dce1; margin-bottom: 8px; background: #fafbfc; border-radius: 0 4px 4px 0; }
.tl-item.lv-major { border-left-color: #d93f3f; }
.tl-item.lv-important { border-left-color: #d48806; }
.tl-item.lv-normal { border-left-color: #1668dc; }
.tl-date { width: 86px; flex: none; color: #6b7280; font-size: 12px; padding-top: 2px; }
.tl-body { flex: 1; min-width: 0; }
.tl-head { display: flex; align-items: center; gap: 8px; flex-wrap: wrap; }
.tl-type { color: #6b7280; font-size: 12px; }
.tl-title { font-weight: 500; }
.tl-source { font-size: 11px; color: #9aa3b0; }
.tl-content { color: #4b5563; font-size: 12px; margin-top: 4px; }
.timeline-empty { color: #9aa3b0; font-size: 12px; padding: 4px 0; }
.detail-meta { display: flex; gap: 12px; color: #6b7280; font-size: 12px; margin-bottom: 10px; }
.detail-content { white-space: pre-wrap; }
.detail-ref { color: #1668dc; font-size: 13px; }
</style>