import { reactive } from 'vue'
import { login as apiLogin, logout as apiLogout, currentUser as fetchCurrentUser, getToken } from '../api'

const STORAGE_KEY = 'township_accrual_web_auth'

export const authState = reactive({
  user: null
})

function toSession(user) {
  return {
    id: user.id,
    username: user.username,
    real_name: user.real_name,
    role_code: user.role_code,
    branch_id: user.branch_id
  }
}

/** 页面刷新后凭本地令牌恢复会话（令牌失效则回登录页） */
export async function restoreSession() {
  if (!getToken()) return false
  try {
    const user = await fetchCurrentUser()
    if (user) {
      authState.user = toSession(user)
      localStorage.setItem(STORAGE_KEY, JSON.stringify(authState.user))
      return true
    }
  } catch (e) {
    localStorage.removeItem(STORAGE_KEY)
  }
  return false
}

export async function login(username, password) {
  const user = await apiLogin(username, password)
  authState.user = toSession(user)
  localStorage.setItem(STORAGE_KEY, JSON.stringify(authState.user))
  return authState.user
}

export async function logout() {
  await apiLogout()
  authState.user = null
  localStorage.removeItem(STORAGE_KEY)
}

export async function switchUser(username, password) {
  await logout()
  return login(username, password)
}

export function currentUser() {
  return authState.user
}

export function hasRole(...roles) {
  const role = authState.user?.role_code
  return roles.flat().includes(role)
}

export function isBranchUser() {
  return authState.user?.role_code === 'BRANCH_USER'
}

export const ROLE_NAMES = {
  SYS_ADMIN: '系统管理员',
  CITY_ADMIN: '市公司管理员',
  BRANCH_USER: '分公司用户'
}
