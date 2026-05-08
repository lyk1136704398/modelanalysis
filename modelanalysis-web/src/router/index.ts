import { createRouter, createWebHashHistory, RouteRecordRaw } from 'vue-router'
import { useUserStore } from '@/store/user'

export const routes: RouteRecordRaw[] = [
  {
    path: '/login',
    name: 'login',
    component: () => import('@/views/login/LoginView.vue'),
    meta: { title: '登录', anonymous: true }
  },
  {
    path: '/',
    component: () => import('@/layouts/DefaultLayout.vue'),
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('@/views/dashboard/DashboardView.vue'),
        meta: { title: '仪表盘', icon: 'IconOdometer' }
      },
      {
        path: 'parse',
        name: 'parse',
        component: () => import('@/views/parse/ParseView.vue'),
        meta: { title: '单条解析', icon: 'IconMagicStick' }
      },
      {
        path: 'health',
        name: 'health',
        component: () => import('@/views/health/HealthView.vue'),
        meta: { title: '系统自检', icon: 'IconConnection' }
      },
      // ----------------- 系统管理 ---------------------
      {
        path: 'admin/template',
        name: 'admin-template',
        component: () => import('@/views/admin/TemplateListView.vue'),
        meta: { title: '模板管理', icon: 'IconFiles', group: 'admin' }
      },
      {
        path: 'admin/slot-lookup',
        name: 'admin-slot-lookup',
        component: () => import('@/views/admin/SlotLookupListView.vue'),
        meta: { title: 'Slot 段位', icon: 'IconGrid', group: 'admin' }
      },
      {
        path: 'admin/brand',
        name: 'admin-brand',
        component: () => import('@/views/admin/BrandListView.vue'),
        meta: { title: '品牌字典', icon: 'IconCollection', group: 'admin' }
      },
      {
        path: 'admin/device-type',
        name: 'admin-device-type',
        component: () => import('@/views/admin/DeviceTypeListView.vue'),
        meta: { title: '设备类型字典', icon: 'IconSetUp', group: 'admin' }
      },
      {
        path: 'admin/series',
        name: 'admin-series',
        component: () => import('@/views/admin/SeriesListView.vue'),
        meta: { title: '系列字典', icon: 'IconReading', group: 'admin' }
      },
      {
        path: 'admin/normalization-rule',
        name: 'admin-normalization-rule',
        component: () => import('@/views/admin/NormalizationRuleListView.vue'),
        meta: { title: '规范化规则', icon: 'IconBrush', group: 'admin' }
      },
      {
        path: 'admin/gold-workbench',
        name: 'admin-gold-workbench',
        component: () => import('@/views/admin/GoldWorkbenchView.vue'),
        meta: { title: '金标维护', icon: 'IconStar', group: 'admin' }
      },
      {
        path: 'admin/gold',
        name: 'admin-gold',
        component: () => import('@/views/admin/GoldDatasetView.vue'),
        meta: { title: '金标看板', icon: 'IconMedal', group: 'admin' }
      },
      {
        path: 'admin/llm',
        name: 'admin-llm',
        component: () => import('@/views/admin/LlmMonitorView.vue'),
        meta: { title: 'LLM 兜底', icon: 'IconCpu', group: 'admin' }
      }
    ]
  },
  {
    path: '/:pathMatch(.*)*',
    redirect: '/'
  }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to, _from, next) => {
  const userStore = useUserStore()
  if (to.meta.anonymous) {
    next()
    return
  }
  if (!userStore.isLoggedIn) {
    next({ path: '/login', query: { redirect: to.fullPath } })
    return
  }
  if (to.meta.title) {
    document.title = `${to.meta.title} · ModelAnalysis`
  }
  next()
})

export default router
