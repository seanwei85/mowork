<template>
  <div class="p-2 app-container mowork-workspace-page">
    <!-- 顶部广播跑马灯（V4-6） -->
    <div v-if="showMarquee" class="marquee" id="wsMarquee" @mouseenter="marqueePaused = true" @mouseleave="marqueePaused = false">
      <span class="marquee-tag">广播</span>
      <div class="marquee-track" :class="{ paused: marqueePaused }">
        <div class="marquee-inner">
          <template v-for="(b, i) in broadcasts" :key="b.id">
            <span class="marquee-item" :class="{ pinned: b.pinned === 1 }">
              <b v-if="b.pinned === 1">置顶</b>{{ b.title }}：{{ b.content }}
            </span>
            <span v-if="i < broadcasts.length - 1" class="marquee-sep">|</span>
          </template>
        </div>
      </div>
      <el-button link size="small" class="marquee-close" @click="closeMarqueeToday">今日关闭</el-button>
    </div>

    <!-- 提前提醒条（V4-4） -->
    <div v-if="reminders.length" class="reminder-bar" id="wsReminder">
      <el-icon class="reminder-icon"><Bell /></el-icon>
      <span class="reminder-label">提醒</span>
      <span v-for="(r, i) in reminders" :key="i" class="reminder-item">
        <template v-if="r.kind === 'meeting'">「{{ r.title }}」{{ r.minutesLeft }} 分钟后开始{{ r.location ? '（' + r.location + '）' : '' }}</template>
        <template v-else>「{{ r.code }}」{{ r.title }} 今天到期</template>
      </span>
    </div>

    <!-- 日期卡 + 实时时钟 + 天气卡（V4-1 / V4-3） -->
    <div class="card top-bar">
      <div class="top-left">
        <div class="date-line">
          <b class="date-text">{{ dateText }}</b>
          <span class="clock-text" id="wsClock">{{ clockText }}</span>
        </div>
        <div class="top-divider"></div>
        <div class="weather-box" v-if="weatherOn">
          <div v-if="weather" class="weather-main">
            <span class="weather-temp">{{ weather.temp }}°</span>
            <div class="weather-info">
              <div>{{ city }} · {{ weather.condition }} · {{ weather.windDir }} {{ weather.windLevel }}级</div>
              <div class="weather-sub">湿度 {{ weather.humidity }}%
                <template v-if="offline"> · <span class="offline-tag">离线 · 上次结果{{ cachedAt ? '（' + cachedAt + '）' : '' }}</span></template>
              </div>
            </div>
          </div>
          <div v-else class="weather-empty">
            {{ offline ? '离线 · 无上次结果' : '天气加载中…' }}
          </div>
          <div v-if="weather && weather.days && weather.days.length" class="weather-days">
            <div v-for="d in weather.days" :key="d.date" class="weather-day">
              <div>{{ dayLabel(d.date) }}</div>
              <div class="weather-day-cond">{{ d.condition }}</div>
              <div>{{ d.high }}° / {{ d.low }}°</div>
            </div>
          </div>
          <el-button link size="small" @click="weatherSetVisible = !weatherSetVisible">⚙ 天气设置</el-button>
        </div>
        <div v-else class="weather-box">
          <span class="text-muted">天气已关闭</span>
          <el-button link size="small" @click="weatherSetVisible = !weatherSetVisible">⚙ 天气设置</el-button>
        </div>
      </div>
    </div>

    <!-- 天气设置面板（P13-5） -->
    <div v-if="weatherSetVisible" class="card weather-set">
      <b>天气设置</b>
      <label>开关 <el-switch v-model="wform.weatherEnabled" :active-value="1" :inactive-value="0" /></label>
      <label>城市 <el-input v-model="wform.city" size="small" style="width: 110px" /></label>
      <label>刷新间隔
        <el-select v-model="wform.refreshMin" size="small" style="width: 100px">
          <el-option :value="15" label="15 分钟" />
          <el-option :value="30" label="30 分钟" />
          <el-option :value="60" label="60 分钟" />
        </el-select>
      </label>
      <label>纬度 <el-input v-model="wform.lat" size="small" style="width: 110px" /></label>
      <label>经度 <el-input v-model="wform.lon" size="small" style="width: 110px" /></label>
      <el-button size="small" type="primary" @click="saveWeatherPref">应用</el-button>
      <el-button size="small" @click="lookupCity">查坐标</el-button>
      <el-button size="small" @click="refreshWeather">刷新</el-button>
      <span class="text-muted">只向天气服务发经纬度，不传任何业务数据</span>
    </div>

    <!-- 四 KPI 卡（V4-1 / V4-2 可下钻） -->
    <div class="kpi-row" v-loading="loading">
      <div class="kpi-card" @click="jumpKpi('todayDue')">
        <div class="kpi-value">{{ kpis.todayDue }}</div>
        <div class="kpi-label">今日待办</div>
      </div>
      <div class="kpi-card" @click="jumpKpi('openCount')">
        <div class="kpi-value">{{ kpis.openCount }}</div>
        <div class="kpi-label">未完成待办</div>
      </div>
      <div class="kpi-card" @click="jumpKpi('weekProgress')">
        <div class="kpi-value">{{ kpis.weekProgress }}</div>
        <div class="kpi-label">本周进展</div>
      </div>
      <div class="kpi-card" @click="jumpKpi('todayMeeting')">
        <div class="kpi-value">{{ kpis.todayMeeting }}</div>
        <div class="kpi-label">今日日程</div>
      </div>
    </div>

    <!-- 未闭环总览（V4-1 / P5-8） -->
    <div class="card open-overview" @click="jumpOpen">
      <span class="open-total">未闭环事项 <b>{{ openOverview.total }}</b></span>
      <span class="open-sub">其中逾期 <b class="danger">{{ openOverview.overdue }}</b></span>
      <span class="open-sub">停滞 7 天+ <b class="danger">{{ openOverview.stalled }}</b></span>
      <span class="open-link">查看全部 →</span>
    </div>

    <div class="grid2">
      <!-- 今天要做（V4-5 可直接勾选完成） -->
      <div class="card">
        <div class="card-head">
          <h3>今天要做</h3>
          <span class="card-sub">到期 + 逾期优先</span>
          <span class="card-link" @click="jumpOpen">全部 →</span>
        </div>
        <div class="todo-list">
          <div v-if="!todayList.length" class="empty-tip">暂无待办</div>
          <div v-for="t in todayList" :key="t.id" class="todo-row">
            <el-checkbox :model-value="false" :disabled="t.status === 3" @change="completeTodo(t)" />
            <span class="todo-title" @click="openDetail(t.id)">{{ t.title }}</span>
            <el-tag size="small" :type="t.type === 2 ? 'danger' : t.type === 3 ? 'primary' : 'info'">{{ typeLabel(t.type) }}</el-tag>
            <span class="todo-due" :class="{ overdue: t.overdue }">{{ t.dueDate || '—' }}{{ t.overdue ? ' 逾期' : '' }}</span>
            <span class="todo-assignee">{{ t.assigneeName || '—' }}</span>
          </div>
        </div>
      </div>

      <!-- DCIM 今日告警卡（V4-1 / P5-6 可下钻；Phase 7 V7-1 占位：未接入显示「DCIM 未接入」） -->
      <div class="card">
        <div class="card-head">
          <h3>DCIM 今日告警</h3>
          <span class="card-sub" v-if="alarmCard.connected !== false">未闭环 {{ alarmCard.openCount }} 条 · 最高级别 {{ alarmCard.highestLevelName || '无' }}</span>
          <span class="card-sub" v-else>最高级别 {{ alarmCard.highestLevelName || '无' }}</span>
          <span class="card-link" @click="jumpAlarm">全部 →</span>
        </div>
        <div v-if="alarmCard.connected === false" class="dcim-placeholder" @click="jumpAlarm">
          <div class="dcim-placeholder-title">DCIM 未接入</div>
          <div class="dcim-placeholder-hint">{{ alarmCard.hint || 'Phase 8 接入 DCIM 北向 API 后显示真实告警' }}</div>
          <el-button type="primary" link size="small">前往 DCIM 异常接入 →</el-button>
        </div>
        <div v-else class="alarm-list">
          <div v-if="!alarmCard.items || !alarmCard.items.length" class="empty-tip">暂无未闭环告警</div>
          <div v-for="a in alarmCard.items" :key="a.id" class="alarm-row" @click="jumpAlarm">
            <el-tag size="small" :type="a.severity === 1 ? 'danger' : a.severity === 2 ? 'warning' : 'info'">{{ a.levelName }}</el-tag>
            <span class="alarm-title">{{ a.title }}</span>
            <span class="alarm-site">{{ a.siteName || '—' }}</span>
          </div>
        </div>
      </div>
    </div>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted, onUnmounted, reactive, ref } from 'vue';
