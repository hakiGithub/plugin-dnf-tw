/**
 * 路由：path 与 DnfTwExtension.getMenus() 严格对齐
 * （/dashboard /connections /accounts /roles /email /logs）
 */
import { createRouter, createWebHistory, createWebHashHistory } from 'vue-router'
import type { RouteRecordRaw, Router } from 'vue-router'

export const routes: RouteRecordRaw[] = [
  {
    path: '/',
    redirect: '/dashboard'
  },
  {
    path: '/dashboard',
    name: 'Dashboard',
    component: () => import('@/pages/Dashboard.vue'),
    meta: { title: '仪表盘', icon: 'Odometer' }
  },
  {
    path: '/connections',
    name: 'Connections',
    component: () => import('@/pages/Connections.vue'),
    meta: { title: '连接管理', icon: 'Link' }
  },
  {
    path: '/accounts',
    name: 'Accounts',
    component: () => import('@/pages/Accounts.vue'),
    meta: { title: '账号管理', icon: 'User' }
  },
  {
    path: '/roles',
    name: 'Roles',
    component: () => import('@/pages/Roles.vue'),
    meta: { title: '角色管理', icon: 'Avatar' }
  },
  {
    path: '/email',
    name: 'Email',
    component: () => import('@/pages/Email.vue'),
    meta: { title: '邮件发放', icon: 'Message' }
  },
  {
    path: '/online',
    name: 'Online',
    component: () => import('@/pages/Online.vue'),
    meta: { title: '在线监控', icon: 'Monitor' }
  },
  {
    path: '/activities',
    name: 'Activities',
    component: () => import('@/pages/Activities.vue'),
    meta: { title: '活动管理', icon: 'Calendar' }
  },
  {
    path: '/auction',
    name: 'Auction',
    component: () => import('@/pages/Auction.vue'),
    meta: { title: '拍卖行', icon: 'ShoppingCart' }
  },
  {
    path: '/pvf',
    name: 'Pvf',
    component: () => import('@/pages/Pvf.vue'),
    meta: { title: '字典管理', icon: 'Collection' }
  },
  {
    path: '/server-version',
    name: 'ServerVersion',
    component: () => import('@/pages/ServerVersion.vue'),
    meta: { title: '版本管理', icon: 'Box' }
  },
  {
    path: '/logs',
    name: 'Logs',
    component: () => import('@/pages/Logs.vue'),
    meta: { title: '日志查询', icon: 'Document' }
  }
]

export function createPluginRouter(props: Record<string, any> = {}): Router {
  const isWujie = typeof window !== 'undefined' && Boolean(window.__POWERED_BY_WUJIE__)
  const history = isWujie ? createWebHashHistory() : createWebHistory('/')
  const router = createRouter({ history, routes })

  const initialRoute = props?.route
  if (initialRoute && initialRoute !== '/') {
    router.replace(initialRoute).catch(() => { /* ignore duplicate nav */ })
  }
  return router
}

const router = createPluginRouter()
export default router
