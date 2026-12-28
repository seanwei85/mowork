<template>
  <div class="p-2 app-container mowork-dashboard-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Center Board</span>
            <h3>中心看板</h3>
            <p>五项 KPI 与需关注清单，逾期红色、停滞 7 天+ 提示。</p>
          </div>
          <div class="toolbar-actions">
            <el-button icon="Refresh" @click="getAll">刷新</el-button>
          </div>
        </div>
      </template>

      <el-row :gutter="12" v-loading="loading" class="kpi-row">
        <el-col :span="4" v-for="k in kpis" :key="k.key">
          <el-card shadow="never" class="kpi-card kpi-clickable" :class="{ 'is-danger': k.danger && k.value > 0 }" @click="jumpList(k.key)">
            <div class="kpi-value">{{ k.value }}</div>
            <div class="kpi-label">{{ k.label }}</div>
          </el-card>
        </el-col>
      </el-row>

      <el-divider content-position="left">需关注（{{ attention.length }}）</el-divider>

      <el-table :data="attention" border v-loading="loading">
        <el-table-column prop="code" label="编号" width="180" />
        <el-table-column label="类型" width="80" align="center">
          <template #default="{ row }">{{ row.type === 2 ? '问题' : row.type === 3 ? '工单' : '待办' }}</template>
        </el-table-column>
        <el-table-column prop="title" label="事项描述" min-width="240" show-overflow-tooltip />
        <el-table-column prop="assigneeName" label="责任人" width="110" />
        <el-table-column prop="dueDate" label="截止日" width="130" align="center">
          <template #default="{ row }">
            <span :class="{ 'is-overdue': row.overdue }">{{ row.dueDate || '—' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="原因" width="140" align="center">
          <template #default="{ row }">
            <el-tag type="danger">{{ row.reason }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { useRouter } from 'vue-router';
import request from '@/utils/request';

const router = useRouter();
const loading = ref(false);
const kpi = ref<Record<string, number>>({});
const attention = ref<any[]>([]);

const kpis = computed(() => [
  { key: 'total', label: '全部', value: Number(kpi.value.total ?? 0), danger: false },
  { key: 'inProgress', label: '进行中', value: Number(kpi.value.inProgress ?? 0), danger: false },
  { key: 'done', label: '已完成', value: Number(kpi.value.done ?? 0), danger: false },
  { key: 'overdue', label: '逾期', value: Number(kpi.value.overdue ?? 0), danger: true },
  { key: 'stalled', label: '停滞 7 天+', value: Number(kpi.value.stalled ?? 0), danger: true }
]);

/** 点数字筛明细（V3-7）：跳工单中心并带对应筛选 */
function jumpList(key: string) {
  const query: Record<string, string> = { view: 'work' };
  if (key === 'inProgress') query.openOnly = 'true';
  if (key === 'done') query.status = '3';
  if (key === 'overdue') query.overdueOnly = 'true';
  if (key === 'stalled') query.stalledOnly = 'true';
  router.push({ path: '/work/work-order', query });
}

async function getAll() {
  loading.value = true;
  try {
    const [k, att]: any[] = await Promise.all([
      request({ url: '/mowork/dashboard/kpi', method: 'get' }),
      request({ url: '/mowork/dashboard/attention', method: 'get' })
    ]);
    kpi.value = k.data || {};
    attention.value = att.data || [];
  } finally {
    loading.value = false;
  }
}

onMounted(getAll);
</script>

<style scoped>
.kpi-card {
  text-align: center;
}
.kpi-clickable {
  cursor: pointer;
}
.kpi-clickable:hover {
  border-color: var(--el-color-primary);
}
.kpi-value {
  font-size: 28px;
  font-weight: 700;
}
.kpi-label {
  margin-top: 4px;
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.kpi-card.is-danger .kpi-value {
  color: var(--el-color-danger);
}
.is-overdue {
  color: var(--el-color-danger);
  font-weight: 600;
}
</style>