import { useRouter } from 'vue-router';
import { ElMessage } from 'element-plus';
import { Bell } from '@element-plus/icons-vue';
import request from '@/utils/request';
import { useUserStore } from '@/store/modules/user';

const router = useRouter();
const userStore = useUserStore();
const loading = ref(false);

// ---------- 日期卡 + 实时时钟 ----------
const nowRef = ref(new Date());
let clockTimer: any = null;
const dateText = computed(() => {
  const d = nowRef.value;
  return `${d.getFullYear()}年${d.getMonth() + 1}月${d.getDate()}日 ${weekday(d.getDay())}`;
});
const clockText = computed(() => {
  const d = nowRef.value;
  const p = (n: number) => String(n).padStart(2, '0');
  return `${p(d.getHours())}:${p(d.getMinutes())}:${p(d.getSeconds())}`;
});
function weekday(n: number) {
  return ['星期日', '星期一', '星期二', '星期三', '星期四', '星期五', '星期六'][n];
}
function dayLabel(dateStr: string) {
  const today = new Date();
  const d = new Date(dateStr + 'T00:00:00');
  const diff = Math.round((d.getTime() - new Date(today.getFullYear(), today.getMonth(), today.getDate()).getTime()) / 86400000);
  if (diff === 0) return '今天';
  if (diff === 1) return '明天';
  return `${d.getMonth() + 1}日`;
}

