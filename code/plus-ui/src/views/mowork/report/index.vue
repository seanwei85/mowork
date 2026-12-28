<template>
  <div class="p-2 app-container mowork-report-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Report</span>
            <h3>报表</h3>
            <p>日报 / 周报 / 月报（只读）：没记录的模块显示「未记录」，不补写、不编造。</p>
          </div>
          <div class="toolbar-actions">
            <el-radio-group v-model="kind" @change="loadReport">
              <el-radio-button value="day">日报</el-radio-button>
              <el-radio-button value="week">周报</el-radio-button>
              <el-radio-button value="month">月报</el-radio-button>
            </el-radio-group>
            <el-button icon="Refresh" @click="loadReport">刷新</el-button>
            <el-button type="primary" icon="DocumentCopy" @click="copyText">一键复制</el-button>
          </div>
        </div>
      </template>

      <!-- 翻页 / 日期选择（P10-4） -->
      <div class="report-nav">
        <el-button icon="ArrowLeft" @click="shift(-1)">前一天</el-button>
        <el-date-picker
          v-model="date"
          type="date"
          value-format="YYYY-MM-DD"
          placeholder="选择日期"
          :clearable="false"
          style="width: 160px"
          @change="loadReport"
        />
        <el-button @click="shift(1)">后一天<el-icon class="ml-1"><ArrowRight /></el-icon></el-button>
        <span class="report-range">{{ report.rangeStart ? report.rangeStart + ' ~ ' + report.rangeEnd : report.date }}</span>
        <span class="report-readonly">只读 · {{ report.generatedAt }}</span>
      </div>

      <div v-loading="loading" class="report-body">
        <!-- 已完成 -->
        <section class="report-block">
          <h4>已完成</h4>
          <el-table v-if="report.done && report.done.length" :data="report.done" border size="small">
            <el-table-column prop="code" label="编号" width="150" />
            <el-table-column prop="title" label="事项" min-width="220" show-overflow-tooltip />
            <el-table-column prop="assigneeName" label="责任人" width="100" />
            <el-table-column prop="dueDate" label="截止" width="110" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 今日到期 / 本周到期 / 本月到期 -->
        <section class="report-block">
          <h4>{{ dueLabel }}</h4>
          <el-table v-if="dueList.length" :data="dueList" border size="small">
            <el-table-column prop="code" label="编号" width="150" />
            <el-table-column prop="title" label="事项" min-width="220" show-overflow-tooltip />
            <el-table-column prop="assigneeName" label="责任人" width="100" />
            <el-table-column prop="dueDate" label="截止" width="110" />
            <el-table-column prop="statusName" label="状态" width="80" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 逾期未完成 -->
        <section class="report-block">
          <h4>逾期未完成</h4>
          <el-table v-if="report.overdue && report.overdue.length" :data="report.overdue" border size="small">
            <el-table-column prop="code" label="编号" width="150" />
            <el-table-column prop="title" label="事项" min-width="220" show-overflow-tooltip />
            <el-table-column prop="assigneeName" label="责任人" width="100" />
            <el-table-column prop="dueDate" label="截止" width="110" />
            <el-table-column prop="statusName" label="状态" width="80" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 工作进展 -->
        <section class="report-block">
          <h4>工作进展</h4>
          <el-table v-if="report.progress && report.progress.length" :data="report.progress" border size="small">
            <el-table-column prop="logDate" label="日期" width="110" />
            <el-table-column prop="title" label="标题" min-width="180" show-overflow-tooltip />
            <el-table-column prop="content" label="内容" min-width="260" show-overflow-tooltip />
            <el-table-column prop="source" label="来源" width="80" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 日程（月报无） -->
        <section v-if="kind !== 'month'" class="report-block">
          <h4>日程</h4>
          <el-table v-if="report.meetings && report.meetings.length" :data="report.meetings" border size="small">
            <el-table-column prop="startAt" label="开始" width="150" />
            <el-table-column prop="title" label="会议" min-width="200" show-overflow-tooltip />
            <el-table-column prop="location" label="地点" width="140" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 当日/本周/本月小结 -->
        <section class="report-block">
          <h4>小结</h4>
          <el-table v-if="report.summaries && report.summaries.length" :data="report.summaries" border size="small">
            <el-table-column prop="title" label="标题" min-width="200" />
            <el-table-column prop="type" label="类型" width="80" />
            <el-table-column prop="ownerName" label="作者" width="100" />
            <el-table-column prop="summaryDate" label="日期" width="110" />
          </el-table>
          <div v-else class="report-empty">未记录</div>
        </section>

        <!-- 月报：月度节奏 -->
        <section v-if="kind === 'month' && report.rhythm" class="report-block">
          <h4>月度节奏（按天 · 已完成数 / 日志条数）</h4>
          <el-table :data="report.rhythm" border size="small" max-height="260">
            <el-table-column prop="date" label="日期" width="110" />
            <el-table-column prop="done" label="完成" width="80" />
            <el-table-column prop="logs" label="日志" width="80" />
          </el-table>
        </section>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import { ArrowRight } from '@element-plus/icons-vue';
import request from '@/utils/request';

const loading = ref(false);
const kind = ref<'day' | 'week' | 'month'>('day');
const date = ref(new Date().toISOString().slice(0, 10));
const report = ref<any>({});

const dueLabel = computed(() => (kind.value === 'day' ? '今日到期' : kind.value === 'week' ? '本周到期' : '本月到期'));
const dueList = computed(() => {
  const r = report.value || {};
  return r.dueToday || r.dueThisWeek || r.dueThisMonth || [];
});

function today() {
  return new Date().toISOString().slice(0, 10);
}

async function loadReport() {
  loading.value = true;
  try {
    const res: any = await request({ url: `/mowork/report/${kind.value === 'day' ? 'daily' : kind.value === 'week' ? 'weekly' : 'monthly'}`, method: 'get', params: { date: date.value } });
    report.value = res.data || {};
  } finally {
    loading.value = false;
  }
}

function shift(days: number) {
  const d = new Date(date.value + 'T00:00:00');
  d.setDate(d.getDate() + days);
  date.value = d.toISOString().slice(0, 10);
  loadReport();
}

async function copyText() {
  try {
    const res: any = await request({ url: '/mowork/report/copy', method: 'get', params: { kind: kind.value, date: date.value } });
    const text = res.data?.text || '';
    if (navigator.clipboard?.writeText) {
      await navigator.clipboard.writeText(text);
    } else {
      const ta = document.createElement('textarea');
      ta.value = text;
      document.body.appendChild(ta);
      ta.select();
      document.execCommand('copy');
      document.body.removeChild(ta);
    }
    ElMessage.success('已复制纯文本，可直接粘贴到钉钉文档');
  } catch (e: any) {
    ElMessage.error('复制失败：' + (e?.message || e));
  }
}

onMounted(() => {
  date.value = today();
  loadReport();
});
</script>

<style scoped>
.report-nav { display: flex; align-items: center; gap: 10px; padding: 10px 4px; flex-wrap: wrap; }
.report-range { color: #6b7280; font-size: 12px; }
.report-readonly { color: #9aa3b0; font-size: 12px; margin-left: auto; }
.report-block { margin-bottom: 14px; }
.report-block h4 { margin: 10px 0 6px; font-size: 13px; color: #1f2329; }
.report-empty { color: #9aa3b0; font-size: 13px; padding: 8px 12px; background: #f7f8fa; border: 1px dashed #e4e6eb; border-radius: 4px; }
</style>