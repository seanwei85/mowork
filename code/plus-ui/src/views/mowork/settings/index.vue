<template>
  <div class="p-2 app-container mowork-settings-page">
    <!-- QA-13-1 / P13-1 备份到本机 -->
    <el-card shadow="hover" class="mb-3" id="settings-backup">
      <template #header>
        <div class="card-head">
          <div>
            <span class="card-kicker">Backup</span>
            <h3>备份与恢复</h3>
          </div>
          <el-button type="primary" icon="Download" @click="handleExportBackup">备份到本机（导出 JSON）</el-button>
        </div>
      </template>
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="导出的 JSON 含全部业务表；敏感字段（LLM apiKey）会被脱敏为 __REDACTED__。恢复前先试运行（dryRun）可校验文件是否可用。"
      />
      <div class="row-gap mt-3">
        <el-upload
          :auto-upload="false"
          :show-file-list="false"
          accept=".json,application/json"
          :on-change="handlePickFile"
        >
          <el-button icon="Upload">选择备份文件（.json）</el-button>
        </el-upload>
        <span v-if="pickedFile" class="file-name">{{ pickedFile.name }}</span>
        <el-button type="warning" plain :disabled="!pickedJson" :loading="restoring" @click="handleDryRun">试运行校验</el-button>
        <el-button type="danger" :disabled="!pickedJson" :loading="restoring" @click="handleRestore">从备份恢复</el-button>
      </div>
      <div v-if="dryResult" class="result-box mt-3">
        <div class="result-title">试运行结果</div>
        <pre class="result-pre">{{ JSON.stringify(dryResult, null, 2) }}</pre>
      </div>
    </el-card>

    <!-- P13-3 导出 / 导入 CSV -->
    <el-card shadow="hover" class="mb-3" id="settings-csv">
      <template #header>
        <div class="card-head">
          <div>
            <span class="card-kicker">CSV</span>
            <h3>导出 / 导入业务模块 CSV</h3>
          </div>
          <div class="row-gap">
            <el-select v-model="csvModule" style="width: 200px" placeholder="选择模块">
              <el-option v-for="m in csvModules" :key="m.key" :label="m.label" :value="m.key" />
            </el-select>
            <el-button icon="Download" :disabled="!csvModule" @click="handleExportCsv">导出 CSV</el-button>
            <el-upload
              :auto-upload="false"
              :show-file-list="false"
              accept=".csv,text/csv"
              :on-change="handlePickCsv"
            >
              <el-button icon="Upload" :disabled="!csvModule">选择 CSV 导入</el-button>
            </el-upload>
          </div>
        </div>
      </template>
      <el-alert
        type="warning"
        :closable="false"
        show-icon
        title="导入按 id 匹配：同 id 存在则更新，无则新增（自然键可匹配）；列不匹配的记录会被跳过并计数。"
      />
      <div v-if="csvResult" class="result-box mt-3">
        <div class="result-title">导入结果</div>
        <pre class="result-pre">{{ JSON.stringify(csvResult, null, 2) }}</pre>
      </div>
    </el-card>

    <!-- P13-4 自动备份 -->
    <el-card shadow="hover" class="mb-3" id="settings-autobackup">
      <template #header>
        <div class="card-head">
          <div>
            <span class="card-kicker">Auto Backup</span>
            <h3>自动备份</h3>
          </div>
          <div class="row-gap">
            <el-button icon="Promotion" type="primary" plain :loading="running" @click="handleRunBackup">立即备份一次</el-button>
            <el-button icon="Refresh" @click="loadBackups">刷新备份历史</el-button>
          </div>
        </div>
      </template>

      <el-form :inline="true" label-width="110px">
        <el-form-item label="开启自动备份">
          <el-switch v-model="autoForm.auto" />
        </el-form-item>
        <el-form-item label="触发频率">
          <el-select v-model="autoForm.freq" style="width: 190px" :disabled="!autoForm.auto">
            <el-option label="数据变化时（增量触发）" value="change" />
            <el-option label="每 1 分钟" value="1" />
            <el-option label="每 5 分钟" value="5" />
            <el-option label="每 15 分钟" value="15" />
            <el-option label="每 30 分钟" value="30" />
            <el-option label="每 60 分钟" value="60" />
          </el-select>
        </el-form-item>
        <el-form-item label="保留最近">
          <el-select v-model="autoForm.keep" style="width: 130px">
            <el-option label="20 份" :value="20" />
            <el-option label="40 份" :value="40" />
            <el-option label="80 份" :value="80" />
          </el-select>
        </el-form-item>
        <el-form-item>
          <el-button type="primary" icon="Check" :loading="savingAuto" @click="handleSaveAuto">保存配置</el-button>
        </el-form-item>
      </el-form>

      <el-table v-loading="backupLoading" :data="backups" border class="mt-3">
        <el-table-column prop="createdAt" label="备份时间" width="180" />
        <el-table-column label="类型" width="100" align="center">
          <template #default="{ row }">
            <el-tag :type="row.kind === 'auto' ? 'success' : 'info'">{{ row.kind === 'auto' ? '自动' : '手动' }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="label" label="标签" width="160" show-overflow-tooltip />
        <el-table-column prop="itemCount" label="记录数" width="110" align="center" />
        <el-table-column label="操作" width="200" align="center" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" @click="handleRestoreById(row)">恢复到此次</el-button>
            <el-button link type="danger" @click="handleDeleteBackup(row)">删除</el-button>
          </template>
        </el-table-column>
        <template #empty>
          <span class="text-muted">暂无备份历史，点击「立即备份一次」生成第一份。</span>
        </template>
      </el-table>
    </el-card>

    <!-- P13-6 提醒方式 -->
    <el-card shadow="hover" class="mb-3" id="settings-notify">
      <template #header>
        <div class="card-head">
          <div>
            <span class="card-kicker">Notify</span>
            <h3>提醒方式设置</h3>
          </div>
          <el-button type="primary" icon="Check" :loading="savingNotify" @click="handleSaveNotify">保存提醒设置</el-button>
        </div>
      </template>
      <div class="notify-row">
        <el-switch v-model="notifyForm.popup" active-text="页面内弹窗" />
        <el-switch v-model="notifyForm.sound" active-text="提示音" />
        <el-switch v-model="notifyForm.system" active-text="系统通知" />
      </div>
    </el-card>

    <!-- P13-7 清空 / 清除示例（二次确认） -->
    <el-card shadow="hover" id="settings-clear">
      <template #header>
        <div class="card-head">
          <div>
            <span class="card-kicker">Danger Zone</span>
            <h3>清空数据 / 清除示例数据</h3>
          </div>
        </div>
      </template>
      <el-alert
        type="error"
        :closable="false"
        show-icon
        title="清空会删除全部业务数据（工作项、记录、会议、告警、日志、里程碑、报表、广播、集成日志、备份历史），不可恢复！系统配置与字典保留。"
      />
      <div class="row-gap mt-3">
        <el-button type="danger" plain :loading="clearing" @click="handleClear">清空业务数据</el-button>
        <el-button type="warning" plain :loading="clearing" @click="handleRestoreSeed">清除示例数据（恢复初始种子）</el-button>
      </div>
      <div v-if="clearResult" class="result-box mt-3">
        <div class="result-title">执行结果</div>
        <pre class="result-pre">{{ JSON.stringify(clearResult, null, 2) }}</pre>
      </div>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, reactive, ref } from 'vue';
