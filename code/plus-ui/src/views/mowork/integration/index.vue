<template>
  <div class="p-2 app-container mowork-integration-page">
    <!-- 统计四数（V5-9）：本月调用 / 成功率 / 失败 / 合并 -->
    <el-row :gutter="12" class="stat-row">
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-kicker">本月调用</div>
          <div class="stat-value">{{ stats.monthCalls }}</div>
          <div class="stat-sub">今日 {{ stats.todayCalls }} 次</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-kicker">成功率</div>
          <div class="stat-value">{{ stats.successRate }}%</div>
          <div class="stat-sub">成功 {{ stats.successCount }} / 合并 {{ stats.mergedCount }}</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-kicker">失败</div>
          <div class="stat-value is-danger">{{ stats.failCount }}</div>
          <div class="stat-sub">可重试（≤3 次）</div>
        </el-card>
      </el-col>
      <el-col :span="6">
        <el-card shadow="hover" class="stat-card">
          <div class="stat-kicker">合并</div>
          <div class="stat-value is-warning">{{ stats.mergedCount }}</div>
          <div class="stat-sub">幂等命中 / 防骚扰拦截</div>
        </el-card>
      </el-col>
    </el-row>

    <!-- 配额监控（V5-7）：月用量看得到，≥80% 告警 -->
    <el-alert
      v-if="stats.quotaAlert"
      type="warning"
      :closable="false"
      show-icon
      class="mt-3"
      :title="`本月钉钉 API 用量已达 ${stats.usagePercent}%（${stats.monthCalls} / ${stats.monthQuota}），达到 80% 告警线`"
    />
    <div v-else class="quota-line mt-3">
      <span class="quota-kicker">本月配额用量</span>
      <el-progress
        :percentage="stats.usagePercent"
        :stroke-width="10"
        :show-text="false"
        :status="stats.usagePercent >= 80 ? 'warning' : 'success'"
        class="quota-bar"
      />
      <span class="quota-text">{{ stats.monthCalls }} / {{ stats.monthQuota }} 次（{{ stats.usagePercent }}%）</span>
    </div>

    <el-card shadow="hover" class="table-panel mt-3">
      <template #header>
        <div class="toolbar-shell">
          <div class="table-heading">
            <span class="panel-kicker">Integration Log</span>
            <h3>钉钉集成日志</h3>
            <p>记录待办 / 日程 / 工作通知的每次调用结果；失败记录可重试（最多 3 次）。</p>
          </div>
          <div class="toolbar-actions">
            <el-button icon="Refresh" @click="loadAll">刷新</el-button>
            <el-button v-hasPermi="['mowork:integration:retry']" type="warning" plain icon="RefreshRight" @click="handleRetryAll">批量重试失败</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" class="query-form">
        <el-form-item label="渠道">
          <el-select v-model="query.channel" placeholder="全部" clearable style="width: 130px">
            <el-option label="待办 todo" value="todo" />
            <el-option label="日程 calendar" value="calendar" />
            <el-option label="工作通知 message" value="message" />
          </el-select>
        </el-form-item>
        <el-form-item label="结果">
          <el-select v-model="query.result" placeholder="全部" clearable style="width: 130px">
            <el-option label="成功" value="success" />
            <el-option label="失败" value="fail" />
            <el-option label="合并" value="merged" />
          </el-select>
        </el-form-item>
        <el-form-item label="关键字">
          <el-input v-model="query.keyword" placeholder="业务号 / 接收人 / 错误" clearable style="width: 220px" @keyup.enter="handleQuery" />
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Search" @click="handleQuery">搜索</el-button>
          <el-button icon="Refresh" @click="resetQuery">重置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="loading" :data="rows" border>
        <el-table-column prop="createdAt" label="时间" width="170" />
        <el-table-column label="渠道" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="channelTag(row.channel)">{{ channelLabel(row.channel) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="业务" width="160">
          <template #default="{ row }">
            <span>{{ bizTypeLabel(row.bizType) }}</span>
            <span v-if="row.bizCode" class="text-muted"> · {{ row.bizCode }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="receiver" label="接收人" width="160" show-overflow-tooltip />
        <el-table-column label="结果" width="90" align="center">
          <template #default="{ row }">
            <el-tag :type="resultTag(row.result)">{{ resultLabel(row.result) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="errCode" label="错误码" width="110" show-overflow-tooltip />
        <el-table-column prop="errMsg" label="错误详情" min-width="220" show-overflow-tooltip />
        <el-table-column label="重试" width="150" align="center">
          <template #default="{ row }">
            <span>{{ row.retryCount ?? 0 }} 次</span>
            <div v-if="row.lastRetryAt" class="text-muted">{{ row.lastRetryAt }}</div>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="100" align="center" fixed="right">
          <template #default="{ row }">
            <el-button
              v-hasPermi="['mowork:integration:retry']"
              link
              type="primary"
              :disabled="!row.retryable"
              @click="handleRetry(row)"
            >重试</el-button>
          </template>
        </el-table-column>
      </el-table>

      <div class="pagination-wrap mt-3">
        <el-pagination
          v-model:current-page="pager.pageNum"
          v-model:page-size="pager.pageSize"
          :total="pager.total"
          :page-sizes="[10, 20, 50, 100]"
          layout="total, sizes, prev, pager, next, jumper"
          @size-change="handleQuery"
          @current-change="loadList"
        />
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import request from '@/utils/request';

const loading = ref(false);
const rows = ref<any[]>([]);
const stats = reactive({
  monthCalls: 0,
  successRate: 0,
  successCount: 0,
  failCount: 0,
  mergedCount: 0,
  todayCalls: 0,
  monthQuota: 10000,
  usagePercent: 0,
  quotaAlert: false,
});

const query = reactive({ channel: '', result: '', keyword: '' });
const pager = reactive({ pageNum: 1, pageSize: 20, total: 0 });

function channelLabel(c: string) {
  return c === 'todo' ? '待办' : c === 'calendar' ? '日程' : c === 'message' ? '工作通知' : c || '—';
}
function channelTag(c: string) {
  return c === 'todo' ? 'primary' : c === 'calendar' ? 'success' : c === 'message' ? 'info' : 'info';
}
function bizTypeLabel(t: string) {
  return t === 'work_item' ? '工作项' : t === 'meeting' ? '会议' : t === 'alarm' ? '告警' : t || '—';
}
function resultLabel(r: string) {
  return r === 'success' ? '成功' : r === 'fail' ? '失败' : r === 'merged' ? '合并' : r || '—';
}
function resultTag(r: string) {
  return r === 'success' ? 'success' : r === 'fail' ? 'danger' : r === 'merged' ? 'warning' : 'info';
}

async function loadStats() {
  const res: any = await request({ url: '/mowork/integration/stats', method: 'get' });
  const d = res?.data || {};
  stats.monthCalls = d.monthCalls ?? 0;
  stats.successRate = d.successRate ?? 0;
  stats.successCount = d.successCount ?? 0;
  stats.failCount = d.failCount ?? 0;
  stats.mergedCount = d.mergedCount ?? 0;
  stats.todayCalls = d.todayCalls ?? 0;
  stats.monthQuota = d.monthQuota ?? 10000;
  stats.usagePercent = d.usagePercent ?? 0;
  stats.quotaAlert = d.quotaAlert ?? false;
}

async function loadList() {
  loading.value = true;
  try {
    const res: any = await request({
      url: '/mowork/integration/list',
      method: 'get',
      params: {
        channel: query.channel || undefined,
        result: query.result || undefined,
        keyword: query.keyword || undefined,
        pageNum: pager.pageNum,
        pageSize: pager.pageSize,
      },
    });
    const d = res?.data;
    rows.value = d?.rows || (Array.isArray(d) ? d : []);
    pager.total = d?.total ?? rows.value.length;
  } finally {
    loading.value = false;
  }
}

function loadAll() {
  loadStats();
  loadList();
}

function handleQuery() {
  pager.pageNum = 1;
  loadList();
}

function resetQuery() {
  query.channel = '';
  query.result = '';
  query.keyword = '';
  pager.pageNum = 1;
  loadList();
}

async function handleRetry(row: any) {
  try {
    const res: any = await request({ url: `/mowork/integration/retry/${row.id}`, method: 'post' });
    const d = res?.data || {};
    if (d.ok) {
      ElMessage.success(d.merged ? '重试成功（幂等合并）' : '重试成功');
    } else {
      ElMessage.warning(`重试失败：${d.errCode || ''} ${d.errMsg || ''}`);
    }
    loadAll();
  } catch (e: any) {
    ElMessage.error(e?.message || '重试失败');
  }
}

function handleRetryAll() {
  ElMessageBox.confirm('确认批量重试所有失败记录（重试次数 < 3）吗？', '提示', { type: 'warning' })
    .then(async () => {
      const res: any = await request({ url: '/mowork/integration/retry-all', method: 'post' });
      const d = res?.data || {};
      ElMessage.success(`已重试 ${d.retried ?? 0} 条：成功 ${d.ok ?? 0}，失败 ${d.failed ?? 0}`);
      loadAll();
    })
    .catch(() => {});
}

onMounted(loadAll);
</script>

<style scoped>
.stat-row .stat-card {
  border-radius: 10px;
}
.stat-kicker {
  font-size: 12px;
  color: #909399;
}
.stat-value {
  font-size: 26px;
  font-weight: 700;
  margin: 4px 0;
}
.stat-value.is-danger {
  color: #f56c6c;
}
.stat-value.is-warning {
  color: #e6a23c;
}
.stat-sub {
  font-size: 12px;
  color: #909399;
}
.pagination-wrap {
  display: flex;
  justify-content: flex-end;
}
.quota-line {
  display: flex;
  align-items: center;
  gap: 10px;
  padding: 8px 12px;
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fafafa;
}
.quota-kicker {
  font-size: 12px;
  color: #909399;
  white-space: nowrap;
}
.quota-bar {
  flex: 1;
  min-width: 120px;
}
.quota-text {
  font-size: 12px;
  color: #606266;
  white-space: nowrap;
}
</style>