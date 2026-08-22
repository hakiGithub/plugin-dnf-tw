<template>
  <div class="page">
    <el-card shadow="never" class="overview-card">
      <template #header>
        <div class="header">
          <span>全部连接源总览</span>
          <el-button size="small" :loading="overviewLoading" @click="loadAll">刷新</el-button>
        </div>
      </template>
      <el-table
        :data="overview"
        v-loading="overviewLoading"
        size="small"
        highlight-current-row
        @row-click="onRowClick"
      >
        <el-table-column prop="name" label="名称" min-width="170" />
        <el-table-column label="类型" width="100">
          <template #default="{ row }">
            <el-tag size="small" :type="row.kind === 'instance' ? 'success' : 'info'">
              {{ row.kind === 'instance' ? '平台实例' : '连接档案' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="连接" width="80">
          <template #default="{ row }">
            <el-tag size="small" :type="row.connected ? 'success' : 'danger'">
              {{ row.connected ? '正常' : '失败' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="账号" width="80">
          <template #default="{ row }">{{ row.stat?.userTotal ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="角色" width="80">
          <template #default="{ row }">{{ row.stat?.characTotal ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="D币充值" width="100">
          <template #default="{ row }">{{ row.stat?.ceraTotal ?? '-' }}</template>
        </el-table-column>
        <el-table-column label="D点充值" width="100">
          <template #default="{ row }">{{ row.stat?.ceraPointTotal ?? '-' }}</template>
        </el-table-column>
        <el-table-column prop="error" label="错误" min-width="160" show-overflow-tooltip />
      </el-table>
      <div v-if="!overviewLoading && !overview.length" class="empty-tip">
        暂无连接源，请到
        <router-link to="/connections">连接管理</router-link>
        查看。
      </div>
    </el-card>

    <template v-if="store.activeSource">
      <div class="detail-header">
        <span class="detail-title">{{ store.activeItem?.name }} — 详情</span>
        <ConnectionSwitcher />
      </div>

      <el-alert
        v-if="!healthLoading && health && !health.gameDbConnected"
        type="error"
        :closable="false"
        title="该连接源数据库连接失败"
        description="实例：请检查部署变量（MYSQL_PORT / DNF_DB_ROOT_PASSWORD）；档案：请到连接管理核对配置。"
        show-icon
        style="margin-bottom: 16px"
      />

      <el-row :gutter="16" class="stat-row">
        <el-col :span="6" v-for="item in statCards" :key="item.label">
          <el-card shadow="never">
            <div class="stat-label">{{ item.label }}</div>
            <div class="stat-value">{{ item.value }}</div>
          </el-card>
        </el-col>
      </el-row>

      <el-card shadow="never" class="chart-card">
        <template #header>当年按月充值</template>
        <div ref="chartRef" class="chart" />
      </el-card>

      <el-row :gutter="16">
        <el-col :span="12">
          <el-card shadow="never">
            <template #header>D币充值 Top5</template>
            <el-table :data="top5.cera || []" size="small">
              <el-table-column prop="uid" label="UID" width="80" />
              <el-table-column prop="accountName" label="账号" />
              <el-table-column prop="total" label="充值总量" />
            </el-table>
          </el-card>
        </el-col>
        <el-col :span="12">
          <el-card shadow="never">
            <template #header>D点充值 Top5</template>
            <el-table :data="top5.cera_point || []" size="small">
              <el-table-column prop="uid" label="UID" width="80" />
              <el-table-column prop="accountName" label="账号" />
              <el-table-column prop="total" label="充值总量" />
            </el-table>
          </el-card>
        </el-col>
      </el-row>
    </template>

    <el-card v-else-if="store.loaded && !store.loading" shadow="never">
      <el-empty description="暂无连接源">
        <router-link to="/connections">
          <el-button type="primary">去添加连接</el-button>
        </router-link>
      </el-empty>
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import * as echarts from 'echarts'
import {
  getChart,
  getHealth,
  getOverview,
  getStatCount,
  getTop5,
  type Chart,
  type OverviewItem,
  type StatCount,
  type TopInfo
} from '@/api'
import { useConnectionStore } from '@/stores/connection'
import ConnectionSwitcher from '@/components/ConnectionSwitcher.vue'

const store = useConnectionStore()

// ---------- 聚合总览 ----------

const overview = ref<OverviewItem[]>([])
const overviewLoading = ref(false)

async function loadAll() {
  overviewLoading.value = true
  try {
    overview.value = await getOverview()
  } catch (e) {
    console.error('[dnf_tw] 总览加载失败', e)
  } finally {
    overviewLoading.value = false
  }
}

/** 点击总览行 → 切换活跃源并加载详情 */
function onRowClick(row: OverviewItem) {
  if (row.sourceKey !== store.activeSourceKey) {
    store.setActive(row.sourceKey)
  }
}

// ---------- 活跃源详情 ----------

const health = ref<{ gameDbConnected: boolean } | null>(null)
const healthLoading = ref(true)
const stat = ref<StatCount | null>(null)
const top5 = ref<Record<string, TopInfo[]>>({})
const chartRef = ref<HTMLElement>()
let chart: echarts.ECharts | null = null
let chartData: Chart | null = null

const statCards = computed(() => [
  { label: '账号总数', value: stat.value?.userTotal ?? '-' },
  { label: '角色总数', value: stat.value?.characTotal ?? '-' },
  { label: 'D币充值总量', value: stat.value?.ceraTotal ?? '-' },
  { label: 'D点充值总量', value: stat.value?.ceraPointTotal ?? '-' }
])

async function loadDetail() {
  const source = store.activeSource
  if (!source) return
  healthLoading.value = true
  stat.value = null
  top5.value = {}
  chartData = null
  try {
    ;[health.value, stat.value, top5.value, chartData] = await Promise.all([
      getHealth(source),
      getStatCount(source),
      getTop5(source),
      getChart(source)
    ])
  } catch (e) {
    console.error('[dnf_tw] 仪表盘详情加载失败', e)
  } finally {
    healthLoading.value = false
  }
  await nextTick()
  renderChart()
}

function renderChart() {
  if (!chartRef.value || !chartData) return
  if (!chart) chart = echarts.init(chartRef.value)
  chart.setOption({
    tooltip: { trigger: 'axis' },
    legend: { data: ['D币', 'D点'], textStyle: { color: '#cfd3dc' } },
    xAxis: { type: 'category', data: chartData.cera.date },
    yAxis: { type: 'value' },
    series: [
      { name: 'D币', type: 'bar', data: chartData.cera.total },
      { name: 'D点', type: 'bar', data: chartData.ceraPoint.total }
    ]
  })
}

function onResize() {
  chart?.resize()
}

watch(() => store.activeSourceKey, () => {
  loadDetail()
})

onMounted(async () => {
  await store.ensureLoaded().catch(() => { /* 清单失败由空态展示 */ })
  loadAll()
  loadDetail()
  window.addEventListener('resize', onResize)
})

onBeforeUnmount(() => {
  window.removeEventListener('resize', onResize)
  chart?.dispose()
  chart = null
})
</script>

<style scoped lang="scss">
.page {
  padding: 16px;
}
.overview-card {
  margin-bottom: 16px;
}
.header {
  display: flex;
  justify-content: space-between;
  align-items: center;
}
.detail-header {
  display: flex;
  justify-content: space-between;
  align-items: center;
  margin-bottom: 12px;
}
.detail-title {
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.stat-row {
  margin-bottom: 16px;
}
.stat-label {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  margin-bottom: 8px;
}
.stat-value {
  font-size: 24px;
  font-weight: 600;
  color: var(--el-text-color-primary);
}
.chart-card {
  margin-bottom: 16px;
}
.chart {
  width: 100%;
  height: 320px;
}
.empty-tip {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  padding: 12px 0 4px;
  a {
    color: var(--el-color-primary);
  }
}
</style>
