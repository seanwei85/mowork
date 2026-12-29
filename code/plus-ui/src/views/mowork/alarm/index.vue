<template>
  <div class="p-2 app-container mowork-alarm-page">
    <el-card shadow="hover" class="table-panel">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">DCIM Alarm</span>
            <h3>DCIM 异常接入</h3>
            <p>DCIM 告警只读镜像（平台侧不修改）；Phase 8 接 DCIM 北向 API 后由同步任务写入。</p>
          </div>
          <div class="toolbar-actions">
            <el-button icon="Refresh" @click="load">刷新</el-button>
          </div>
        </div>
      </template>

      <div v-if="connected === false" class="dcim-empty">
        <el-empty description="DCIM 未接入">
          <template #default>
            <p class="dcim-empty-tip">当前未接入 DCIM 北向 API，暂无真实告警数据（Phase 8 接入后由每 5 分钟同步任务写入）。</p>
            <p class="dcim-empty-tip">接入前：工作台「DCIM 今日告警」卡片显示占位文案；告警口径为「未闭环条数 + 最高级别」。</p>
            <el-button type="primary" plain size="small" @click="load">刷新状态</el-button>
          </template>
        </el-empty>
      </div>
      <el-table v-else v-loading="loading" :data="rows" border>
        <el-table-column prop="alarmCode" label="告警号" width="190" />
        <el-table-column label="级别" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="row.severity === 1 ? 'danger' : row.severity === 2 ? 'warning' : 'info'">{{ row.levelName || '—' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="title" label="告警标题" min-width="240" show-overflow-tooltip />
        <el-table-column prop="metric" label="实测值/阈值" min-width="150" show-overflow-tooltip />
        <el-table-column prop="siteName" label="机房" width="130" />
        <el-table-column prop="deviceName" label="设备" width="120" />
        <el-table-column prop="alarmTime" label="告警时间" width="170" />
        <el-table-column label="状态" width="110" align="center">
          <template #default="{ row }">
            <el-tag :type="row.status === 4 ? 'success' : row.status === 1 ? 'danger' : 'info'">{{ statusLabel(row.status) }}</el-tag>
          </template>
        </el-table-column>
      </el-table>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref } from 'vue';
import request from '@/utils/request';

const loading = ref(false);
const rows = ref<any[]>([]);
const connected = ref<boolean | null>(null);

function statusLabel(s: number) {
  return s === 1 ? '待处理' : s === 2 ? '已转工单' : s === 3 ? '已合并' : s === 4 ? '已恢复' : '—';
}

async function load() {
  loading.value = true;
  try {
    const res: any = await request({ url: '/mowork/alarm/list', method: 'get' });
    rows.value = res.data || [];
    // DCIM 接入状态取自工作台告警卡（Phase 7 口径：mowork.dcim.enabled=true 且镜像表有数据才算接入）
    try {
      const card: any = await request({ url: '/mowork/workspace/alarm-card', method: 'get' });
      connected.value = card.data?.connected !== false;
    } catch {
      connected.value = true;
    }
  } finally {
    loading.value = false;
  }
}

onMounted(load);
</script>

<style scoped>
.dcim-empty { padding: 40px 0; }
.dcim-empty-tip { font-size: 13px; color: var(--el-text-color-secondary); margin: 4px 0; }
</style>