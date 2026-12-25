/**
 * 后端接口访问层（真实 HTTP 调用，替代前端演示版 mock 数据层）
 * 基础数据（单位/指标/期间/角色）在应用启动时一次性载入内存，供下拉框等同步读取。
 */
import { reactive } from 'vue'

const BASE = '/api'
const TOKEN_KEY = 'township_accrual_token'

export const BIZ = { TARGET: 'TARGET', ACTUAL: 'ACTUAL' }

export const ROLE_LABEL = {
  SYS_ADMIN: '系统管理员',
  CITY_ADMIN: '市公司管理员',
  BRANCH_USER: '分公司用户'
}

export const refData = reactive({
  branches: [],
  metrics: [],
  periods: [],
  roles: []
})

let token = localStorage.getItem(TOKEN_KEY) || ''

export function getToken() {
  return token
}

export function setToken(value) {
  token = value || ''
  if (token) localStorage.setItem(TOKEN_KEY, token)
  else localStorage.removeItem(TOKEN_KEY)
}

async function request(path, options = {}) {
  const { method = 'GET', body, form, raw = false } = options
  const headers = {}
  if (token) headers.Authorization = `Bearer ${token}`
  let payload
  if (form) {
    payload = form
  } else if (body !== undefined) {
    headers['Content-Type'] = 'application/json'
    payload = JSON.stringify(body)
  }
  const res = await fetch(BASE + path, { method, headers, body: payload })
  if (!res.ok) {
    let message = `请求失败（HTTP ${res.status}）`
    try {
      const data = await res.json()
      if (data && data.message) message = data.message
    } catch (e) {
      /* 非 JSON 错误响应 */
    }
    if (res.status === 401) {
      setToken('')
      refData.roles = []
      if (!location.hash.startsWith('#/login')) location.hash = '#/login'
    }
    const error = new Error(message)
    error.status = res.status
    throw error
  }
  if (raw) return res
  const type = res.headers.get('content-type') || ''
  return type.includes('application/json') ? res.json() : res.text()
}

/* ------------------------------------------------------------------ */
/* 登录与会话                                                          */
/* ------------------------------------------------------------------ */

export async function login(username, password) {
  const res = await request('/auth/login', { method: 'POST', body: { username, password } })
  setToken(res.token)
  // 登录后立即载入基础数据（单位/指标/期间），供页面下拉框与筛选使用
  await loadReferenceData().catch(() => {})
  return res.user
}

export async function logout() {
  try {
    await request('/auth/logout', { method: 'POST' })
  } catch (e) {
    /* 令牌过期时忽略 */
  }
  setToken('')
}

export async function currentUser() {
  if (!token) return null
  return request('/auth/me')
}

/* ------------------------------------------------------------------ */
/* 基础数据                                                            */
/* ------------------------------------------------------------------ */

export async function loadReferenceData() {
  const [branches, metrics, periods] = await Promise.all([
    request('/branch?includeCity=true'),
    request('/metric?all=true'),
    request('/period')
  ])
  refData.branches = branches
  refData.metrics = metrics
  refData.periods = periods
}

/** 页面级兜底：确保基础数据已就绪（刷新页面或切换角色后调用） */
export async function ensureReferenceData() {
  if (!refData.periods.length || !refData.branches.length) {
    await loadReferenceData()
  }
}

export async function bootstrap() {
  // 未登录时不请求业务数据（接口均需令牌），登录成功后再载入
  if (!token) return
  try {
    await currentUser()
    await loadReferenceData()
  } catch (e) {
    setToken('')
  }
}

export const listBranches = (includeCity = false) =>
  refData.branches.filter((b) => (includeCity ? true : b.branch_code !== 'CITY'))

export const listMetrics = () => refData.metrics.filter((m) => m.status === 1)
export const listAllMetrics = () => refData.metrics
export const listPeriods = () => refData.periods

export const branchName = (id) => refData.branches.find((b) => b.id === id)?.branch_name || '-'
export const branchCode = (id) => refData.branches.find((b) => b.id === id)?.branch_code || '-'
export const metricName = (code) => refData.metrics.find((m) => m.metric_code === code)?.metric_name || code
export const metricUnit = (code) => refData.metrics.find((m) => m.metric_code === code)?.unit || ''

export const unitScaleOf = (code) =>
  refData.metrics.find((m) => m.metric_code === code)?.unit === '万元' ? 10000 : 1

export async function listUsers() {
  return request('/user')
}

export async function listRoles() {
  if (!refData.roles.length) refData.roles = await request('/role')
  return refData.roles
}

export async function saveBranch(payload) {
  const data = payload.id ? await request(`/branch/${payload.id}`, { method: 'PUT', body: payload })
    : await request('/branch', { method: 'POST', body: payload })
  await loadReferenceData()
  return data
}

export async function saveMetric(payload) {
  const data = await request('/metric', { method: 'POST', body: payload })
  await loadReferenceData()
  return data
}

export async function savePeriod(payload) {
  const data = payload.isNew
    ? await request('/period', { method: 'POST', body: payload })
    : await request(`/period/${payload.period}`, { method: 'PUT', body: payload })
  await loadReferenceData()
  return data
}

export async function saveUser(payload) {
  return payload.id
    ? request(`/user/${payload.id}`, { method: 'PUT', body: payload })
    : request('/user', { method: 'POST', body: payload })
}

/* ------------------------------------------------------------------ */
/* 目标 / 完成值                                                       */
/* ------------------------------------------------------------------ */

const bizPath = (biz) => (biz === BIZ.TARGET ? '/target' : '/actual')