// ---------- 总览 ----------
const kpis = ref<Record<string, number>>({});
const todayList = ref<any[]>([]);
const openOverview = ref<Record<string, number>>({ total: 0, overdue: 0, stalled: 0 });
const alarmCard = ref<any>({ connected: false, hint: '', openCount: 0, totalCount: 0, urgentCount: 0, highestLevel: null, highestLevelName: '无', items: [] });
const reminders = ref<any[]>([]);
const broadcasts = ref<any[]>([]);

// ---------- 广播跑马灯 ----------
const marqueePaused = ref(false);
const marqueeClosedKey = ref(localStorage.getItem('mowork_marquee_closed') || '');
function todayKey() {
  const d = new Date();
  return `${d.getFullYear()}-${d.getMonth() + 1}-${d.getDate()}`;
}
const showMarquee = computed(() => {
  if (!broadcasts.value.length) return false;
  return marqueeClosedKey.value !== todayKey();
});
function closeMarqueeToday() {
  marqueeClosedKey.value = todayKey();
  localStorage.setItem('mowork_marquee_closed', todayKey());
  ElMessage.success('今天不再显示广播跑马灯，明天自动恢复');
}

// ---------- 天气 ----------
const weather = ref<any>(null);
const weatherOn = ref(true);
const city = ref('南京');
const offline = ref(false);
const cachedAt = ref<string | null>(null);
const weatherSetVisible = ref(false);
const wform = reactive({ weatherEnabled: 1, city: '南京', lat: 32.06, lon: 118.8, refreshMin: 30 });

async function loadWeather() {
  try {
    const res: any = await request({ url: '/mowork/weather/current', method: 'get' });
    const d = res.data || {};
    weatherOn.value = d.weatherEnabled !== 0;
    city.value = d.city || '南京';
    offline.value = !!d.offline;
    cachedAt.value = d.cachedAt || null;
    weather.value = d.weather || null;
    wform.weatherEnabled = d.weatherEnabled === 0 ? 0 : 1;
    wform.city = d.city || '南京';
    wform.lat = Number(d.lat ?? 32.06);
    wform.lon = Number(d.lon ?? 118.8);
    wform.refreshMin = d.refreshMin || 30;
  } catch {
    offline.value = true;
  }
}

