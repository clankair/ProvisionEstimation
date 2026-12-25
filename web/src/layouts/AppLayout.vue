<template>
  <div class="app-shell">
    <aside class="sidebar">
      <div class="brand">
        <div class="b-title">乡镇负责人计提测算</div>
        <div class="b-sub">TOWNSHIP ACCRUAL SYSTEM</div>
      </div>
      <nav class="side-menu">
        <template v-for="group in visibleMenu" :key="group.label">
          <div class="side-group-label">{{ group.label }}</div>
          <div
            v-for="item in group.items"
            :key="item.path"
            class="side-item"
            :class="{ active: route.path === item.path }"
            @click="router.push(item.path)"
          >
            <el-icon><component :is="item.icon" /></el-icon>
            <span>{{ item.title }}</span>
          </div>
        </template>
      </nav>
      <div class="sidebar-foot">
        <div class="demo-chip">Spring Boot 后端 · MySQL 数据库</div>
      </div>
    </aside>

    <div class="main-area">
      <header class="topbar">
        <span class="crumb">{{ route.meta.title }}</span>
        <el-tag size="small" effect="plain" type="info">
          {{ authState.user?.role_code === 'BRANCH_USER' ? '数据范围：本单位' : '数据范围：全量' }}
        </el-tag>
        <div class="spacer"></div>
        <el-tooltip content="已接入后端服务：Spring Boot + MySQL，数据由服务端统一存储与鉴权" placement="bottom">
          <el-icon style="color:#94a3b8;font-size:16px"><InfoFilled /></el-icon>
        </el-tooltip>
        <el-dropdown trigger="click" @command="onCommand">
          <div class="user-chip">
            <div class="u-avatar">{{ avatarText }}</div>
            <div>
              <div class="u-name">{{ authState.user?.real_name }}</div>
              <div class="u-role">{{ roleName }}</div>
            </div>
            <el-icon style="color:#94a3b8"><ArrowDown /></el-icon>
          </div>
          <template #dropdown>
            <el-dropdown-menu>
              <el-dropdown-item command="switch-city">切换为：市公司管理员（city）</el-dropdown-item>
              <el-dropdown-item command="switch-branch">切换为：分公司用户（bf01）</el-dropdown-item>
              <el-dropdown-item command="switch-admin">切换为：系统管理员（admin）</el-dropdown-item>
              <el-dropdown-item divided command="logout">退出登录</el-dropdown-item>
            </el-dropdown-menu>
          </template>
        </el-dropdown>
      </header>

      <main class="content">
        <router-view />
      </main>
    </div>
  </div>
</template>

<script setup>
import { computed } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { authState, logout, switchUser, ROLE_NAMES } from '../store/auth'

const route = useRoute()
const router = useRouter()

const menu = [
  {
    label: '概览',
    items: [{ path: '/dashboard', title: '工作台', icon: 'Odometer', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }]
  },
  {
    label: '数据管理',
    items: [
      { path: '/target', title: '目标管理', icon: 'Aim', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] },
      { path: '/actual', title: '完成值管理', icon: 'DataLine', roles: ['SYS_ADMIN', 'CITY_ADMIN'] },
      { path: '/import', title: '导入批次', icon: 'UploadFilled', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
    ]
  },
  {
    label: '计提管理',
    items: [
      { path: '/rule', title: '规则配置', icon: 'SetUp', roles: ['SYS_ADMIN'] },
      { path: '/result', title: '计提结果', icon: 'Tickets', roles: ['SYS_ADMIN', 'CITY_ADMIN', 'BRANCH_USER'] }
    ]
  },
  {
    label: '系统管理',
    items: [
      { path: '/base-data', title: '基础数据', icon: 'Files', roles: ['SYS_ADMIN'] },
      { path: '/user', title: '用户与权限', icon: 'User', roles: ['SYS_ADMIN'] },
      { path: '/log', title: '操作日志', icon: 'Document', roles: ['SYS_ADMIN'] }
    ]
  }
]

const visibleMenu = computed(() =>
  menu
    .map((g) => ({
      label: g.label,
      items: g.items.filter((i) => i.roles.includes(authState.user?.role_code))
    }))
    .filter((g) => g.items.length)
)

const roleName = computed(() => ROLE_NAMES[authState.user?.role_code] || '-')
const avatarText = computed(() => (authState.user?.real_name || '用户').replace(/\s/g, '').slice(0, 1))

async function onCommand(cmd) {
  if (cmd === 'logout') {
    await logout()
    router.push('/login')
    return
  }
  const accountMap = {
    'switch-city': 'city',
    'switch-branch': 'bf01',
    'switch-admin': 'admin'
  }
  if (accountMap[cmd]) {
    let password = ''
    try {
      const { value } = await ElMessageBox.prompt(`请输入账号 ${accountMap[cmd]} 的密码`, '切换账号', {
        inputType: 'password',
        inputPlaceholder: '登录密码',
        confirmButtonText: '确定',
        cancelButtonText: '取消'
      })
      password = value || ''
    } catch {
      return
    }
    if (!password) return
    try {
      await switchUser(accountMap[cmd], password)
      ElMessage.success(`已切换为 ${authState.user.real_name}（${ROLE_NAMES[authState.user.role_code]}）`)
      router.push('/dashboard')
    } catch (e) {
      ElMessage.error(e.message || '切换失败')
    }
  }
}
</script>

<style scoped>
.sidebar-foot {
  padding: 12px 14px 16px;
  border-top: 1px solid rgba(255, 255, 255, .07);
}

.demo-chip {
  font-size: 11.5px;
  color: #7f97ba;
  background: rgba(255, 255, 255, .05);
  border: 1px solid rgba(255, 255, 255, .08);
  border-radius: 6px;
  padding: 7px 9px;
  text-align: center;
  line-height: 1.5;
}
</style>
