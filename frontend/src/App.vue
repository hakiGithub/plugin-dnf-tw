<template>
  <div class="dnf-tw-app">
    <el-config-provider :locale="zhCn">
      <router-view />
    </el-config-provider>
  </div>
</template>

<script setup lang="ts">
import { onMounted } from 'vue'
import { ElConfigProvider } from 'element-plus'
import zhCn from 'element-plus/es/locale/lang/zh-cn'
import { usePluginStore } from '@/stores/plugin'
import { installWujieSelectPopperFix } from '@/utils/wujiePopperFix'

const pluginStore = usePluginStore()

let teardownPopperFix: (() => void) | null = null

onMounted(() => {
  teardownPopperFix = installWujieSelectPopperFix()
  pluginStore.syncFromWujieProps()
})
</script>

<style lang="scss">
.dnf-tw-app {
  width: 100%;
  height: 100%;
  background-color: var(--el-bg-color-page);
  color: var(--el-text-color-primary);
}
</style>