async function saveWeatherPref() {
  try {
    await request({ url: '/mowork/weather/pref', method: 'put', data: { ...wform } });
    ElMessage.success('天气设置已保存');
    await loadWeather();
  } catch (e: any) {
    ElMessage.error(e?.message || '保存失败');
  }
}
async function lookupCity() {
  if (!wform.city) return;
  try {
    const res: any = await request({ url: '/mowork/weather/geocode', method: 'get', params: { name: wform.city } });
    const first = res.data?.results?.[0];
    if (first) {
      wform.lat = Number(first.latitude);
      wform.lon = Number(first.longitude);
      ElMessage.success(`已查到 ${wform.city}：${wform.lat}, ${wform.lon}`);
    } else {
      ElMessage.warning('未查到该城市');
    }
  } catch (e: any) {
    ElMessage.error(e?.message || '城市查询失败（网络不可用）');
  }
}
async function refreshWeather() {
  try {
    const res: any = await request({ url: '/mowork/weather/refresh', method: 'post' });
    const d = res.data || {};
    offline.value = !!d.offline;
    cachedAt.value = d.cachedAt || null;
    weather.value = d.weather || null;
    ElMessage.success('已刷新');
  } catch (e: any) {
    ElMessage.error(e?.message || '刷新失败');
  }
}

// ---------- 总览加载 ----------
async function loadOverview() {
  loading.value = true;
  try {
    const res: any = await request({ url: '/mowork/workspace/overview', method: 'get' });
    const d = res.data || {};
    kpis.value = d.kpis || {};
    todayList.value = d.todayList || [];
    openOverview.value = d.openOverview || { total: 0, overdue: 0, stalled: 0 };
    alarmCard.value = d.alarmCard || alarmCard.value;
    reminders.value = d.reminders || [];
    broadcasts.value = d.broadcasts || [];
  } finally {
    loading.value = false;
  }
}

// ---------- KPI 下钻（V4-2） ----------
function jumpKpi(key: string) {
  if (key === 'todayDue') {
    router.push({ path: '/work/work-order', query: { view: 'work', dueToday: 'true' } });
    return;
  }
  if (key === 'openCount') {
    router.push({ path: '/work/work-order', query: { view: 'work', openOnly: 'true' } });
    return;
  }
  if (key === 'weekProgress') {
    router.push({ path: '/work/log' });
    return;
  }
  if (key === 'todayMeeting') {
    router.push({ path: '/work/work-order', query: { view: 'work', meetingToday: 'true' } });
  }
}
function jumpOpen() {
  router.push({ path: '/work/work-order', query: { view: 'work', openOnly: 'true' } });
}
function jumpAlarm() {
  router.push({ path: '/work/alarm' });
}

async function openDetail(id: any) {
  router.push({ path: '/work/work-order', query: { view: 'work' } });
}

// ---------- 今天要做：直接勾选完成（V4-5） ----------
async function completeTodo(t: any) {
  try {
    await request({ url: `/mowork/item/${t.id}/status`, method: 'put', data: { status: 3 } });
    ElMessage.success('已标记完成');
    await loadOverview();
  } catch (e: any) {
    ElMessage.error(e?.message || '操作失败（参与人未全部完成时不能闭环）');
  }
}

function typeLabel(t: number) {
  return t === 2 ? '问题' : t === 3 ? '工单' : '待办';
}

onMounted(async () => {
  clockTimer = setInterval(() => { nowRef.value = new Date(); }, 1000);
  await loadOverview();
  await loadWeather();
});
onUnmounted(() => {
  if (clockTimer) clearInterval(clockTimer);
});
</script>

