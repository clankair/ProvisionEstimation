import { createRouter, createWebHashHistory } from 'vue-router'
import { authState } from '../store/auth'
import AppLayout from '../layouts/AppLayout.vue'

const routes = [
  {
    path: '/login',
    name: 'login',
    component: () => import('../views/LoginView.vue'),
    meta: { public: true, title: '登录' }
  },
  {
    path: '/',
    component: AppLayout,
    redirect: '/dashboard',
    children: [
      {
        path: 'dashboard',
        name: 'dashboard',
        component: () => import('../views/DashboardView.vue'),
        meta: { title: '工作台', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
      },
      {
        path: 'target',
        name: 'target',
        component: () => import('../views/ValueView.vue'),
        props: { biz: 'TARGET' },
        meta: { title: '目标管理', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
      },
      {
        path: 'actual',
        name: 'actual',
        component: () => import('../views/ValueView.vue'),
        props: { biz: 'ACTUAL' },
        meta: { title: '完成值管理', roles: ['SYS_ADMIN', 'CITY_ADMIN'] }
      },
      {
        path: 'rule',
        name: 'rule',
        component: () => import('../views/RuleView.vue'),
        meta: { title: '规则配置', roles: ['SYS_ADMIN'] }
      },
      {
        path: 'result',
        name: 'result',
        component: () => import('../views/ResultView.vue'),
        meta: { title: '计提结果', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
      },
      {
        path: 'import',
        name: 'import',
        component: () => import('../views/ImportView.vue'),
        meta: { title: '导入批次', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
      },
      {
        path: 'base-data',
        name: 'base-data',
        component: () => import('../views/BaseDataView.vue'),
        meta: { title: '基础数据', roles: ['SYS_ADMIN'] }
      },
      {
        path: 'user',
        name: 'user',
        component: () => import('../views/UserView.vue'),
        meta: { title: '用户与权限', roles: ['SYS_ADMIN'] }
      },
      {
        path: 'log',
        name: 'log',
        component: () => import('../views/LogView.vue'),
        meta: { title: '操作日志', roles: ['SYS_ADMIN'] }
      },
      {
        path: '403',
        name: 'forbidden',
        component: () => import('../views/ForbiddenView.vue'),
        meta: { title: '无访问权限', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
      }
    ]
  },
  { path: '/:pathMatch(.*)*', redirect: '/dashboard' }
]

const router = createRouter({
  history: createWebHashHistory(),
  routes
})

router.beforeEach((to) => {
  if (to.meta.public) return true
  if (!authState.user) {
    return { name: 'login', query: { redirect: to.fullPath } }
  }
  const roles = to.meta.roles
  if (roles && !roles.includes(authState.user.role_code)) {
    return { name: 'forbidden', query: { from: to.fullPath } }
  }
  return true
})

router.afterEach((to) => {
  document.title = `${to.meta.title || '工作台'} - 乡镇负责人计提测算系统`
})

export default router
