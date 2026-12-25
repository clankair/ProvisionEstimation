<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">操作日志</h1>
        <p class="page-desc">记录登录、录入、导入、测算、导出等关键操作，含结果状态与越权拦截记录。</p>
      </div>
      <el-tag type="info" effect="plain" size="small">服务端留存最近 300 条</el-tag>
    </div>

    <div class="card">
      <div class="card-body">
        <div class="toolbar">
          <el-select v-model="filters.module" style="width:150px" clearable placeholder="全部模块">
            <el-option v-for="m in modules" :key="m" :label="m" :value="m" />
          </el-select>
          <el-select v-model="filters.action" style="width:150px" clearable placeholder="全部动作">
            <el-option v-for="a in actions" :key="a" :label="a" :value="a" />
          </el-select>
          <el-input v-model="filters.keyword" style="width:220px" clearable placeholder="操作人 / 业务键 / 说明" :prefix-icon="Search" />
          <div class="spacer"></div>
          <span class="muted" style="font-size:12.5px">共 {{ rows.length }} 条</span>
        </div>
      </div>
    </div>

    <div class="card">
      <el-table :data="pagedRows" stripe size="default">
        <el-table-column prop="created_at" label="操作时间" width="165">
          <template #default="{ row }"><span class="muted" style="font-size:12.5px">{{ fmtDateTime(row.created_at) }}</span></template>
        </el-table-column>
        <el-table-column label="操作人" width="130">
          <template #default="{ row }">
            <div>{{ row.username }}</div>
            <div class="muted" style="font-size:11.5px">{{ roleName(row.role_code) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="模块" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ moduleName(row.module) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="action" label="动作" width="100" />
        <el-table-column prop="biz_key" label="业务键" width="185">
          <template #default="{ row }"><span class="mono muted" style="font-size:12px">{{ row.biz_key || '-' }}</span></template>
        </el-table-column>
        <el-table-column prop="request_uri" label="请求路径" width="200">
          <template #default="{ row }"><span class="mono muted" style="font-size:12px">{{ row.request_uri || '-' }}</span></template>
        </el-table-column>
        <el-table-column label="结果" width="95" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="resultTag(row.result_code)" effect="dark">{{ resultText(row.result_code) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="result_msg" label="说明" min-width="220" show-overflow-tooltip />
        <el-table-column prop="cost_ms" label="耗时(ms)" width="95" align="right" />
      </el-table>
      <div class="pager-bar" style="padding:12px 18px 16px">
        <el-pagination v-model:current-page="page" :page-size="20" :total="rows.length" layout="total, prev, pager, next" background />
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { queryLogs, ROLE_LABEL } from '../api'
import { fmtDateTime } from '../utils/format'

const modules = ['AUTH', 'TARGET', 'ACTUAL', 'RULE', 'RESULT', 'IMPORT', 'USER']
const actions = ['LOGIN', 'LOGOUT', 'CREATE', 'UPDATE', 'DELETE', 'IMPORT', 'CALC', 'EXPORT', 'DENIED', 'ENABLE', 'DISABLE']
const filters = reactive({ module: null, action: null, keyword: '' })
const page = ref(1)

const rows = ref([])

async function load() {
  try {
    rows.value = await queryLogs(filters)
  } catch (e) {
    ElMessage.error(e.message || '操作日志加载失败')
    rows.value = []
  }
}

const pagedRows = computed(() => rows.value.slice((page.value - 1) * 20, page.value * 20))

watch(
  () => [filters.module, filters.action, filters.keyword],
  () => {
    page.value = 1
    load()
  },
  { immediate: true }
)

const moduleNames = {
  AUTH: '登录认证',
  TARGET: '目标',
  ACTUAL: '完成值',
  RULE: '规则',
  RESULT: '计提结果',
  IMPORT: '导入',
  USER: '用户权限'
}
function moduleName(m) {
  return moduleNames[m] || m
}
function roleName(r) {
  return ROLE_LABEL[r] || r || '-'
}
function resultText(code) {
  return code === 'SUCCESS' ? '成功' : code === 'FAIL' ? '失败' : code === 'DENIED' ? '拦截' : code
}
function resultTag(code) {
  return code === 'SUCCESS' ? 'success' : code === 'FAIL' ? 'danger' : 'warning'
}
</script>