import { ElMessage, ElMessageBox } from 'element-plus';
import request from '@/utils/request';

// ---------- 备份 ----------
const pickedFile = ref<any>(null);
const pickedJson = ref('');
const restoring = ref(false);
const dryResult = ref<any>(null);

async function handleExportBackup() {
  try {
    const res: any = await request({ url: '/mowork/settings/backup/export', method: 'get' });
    const payload = res?.data ?? {};
    const text = JSON.stringify(payload, null, 2);
    const blob = new Blob([text], { type: 'application/json' });
    const ts = new Date().toISOString().replace(/[:.]/g, '-').slice(0, 19);
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `mowork-backup-${ts}.json`;
    a.click();
    URL.revokeObjectURL(a.href);
    ElMessage.success('已导出备份 JSON');
  } catch (e: any) {
    ElMessage.error(e?.message || '导出失败');
  }
}

function handlePickFile(file: any) {
  pickedFile.value = file.raw || file;
  const reader = new FileReader();
  reader.onload = () => {
    pickedJson.value = String(reader.result || '');
  };
  reader.readAsText(file.raw || file);
}

async function handleDryRun() {
  if (!pickedJson.value) return;
  restoring.value = true;
  dryResult.value = null;
  try {
    const res: any = await request({
      url: '/mowork/settings/backup/restore',
      method: 'post',
      data: { json: pickedJson.value, dryRun: true },
    });
    dryResult.value = res?.data ?? res;
    ElMessage.success('试运行通过，文件可用');
  } catch (e: any) {
    ElMessage.error(e?.message || '试运行失败');
  } finally {
    restoring.value = false;
  }
}

