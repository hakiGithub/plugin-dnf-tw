import { createApp, type App as VueApp } from 'vue'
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

  const container = props.container
    ? (typeof props.container === 'string'
        ? document.querySelector(props.container)
        : props.container)
    : document.getElementById('app')

  if (!container) {
    throw new Error('[dnf_tw] 找不到挂载容器')
  }

  app.mount(container)
}

function destroyApp(): void {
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