export function queryValues(biz, { period, branchId, metricCode, keyword, dataSource } = {}) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  if (branchId) params.set('branchId', branchId)
  if (metricCode) params.set('metricCode', metricCode)
  if (keyword) params.set('keyword', keyword)
  if (dataSource) params.set('dataSource', dataSource)
  const query = params.toString()
  return request(`${bizPath(biz)}${query ? `?${query}` : ''}`)
}

export function saveValue(biz, payload) {
  return request(bizPath(biz), { method: 'POST', body: payload })
}

export function removeValue(biz, id) {
  return request(`${bizPath(biz)}/${id}`, { method: 'DELETE' })
}

/* ------------------------------------------------------------------ */
/* 规则                                                                */
/* ------------------------------------------------------------------ */

export function queryRules({ metricCode, status } = {}) {
  const params = new URLSearchParams()
  if (metricCode) params.set('metricCode', metricCode)
  if (status !== null && status !== undefined && status !== '') params.set('status', status)
  const query = params.toString()
  return request(`/rule${query ? `?${query}` : ''}`)
}

export function saveRule(payload) {
  return payload.id
    ? request(`/rule/${payload.id}`, { method: 'PUT', body: payload })
    : request('/rule', { method: 'POST', body: payload })
}

export function changeRuleStatus(id, status) {
  return request(`/rule/${id}/status?status=${status}`, { method: 'POST' })
}

export function newRuleVersion(id) {
  return request(`/rule/${id}/version`, { method: 'POST' })
}

export function deleteRule(id) {
  return request(`/rule/${id}`, { method: 'DELETE' })
}

export function trialRule(payload) {
  return request('/rule/trial', { method: 'POST', body: payload })
}

/* ------------------------------------------------------------------ */
/* 计提结果                                                            */
/* ------------------------------------------------------------------ */

export function recompute({ period, branchId = null }) {
  return request('/result/recalc', { method: 'POST', body: { period, branchId } })
}

export function queryResults({ period, branchId, metricCode, keyword, vetoOnly } = {}) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  if (branchId) params.set('branchId', branchId)
  if (metricCode) params.set('metricCode', metricCode)
  if (keyword) params.set('keyword', keyword)
  if (vetoOnly) params.set('vetoOnly', 'true')
  const query = params.toString()
  return request(`/result${query ? `?${query}` : ''}`)
}

export async function exportResults({ period, branchId, metricCode, vetoOnly } = {}) {
  const params = new URLSearchParams({ period })
  if (branchId) params.set('branchId', branchId)
  if (metricCode) params.set('metricCode', metricCode)
  if (vetoOnly) params.set('vetoOnly', 'true')
  const res = await request(`/result/export?${params.toString()}`, { raw: true })
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `计提结果-${period}-${new Date().toISOString().slice(0, 10)}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

export function dashboardStats(period, branchId = null) {
  const params = new URLSearchParams()
  if (period) params.set('period', period)
  if (branchId) params.set('branchId', branchId)
  const query = params.toString()
  return request(`/dashboard${query ? `?${query}` : ''}`)
}

/* ------------------------------------------------------------------ */
/* 导入                                                                */
/* ------------------------------------------------------------------ */

export function previewImport({ bizType, period, branchId, file }) {
  const form = new FormData()
  form.append('file', file)
  form.append('bizType', bizType)
  form.append('period', period)
  if (branchId) form.append('branchId', branchId)
  return request(`/import/preview`, { method: 'POST', form })
}

export function commitImport(batchId) {
  return request('/import/commit', { method: 'POST', body: { batchId } })
}

export function queryBatches({ bizType, period, keyword } = {}) {
  const params = new URLSearchParams()
  if (bizType) params.set('bizType', bizType)
  if (period) params.set('period', period)
  if (keyword) params.set('keyword', keyword)
  const query = params.toString()
  return request(`/import/batch${query ? `?${query}` : ''}`)
}

export function queryBatchDetails(batchId) {
  return request(`/import/batch/${batchId}/detail`)
}

export async function downloadTemplate(bizType, period, branchId) {
  const params = new URLSearchParams({ bizType, period })
  if (branchId) params.set('branchId', branchId)
  const res = await request(`/import/template?${params.toString()}`, { raw: true })
  const blob = await res.blob()
  const url = URL.createObjectURL(blob)
  const a = document.createElement('a')
  a.href = url
  a.download = `${bizType === 'TARGET' ? '目标' : '完成值'}导入模板-${period}.csv`
  a.click()
  URL.revokeObjectURL(url)
}

/** 生成免文件的示例行（用于“载入示例数据”演示） */
export function sampleRows(bizType, period, branchId) {
  const target = bizType === BIZ.TARGET
  const branchPool = branchId
    ? refData.branches.filter((b) => b.id === Number(branchId))
    : listBranches().slice(0, 3)
  const base = { REV: 520, BB: 220, MOBILE: 320, GOV: 88, AR: 90 }
  const rows = []
  branchPool.forEach((b) => {
    listMetrics()
      .slice(0, 4)
      .forEach((m) => {
        rows.push({
          单位编码: b.branch_code,
          单位名称: b.branch_name,
          指标编码: m.metric_code,
          指标名称: m.metric_name,
          期间: period,
          [target ? '目标值' : '完成值']: target ? base[m.metric_code] : Math.round(base[m.metric_code] * 1.03)
        })
      })
  })
  return rows
}

/* ------------------------------------------------------------------ */
/* 日志                                                                */
/* ------------------------------------------------------------------ */

export function queryLogs({ module, action, keyword } = {}) {
  const params = new URLSearchParams()
  if (module) params.set('module', module)
  if (action) params.set('action', action)
  if (keyword) params.set('keyword', keyword)
  const query = params.toString()
  return request(`/log${query ? `?${query}` : ''}`)
}