function handleRestore() {
  if (!pickedJson.value) return;
  ElMessageBox.confirm('将用该备份覆盖当前业务数据，不可恢复，确认继续吗？', '危险操作', {
    type: 'warning',
    confirmButtonText: '确认恢复',
    cancelButtonText: '取消',
  })
    .then(async () => {
      restoring.value = true;
      dryResult.value = null;
      try {
        const res: any = await request({
          url: '/mowork/settings/backup/restore',
          method: 'post',
          data: { json: pickedJson.value, dryRun: false },
        });
        dryResult.value = res?.data ?? res;
        ElMessage.success('恢复完成');
        loadBackups();
      } catch (e: any) {
        ElMessage.error(e?.message || '恢复失败');
      } finally {
        restoring.value = false;
      }
    })
    .catch(() => {});
}

// ---------- CSV ----------
const csvModules = ref<any[]>([]);
const csvModule = ref('');
const csvResult = ref<any>(null);

async function loadCsvModules() {
  const res: any = await request({ url: '/mowork/settings/csv/modules', method: 'get' });
  csvModules.value = res?.data || [];
  if (!csvModule.value && csvModules.value.length) {
    csvModule.value = csvModules.value[0].key;
  }
}

async function handleExportCsv() {
  if (!csvModule.value) return;
  try {
    const res: any = await request({
      url: '/mowork/settings/csv/export',
      method: 'get',
      params: { module: csvModule.value },
    });
    const text = typeof res === 'string' ? res : res?.data ?? '';
    const blob = new Blob([text], { type: 'text/csv;charset=utf-8' });
    const a = document.createElement('a');
    a.href = URL.createObjectURL(blob);
    a.download = `${csvModule.value}.csv`;
    a.click();
    URL.revokeObjectURL(a.href);
    ElMessage.success('已导出 CSV');
  } catch (e: any) {
    ElMessage.error(e?.message || '导出失败');
  }
}

function handlePickCsv(file: any) {
  if (!csvModule.value) return;
  const reader = new FileReader();
  reader.onload = async () => {
    const csv = String(reader.result || '');
    try {
      const res: any = await request({
        url: '/mowork/settings/csv/import',
        method: 'post',
        params: { module: csvModule.value },
        data: { csv },
      });
      csvResult.value = res?.data ?? res;
      ElMessage.success('CSV 导入完成');
    } catch (e: any) {
      ElMessage.error(e?.message || '导入失败');
    }
  };
  reader.readAsText(file.raw || file);
}

// ---------- 自动备份 ----------
const autoForm = reactive({ auto: false, freq: 'change', keep: 20 });
const savingAuto = ref(false);
const running = ref(false);
const backupLoading = ref(false);
const backups = ref<any[]>([]);

async function loadAutoConfig() {
  const res: any = await request({ url: '/mowork/settings/autobackup', method: 'get' });
  const d = res?.data || {};
  autoForm.auto = !!d.auto;
  autoForm.freq = String(d.freq ?? 'change');
  autoForm.keep = Number(d.keep ?? 20);
}

async function loadBackups() {
  backupLoading.value = true;
  try {
    const res: any = await request({ url: '/mowork/settings/autobackup/list', method: 'get' });
    backups.value = res?.data || [];
  } finally {
    backupLoading.value = false;
  }
}

async function handleSaveAuto() {
  savingAuto.value = true;
  try {
    const res: any = await request({
      url: '/mowork/settings/autobackup',
      method: 'put',
      data: { auto: autoForm.auto, freq: autoForm.freq, keep: autoForm.keep },
    });
    const d = res?.data || {};
    autoForm.auto = !!d.auto;
    autoForm.freq = String(d.freq ?? autoForm.freq);
    autoForm.keep = Number(d.keep ?? autoForm.keep);
    ElMessage.success('自动备份配置已保存');
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  } finally {
    savingAuto.value = false;
  }
}

async function handleRunBackup() {
  running.value = true;
  try {
    const res: any = await request({ url: '/mowork/settings/autobackup/run', method: 'post' });
    const d = res?.data || {};
    ElMessage.success(`已生成备份（记录数 ${d.itemCount ?? d.totalRows ?? 0}）`);
    loadBackups();
  } catch (e: any) {
    ElMessage.error(e?.message || '备份失败');
  } finally {
    running.value = false;
  }
}

function handleRestoreById(row: any) {
  ElMessageBox.confirm(`将用 ${row.createdAt} 的备份覆盖当前数据，不可恢复，确认继续吗？`, '危险操作', {
    type: 'warning',
    confirmButtonText: '确认恢复',
  })
    .then(async () => {
      try {
        const res: any = await request({ url: `/mowork/settings/autobackup/${row.id}/restore`, method: 'post' });
        dryResult.value = res?.data ?? res;
        ElMessage.success('已从备份历史恢复');
        loadBackups();
      } catch (e: any) {
        ElMessage.error(e?.message || '恢复失败');
      }
    })
    .catch(() => {});
}

