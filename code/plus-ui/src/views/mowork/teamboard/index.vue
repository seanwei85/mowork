<template>
  <div class="p-2 app-container mowork-teamboard-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Team Board</span>
            <h3>团队看板</h3>
            <p>组织树（我管辖部门子树）/ 业务树（我派的单）双口径，可下钻到个人。</p>
          </div>
          <div class="toolbar-actions">
            <el-radio-group v-model="scope" @change="refresh" size="default">
              <el-radio-button value="org">组织树</el-radio-button>
              <el-radio-button value="biz">业务树</el-radio-button>
            </el-radio-group>
            <el-button icon="Refresh" @click="refresh">刷新</el-button>
          </div>
        </div>
      </template>

      <el-alert v-if="!isLeader && scope === 'org'" type="info" :closable="false" class="mb-3"
        title="你当前不是任何部门主管，组织树为空；可切换到「业务树」查看你派出的单。" />

      <div class="kpi-row-flex" v-loading="loading">
        <el-card shadow="never" class="kpi-card" v-for="k in kpis" :key="k.key"
          :class="{ 'is-danger': k.danger && Number(kpi[k.key] || 0) > 0 }">
          <div class="kpi-value">{{ kpi[k.key] ?? 0 }}</div>
          <div class="kpi-label">{{ k.label }}</div>
        </el-card>
      </div>

      <el-divider content-position="left">按人聚合</el-divider>

      <el-table :data="members" border v-loading="loading">
        <el-table-column prop="memberName" label="成员" width="130" />
        <el-table-column prop="open" label="在办" width="90" align="center" />
        <el-table-column prop="pendingAccept" label="待验收" width="90" align="center" />
        <el-table-column prop="overdue" label="逾期" width="90" align="center">
          <template #default="{ row }">
            <span :class="{ 'is-overdue': row.overdue > 0 }">{{ row.overdue }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="stalled" label="停滞 7 天+" width="110" align="center">
          <template #default="{ row }">
            <span :class="{ 'is-overdue': row.stalled > 0 }">{{ row.stalled }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="total" label="全部" width="90" align="center" />
        <el-table-column label="操作" width="120" align="center">
          <template #default="{ row }">
            <el-button link type="primary" icon="View" @click="drill(row)">下钻</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div v-if="drillVisible" class="mt-4">
        <el-divider content-position="left">下钻 · {{ drillTitle }}</el-divider>
        <el-table :data="drillList" border v-loading="drillLoading">
          <el-table-column prop="code" label="编号" width="180" />
          <el-table-column prop="title" label="事项描述" min-width="240" show-overflow-tooltip />
          <el-table-column label="状态" width="100" align="center">
            <template #default="{ row }">{{ row.status === 3 ? '已闭环' : row.status === 2 ? '待验收' : '在办' }}</template>
          </el-table-column>
          <el-table-column prop="dueDate" label="截止日" width="130" align="center" />
        </el-table>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, ref } from 'vue';
import { ElMessage } from 'element-plus';
import request from '@/utils/request';

const loading = ref(false);
const scope = ref<'org' | 'biz'>('org');
const kpi = ref<Record<string, number>>({});
const members = ref<any[]>([]);
const isLeader = ref(false);

const drillVisible = ref(false);
const drillLoading = ref(false);
const drillTitle = ref('');
const drillList = ref<any[]>([]);

const kpis = computed(() => [
  { key: 'total', label: '全部', danger: false },
  { key: 'inProgress', label: '进行中', danger: false },
  { key: 'pendingAccept', label: '待验收', danger: false },
  { key: 'overdue', label: '逾期', danger: true },
  { key: 'stalled', label: '停滞 7 天+', danger: true }
]);

async function refresh() {
  loading.value = true;
  try {
    const [k, m]: any[] = await Promise.all([
      request({ url: '/mowork/teamboard/kpi', method: 'get', params: { scope: scope.value } }),
      request({ url: '/mowork/teamboard/by-member', method: 'get', params: { scope: scope.value } })
    ]);
    kpi.value = k.data || {};
    members.value = m.data || [];
    drillVisible.value = false;
  } finally {
    loading.value = false;
  }
}

async function checkLeader() {
  try {
    const res: any = await request({ url: '/mowork/teamboard/is-leader', method: 'get' });
    isLeader.value = !!res.data?.leader;
  } catch {
    isLeader.value = false;
  }
}

async function drill(row: any) {
  drillTitle.value = row.memberName;
  drillVisible.value = true;
  drillLoading.value = true;
  try {
    const res: any = await request({ url: '/mowork/teamboard/drill', method: 'get', params: { scope: scope.value, memberId: row.memberId } });
    drillList.value = res.data || [];
  } catch (e: any) {
    ElMessage.error(e?.message || '无权查看该成员');
    drillVisible.value = false;
  } finally {
    drillLoading.value = false;
  }
}

onMounted(async () => {
  await checkLeader();
  await refresh();
});
</script>

<style scoped>
.kpi-row-flex {
  display: flex;
  gap: 12px;
}
.kpi-row-flex .kpi-card {
  flex: 1;
}
.kpi-card {
  text-align: center;
}
.kpi-value {
  font-size: 26px;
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