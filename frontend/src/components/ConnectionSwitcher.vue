<template>
  <div class="switcher">
    <span class="label">连接源</span>
    <el-select
      v-if="store.sources.length"
      :model-value="store.activeSourceKey"
      placeholder="选择连接源"
      style="width: 260px"
      :loading="store.loading"
      @update:model-value="store.setActive"
    >
      <el-option-group label="平台实例（自动解析）">
        <el-option
          v-for="item in instanceItems"
          :key="item.sourceKey"
          :value="item.sourceKey"
          :label="item.name"
        >
          <span>{{ item.name }}</span>
          <el-tag v-if="item.takeover" size="small" type="warning" class="tag">档案接管</el-tag>
          <el-tag v-else size="small" type="success" class="tag">隧道</el-tag>
        </el-option>
      </el-option-group>
      <el-option-group v-if="profileItems.length" label="连接档案（手动配置）">
        <el-option
          v-for="item in profileItems"
          :key="item.sourceKey"
          :value="item.sourceKey"
          :label="item.name"
        >
          <span>{{ item.name }}</span>
          <el-tag v-if="item.linkedInstanceId" size="small" type="warning" class="tag">
            已关联实例
          </el-tag>
          <el-tag size="small" :type="item.tunnelMode === 'direct' ? 'info' : 'success'" class="tag">
            {{ item.tunnelMode === 'direct' ? '直连' : '隧道' }}
          </el-tag>
        </el-option>
      </el-option-group>
    </el-select>
    <span v-else-if="!store.loading" class="empty">
      暂无可用连接源，请先到
      <router-link to="/connections">连接管理</router-link>
      添加
    </span>
  </div>
</template>

<script setup lang="ts">
import { computed, onMounted } from 'vue'
import { useConnectionStore } from '@/stores/connection'

const store = useConnectionStore()

const instanceItems = computed(() => store.sources.filter(s => s.kind === 'instance'))
const profileItems = computed(() => store.sources.filter(s => s.kind === 'profile'))

onMounted(() => {
  store.ensureLoaded().catch(() => { /* 清单加载失败由页面 API 报错兜底 */ })
})
</script>

<style scoped lang="scss">
.switcher {
  display: inline-flex;
  align-items: center;
  gap: 8px;
}
.label {
  color: var(--el-text-color-secondary);
  font-size: 13px;
}
.tag {
  margin-left: 8px;
}
.empty {
  color: var(--el-text-color-secondary);
  font-size: 13px;
  a {
    color: var(--el-color-primary);
  }
}
</style>