function handleDeleteBackup(row: any) {
  ElMessageBox.confirm(`确认删除 ${row.createdAt} 的备份吗？`, '提示', { type: 'warning' })
    .then(async () => {
      try {
        await request({ url: `/mowork/settings/autobackup/${row.id}`, method: 'delete' });
        ElMessage.success('已删除');
        loadBackups();
      } catch (e: any) {
        ElMessage.error(e?.message || '删除失败');
      }
    })
    .catch(() => {});
}

// ---------- 提醒方式 ----------
const notifyForm = reactive({ popup: true, sound: true, system: true });
const savingNotify = ref(false);

async function loadNotify() {
  const res: any = await request({ url: '/mowork/settings/notify', method: 'get' });
  const d = res?.data || {};
  notifyForm.popup = !!d.popup;
  notifyForm.sound = !!d.sound;
  notifyForm.system = !!d.system;
}

async function handleSaveNotify() {
  savingNotify.value = true;
  try {
    await request({
      url: '/mowork/settings/notify',
      method: 'put',
      data: { popup: notifyForm.popup, sound: notifyForm.sound, system: notifyForm.system },
    });
    ElMessage.success('提醒设置已保存');
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  } finally {
    savingNotify.value = false;
  }
}

// ---------- 清空 ----------
const clearing = ref(false);
const clearResult = ref<any>(null);

function handleClear() {
  ElMessageBox.confirm(
    '清空会删除全部业务数据，且不可恢复。请再次确认：真的要清空业务数据吗？',
    '二次确认',
    { type: 'error', confirmButtonText: '清空', cancelButtonText: '取消' }
  )
    .then(() => {
      ElMessageBox.confirm('最后确认：清空后不可撤销，继续？', '最后确认', {
        type: 'error',
        confirmButtonText: '确认清空',
        cancelButtonText: '取消',
      })
        .then(async () => {
          clearing.value = true;
          clearResult.value = null;
          try {
            const res: any = await request({ url: '/mowork/settings/clear', method: 'post', params: { type: 'clear' } });
            clearResult.value = res?.data ?? res;
            ElMessage.success('已清空业务数据');
          } catch (e: any) {
            ElMessage.error(e?.message || '清空失败');
          } finally {
            clearing.value = false;
          }
        })
        .catch(() => {});
    })
    .catch(() => {});
}

function handleRestoreSeed() {
  ElMessageBox.confirm('「清除示例数据」会恢复平台初始种子数据，确认继续吗？', '二次确认', {
    type: 'warning',
    confirmButtonText: '确认',
  })
    .then(async () => {
      clearing.value = true;
      clearResult.value = null;
      try {
        const res: any = await request({
          url: '/mowork/settings/clear',
          method: 'post',
          params: { type: 'restore-seed' },
        });
        clearResult.value = res?.data ?? res;
        ElMessage.success('已执行');
      } catch (e: any) {
        ElMessage.error(e?.message || '执行失败');
      } finally {
        clearing.value = false;
      }
    })
    .catch(() => {});
}

onMounted(async () => {
  await Promise.all([loadAutoConfig(), loadBackups(), loadNotify(), loadCsvModules()]);
});
</script>

<style scoped>
.card-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 12px;
  flex-wrap: wrap;
}
.card-kicker {
  font-size: 12px;
  color: #909399;
  letter-spacing: 0.5px;
}
.card-head h3 {
  margin: 2px 0 0;
  font-size: 16px;
}
.row-gap {
  display: flex;
  align-items: center;
  gap: 8px;
  flex-wrap: wrap;
}
.file-name {
  font-size: 12px;
  color: #606266;
  max-width: 220px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}
.result-box {
  border: 1px solid #ebeef5;
  border-radius: 8px;
  background: #fafafa;
  padding: 10px 12px;
}
.result-title {
  font-size: 12px;
  color: #909399;
  margin-bottom: 6px;
}
.result-pre {
  margin: 0;
  font-size: 12px;
  line-height: 1.5;
  max-height: 260px;
  overflow: auto;
  white-space: pre-wrap;
  word-break: break-all;
}
.notify-row {
  display: flex;
  align-items: center;
  gap: 28px;
  flex-wrap: wrap;
}
.text-muted {
  color: #909399;
}
.mb-3 {
  margin-bottom: 12px;
}
.mt-3 {
  margin-top: 12px;
}
</style>