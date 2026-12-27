import { createApp, type App as VueApp } from 'vue'
import type { Router } from 'vue-router'
import { createPinia } from 'pinia'
import ElementPlus from 'element-plus'
import * as ElementPlusIconsVue from '@element-plus/icons-vue'
import 'element-plus/dist/index.css'
import 'element-plus/theme-chalk/dark/css-vars.css'
import './styles/index.scss'

// Night Operations 暗色单主题（ADR-0007）
document.documentElement.classList.add('dark')

import App from './App.vue'
import { createPluginRouter } from './router'
import { usePluginStore } from './stores/plugin'

let app: VueApp<Element> | null = null
let detachRouteSync: (() => void) | null = null

/**
 * 主应用切菜单时通过 Wujie bus 下发 NAVIGATE_TO，不会重载子应用。
 * 子应用必须自行监听并驱动 Vue Router，再把内部路由变化回报宿主。
 */
function attachRouteSync(router: Router, props: Record<string, any>): void {
  const wujieBus = window.$wujie?.bus
  if (!wujieBus) return

  const wujieName = props.wujieName
    || window.$wujie?.props?.wujieName
    || `plugin-${props.gameCode || 'dnf_tw'}`
  const navigateEvent = `${wujieName}:NAVIGATE_TO`
  const routeChangeEvent = `${wujieName}:ROUTE_CHANGE`

  const onNavigateTo = (payload: { path?: string } | string) => {
    const path = typeof payload === 'string' ? payload : payload?.path
    if (typeof path !== 'string' || !path.startsWith('/')) return
    router.push(path).catch(() => {
      // 重复导航或重定向不需要额外处理
    })
  }

  wujieBus.$on(navigateEvent, onNavigateTo)
  const removeAfterEach = router.afterEach((to) => {
    wujieBus.$emit(routeChangeEvent, { path: to.path })
  })

  detachRouteSync = () => {
    wujieBus.$off(navigateEvent, onNavigateTo)
    removeAfterEach()
  }
}

function render(props: Record<string, any> = {}): void {
  if (app) {
    destroyApp()
  }

  app = createApp(App)

  for (const [key, component] of Object.entries(ElementPlusIconsVue)) {
    app.component(key, component)
  }

  const pinia = createPinia()
  app.use(pinia)

  const pluginStore = usePluginStore()
  pluginStore.syncFromWujieProps()

  const router = createPluginRouter(props)
  app.use(router)
  app.use(ElementPlus)

  if (window.__POWERED_BY_WUJIE__) {
    attachRouteSync(router, props)
  }

  const container = props.container
    ? (typeof props.container === 'string'
        ? document.querySelector(props.container)
        : props.container)
    : document.getElementById('app')

  if (!container) {
    throw new Error('[dnf_tw] 找不到挂载容器')
  }

  const mountApp = () => app?.mount(container)
  router.isReady().then(mountApp, mountApp)
}

function destroyApp(): void {
  detachRouteSync?.()
  detachRouteSync = null
  app?.unmount()
  app = null
}

const bootstrap = async (): Promise<void> => {
  console.log('[dnf_tw] Wujie bootstrap')
}

const mount = async (props: Record<string, any> = {}): Promise<void> => {
  render(props)
}

const unmount = async (): Promise<void> => {
  destroyApp()
}

export { bootstrap, mount, unmount }

if (window.__POWERED_BY_WUJIE__) {
  window.__WUJIE_MOUNT = () => mount(window.$wujie?.props || {})
  window.__WUJIE_UNMOUNT = () => unmount()
} else {
  render()
}
