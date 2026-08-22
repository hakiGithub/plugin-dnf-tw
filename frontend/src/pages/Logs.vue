<template>
  <div class="page">
    <el-card shadow="never">
      <template #header>
        <div class="header">
          <span>日志查询</span>
          <div class="actions">
            <el-radio-group v-model="tab">
              <el-radio-button value="recharge">充值日志</el-radio-button>
              <el-radio-button value="operate">操作日志</el-radio-button>
            </el-radio-group>
            <el-select
              v-model="sourceKey"
              clearable
              placeholder="全部来源"
              style="width: 200px"
            >
              <el-option
                v-for="s in store.sources"
                :key="s.sourceKey"
                :value="s.sourceKey"
                :label="s.name"
              />
            </el-select>
            <el-input
              v-model="filterValue"
              :placeholder="tab === 'recharge' ? 'UID' : '操作'"
              clearable
              style="width: 160px"
              @keyup.enter="load"
            />
            <el-button type="primary" @click="load">查询</el-button>
          </div>
        </div>
      </template>

      <el-table v-if="tab === 'recharge'" :data="records as RechargeLogVO[]" v-loading="loading" size="small">
        <el-table-column label="来源" min-width="130">
          <template #default="{ row }">{{ store.nameOf(row.sourceKey) || '-' }}</template>
        </el-table-column>
        <el-table-column prop="uid" label="UID" width="90" />
        <el-table-column label="类型" width="80">
          <template #default="{ row }">{{ row.action === 1 ? 'D币' : 'D点' }}</template>
        </el-table-column>
        <el-table-column prop="number" label="数量" />
        <el-table-column prop="ip" label="IP" width="150" />
        <el-table-column prop="time" label="时间" width="190" />
      </el-table>

      <el-table v-else :data="records as OperateLogVO[]" v-loading="loading" size="small">
        <el-table-column label="来源" min-width="130">
          <template #default="{ row }">{{ store.nameOf(row.sourceKey) || '-' }}</template>
        </el-table-column>
        <el-table-column prop="username" label="操作人" width="130" />
        <el-table-column prop="action" label="操作" width="110" />
        <el-table-column prop="result" label="结果" />
        <el-table-column prop="ip" label="IP" width="150" />
        <el-table-column prop="time" label="时间" width="190" />
      </el-table>

      <el-pagination
        class="pager"
        layout="total, prev, pager, next"
        :total="total"
        :page-size="size"
        :current-page="page"
        @current-change="(p: number) => { page = p; load() }"
      />
    </el-card>
  </div>
</template>

<script setup lang="ts">
import { onMounted, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { getOperateLogs, getRechargeLogs, type OperateLogVO, type RechargeLogVO } from '@/api'
import { useConnectionStore } from '@/stores/connection'

const store = useConnectionStore()

const tab = ref<'recharge' | 'operate'>('recharge')
const sourceKey = ref<string | null>(null)
const filterValue = ref('')
const records = ref<RechargeLogVO[] | OperateLogVO[]>([])
const total = ref(0)
const page = ref(1)
const size = ref(20)
const loading = ref(false)

async function load() {
  loading.value = true
  try {
    const params = {
      page: page.value,
      size: size.value,
      sourceKey: sourceKey.value || undefined,
      ...(tab.value === 'recharge' ? { uid: filterValue.value } : { action: filterValue.value })
    }
    const data = tab.value === 'recharge'
      ? await getRechargeLogs(params)
      : await getOperateLogs(params)
    records.value = data.records as any
    total.value = data.total
  } catch (e: any) {
    ElMessage.error(e.message || '加载失败')
  } finally {
    loading.value = false
  }
}

watch(tab, () => {
  page.value = 1
  filterValue.value = ''
  records.value = []
  load()
})

watch(sourceKey, () => {
  page.value = 1
  load()
})

onMounted(() => {
  store.ensureLoaded().catch(() => { /* 来源名兜底显示 sourceKey */ })
  load()
})
</script>

<style scoped lang="scss">
.page { padding: 16px; }
.header { display: flex; justify-content: space-between; align-items: center; }
.actions { display: flex; gap: 12px; align-items: center; }
.pager { margin-top: 12px; justify-content: flex-end; }
</style>