<style scoped>
.mowork-workspace-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
}
.marquee {
  display: flex;
  align-items: center;
  gap: 10px;
  background: var(--el-color-primary-light-9);
  border: 1px solid var(--el-color-primary-light-7);
  border-radius: 4px;
  padding: 6px 12px;
  overflow: hidden;
}
.marquee-tag {
  flex: none;
  background: var(--el-color-primary);
  color: #fff;
  font-size: 12px;
  padding: 1px 8px;
  border-radius: 3px;
}
.marquee-track {
  flex: 1;
  overflow: hidden;
  white-space: nowrap;
}
.marquee-inner {
  display: inline-block;
  animation: marquee-scroll 30s linear infinite;
}
.marquee-track.paused .marquee-inner {
  animation-play-state: paused;
}
@keyframes marquee-scroll {
  0% { transform: translateX(0); }
  100% { transform: translateX(-100%); }
}
.marquee-item {
  font-size: 13px;
  padding: 0 10px;
}
.marquee-item.pinned b {
  color: var(--el-color-danger);
  margin-right: 4px;
}
.marquee-sep {
  color: var(--el-text-color-placeholder);
}
.reminder-bar {
  display: flex;
  align-items: center;
  gap: 8px;
  background: var(--el-color-warning-light-9);
  border: 1px solid var(--el-color-warning-light-7);
  border-radius: 4px;
  padding: 6px 12px;
  font-size: 13px;
  color: var(--el-color-warning-dark-2);
  flex-wrap: wrap;
}
.reminder-label { font-weight: 600; }
.reminder-item { margin-right: 12px; }
.top-bar { padding: 12px 16px; }
.top-left { display: flex; align-items: center; gap: 18px; flex-wrap: wrap; }
.date-line { display: flex; align-items: baseline; gap: 10px; }
.date-text { font-size: 15px; }
.clock-text { font-size: 13px; color: var(--el-text-color-secondary); font-variant-numeric: tabular-nums; }
.top-divider { width: 1px; height: 26px; background: var(--el-border-color); }
.weather-box { display: flex; align-items: center; gap: 14px; flex-wrap: wrap; }
.weather-main { display: flex; align-items: center; gap: 10px; }
.weather-temp { font-size: 24px; font-weight: 700; color: var(--el-color-primary); }
.weather-info { font-size: 13px; line-height: 1.5; }
.weather-sub { font-size: 12px; color: var(--el-text-color-secondary); }
.offline-tag { color: var(--el-color-warning-dark-2); font-weight: 600; }
.weather-days { display: flex; gap: 12px; }
.weather-day { text-align: center; font-size: 11px; color: var(--el-text-color-secondary); }
.weather-day-cond { color: var(--el-text-color-primary); font-size: 12px; }
.weather-set { padding: 10px 14px; display: flex; align-items: center; gap: 14px; flex-wrap: wrap; font-size: 13px; }
.weather-set label { display: flex; align-items: center; gap: 6px; }
.kpi-row { display: grid; grid-template-columns: repeat(4, 1fr); gap: 12px; }
.kpi-card {
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  padding: 14px;
  text-align: center;
  cursor: pointer;
  transition: border-color .2s;
}
.kpi-card:hover { border-color: var(--el-color-primary); }
.kpi-value { font-size: 28px; font-weight: 700; }
.kpi-label { margin-top: 4px; color: var(--el-text-color-secondary); font-size: 13px; }
.card {
  background: var(--el-bg-color);
  border: 1px solid var(--el-border-color-light);
  border-radius: 6px;
  padding: 12px 14px;
}
.open-overview { display: flex; align-items: center; gap: 18px; cursor: pointer; font-size: 13px; }
.open-total b { font-size: 18px; }
.open-sub b.danger { color: var(--el-color-danger); font-size: 16px; }
.open-link { margin-left: auto; color: var(--el-color-primary); }
.grid2 { display: grid; grid-template-columns: 1.4fr 1fr; gap: 12px; }
.card-head { display: flex; align-items: center; gap: 10px; margin-bottom: 8px; }
.card-head h3 { font-size: 14px; margin: 0; }
.card-sub { font-size: 12px; color: var(--el-text-color-secondary); }
.card-link { margin-left: auto; color: var(--el-color-primary); font-size: 12px; cursor: pointer; }
.todo-list .todo-row { display: flex; align-items: center; gap: 10px; padding: 8px 0; border-bottom: 1px solid var(--el-border-color-lighter); }
.todo-title { flex: 1; cursor: pointer; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.todo-title:hover { color: var(--el-color-primary); }
.todo-due { font-size: 12px; color: var(--el-text-color-secondary); width: 92px; text-align: right; }
.todo-due.overdue { color: var(--el-color-danger); font-weight: 600; }
.todo-assignee { font-size: 12px; color: var(--el-text-color-secondary); width: 60px; text-align: right; }
.dcim-placeholder { padding: 14px 8px; text-align: center; cursor: pointer; border: 1px dashed var(--el-border-color); border-radius: 6px; }
.dcim-placeholder-title { font-size: 14px; font-weight: 600; color: var(--el-text-color-primary); }
.dcim-placeholder-hint { font-size: 12px; color: var(--el-text-color-secondary); margin: 6px 0 4px; }
.alarm-list .alarm-row { display: flex; align-items: center; gap: 8px; padding: 8px 0; border-bottom: 1px solid var(--el-border-color-lighter); cursor: pointer; }
.alarm-title { flex: 1; font-size: 13px; overflow: hidden; text-overflow: ellipsis; white-space: nowrap; }
.alarm-site { font-size: 12px; color: var(--el-text-color-secondary); }
.empty-tip { padding: 18px; text-align: center; color: var(--el-text-color-placeholder); font-size: 13px; }
</style>