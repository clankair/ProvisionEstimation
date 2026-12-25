<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">{{ isTarget ? '目标管理' : '完成值管理' }}</h1>
        <p class="page-desc">
          <template v-if="isTarget">
            各分公司录入或拖入本单位目标值，支持 Excel 自动识别表头、逐行校验；默认当前考核期间。
          </template>
          <template v-else>
            市公司管理员统一录入或拖入全部乡镇完成值，上传即自动触发测算，无需等待。
          </template>
        </p>
      </div>
      <div class="toolbar">
        <el-tag v-if="!canEdit" type="info" effect="plain" size="small">当前角色仅可查看</el-tag>
        <el-button v-if="canEdit" type="primary" :icon="Plus" @click="openEdit()">手工录入</el-button>
      </div>
    </div>

    <div class="card">
      <div class="card-body">
        <div class="toolbar">
          <el-select v-model="filters.period" style="width:150px" placeholder="考核期间">
            <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period" />
          </el-select>
          <el-select
            v-model="filters.branchId"
            style="width:180px"
            clearable
            placeholder="全部单位"
            :disabled="isBranchUser"
          >
            <el-option v-for="b in branches" :key="b.id" :label="b.branch_name" :value="b.id" />
          </el-select>
          <el-select v-model="filters.metricCode" style="width:170px" clearable placeholder="全部指标">
            <el-option v-for="m in metrics" :key="m.metric_code" :label="m.metric_name" :value="m.metric_code" />
          </el-select>
          <el-select v-model="filters.dataSource" style="width:140px" clearable placeholder="全部来源">
            <el-option label="手工录入" value="MANUAL" />
            <el-option label="Excel 导入" value="EXCEL" />
          </el-select>
          <el-input v-model="filters.keyword" style="width:190px" clearable placeholder="单位 / 指标关键字" :prefix-icon="Search" />
          <div class="spacer"></div>
          <el-button text @click="resetFilters">重置</el-button>
          <span class="muted" style="font-size:12.5px">共 {{ rows.length }} 条</span>
        </div>
      </div>
    </div>

    <div class="card">
      <div class="card-body" style="padding:14px 18px">
        <div
          class="drop-zone"
          :class="{ 'is-over': dragging }"
          style="padding:16px"
          @click="openImport()"
          @dragover.prevent="dragging = true"
          @dragleave.prevent="dragging = false"
          @drop.prevent="onDrop"
        >
          <div style="display:flex;align-items:center;justify-content:center;gap:12px;flex-wrap:wrap">
            <el-icon style="font-size:26px;color:var(--brand)"><UploadFilled /></el-icon>
            <div style="text-align:left">
              <div style="font-size:14px;font-weight:600">
                拖入 {{ isTarget ? '目标' : '完成值' }} Excel / CSV 文件，松手即解析
              </div>
              <div class="muted" style="font-size:12px;margin-top:3px">
                自动识别表头 → 字段映射 → 预览校验 → 入库并自动测算 · 默认期间 {{ periodLabel(filters.period) }}
              </div>
            </div>
            <el-button size="small" :icon="Download" @click.stop="downloadTemplate">下载模板</el-button>
          </div>
        </div>
      </div>
    </div>

    <div class="card">
      <el-table :data="pagedRows" stripe style="width:100%" :empty-text="'暂无数据，可手工录入或拖入 Excel 文件'">
        <el-table-column label="单位" min-width="150">
          <template #default="{ row }">
            <div>{{ row.branch_name }}</div>
            <div class="muted mono" style="font-size:11.5px">{{ row.branch_code }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="metric_name" label="指标" width="150" />
        <el-table-column prop="period" label="期间" width="100" align="center" />
        <el-table-column :label="isTarget ? '目标值' : '完成值'" width="140" align="right">
          <template #default="{ row }">
            <b class="num">{{ fmtNum(row.value, metricScale(row.metric_code)) }}</b>
            <span class="muted" style="font-size:12px;margin-left:4px">{{ row.unit }}</span>
          </template>
        </el-table-column>
        <el-table-column label="数据来源" width="120">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="row.data_source === 'EXCEL' ? 'success' : 'info'">
              {{ row.data_source === 'EXCEL' ? 'Excel 导入' : '手工录入' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column label="来源批次号" width="160">
          <template #default="{ row }">
            <span class="mono muted" style="font-size:12px">{{ row.batch_no || '-' }}</span>
          </template>
        </el-table-column>
        <el-table-column prop="updated_at" label="更新时间" width="170">
          <template #default="{ row }"><span class="muted" style="font-size:12.5px">{{ fmtDateTime(row.updated_at) }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="130" fixed="right" align="center">
          <template #default="{ row }">
            <template v-if="canEdit">
              <el-button link type="primary" size="small" @click="openEdit(row)">修改</el-button>
              <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
            </template>
            <span v-else class="muted" style="font-size:12.5px">-</span>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager-bar" style="padding:12px 18px 16px">
        <el-pagination
          v-model:current-page="page"
          :page-size="pageSize"
          :total="rows.length"
          layout="total, prev, pager, next"
          background
        />
      </div>
    </div>

    <ImportDialog
      ref="importDialogRef"
      v-model="importVisible"
      :biz="biz"
      :period="filters.period"
      :branch-id="isBranchUser ? authState.user.branch_id : filters.branchId"
      @imported="onImported"
    />

    <el-dialog v-model="editVisible" :title="form.id ? '修改' : '手工录入'" width="480px">
      <el-form :model="form" label-width="82px">
        <el-form-item label="考核期间" required>
          <el-select v-model="form.period" style="width:100%">
            <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period" />
          </el-select>
        </el-form-item>
        <el-form-item label="单位" required>
          <el-select v-model="form.branch_id" style="width:100%" :disabled="isBranchUser">
            <el-option v-for="b in branches" :key="b.id" :label="b.branch_name" :value="b.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="指标" required>
          <el-select v-model="form.metric_code" style="width:100%">
            <el-option v-for="m in metrics" :key="m.metric_code" :label="`${m.metric_name}（${m.unit}）`" :value="m.metric_code" />
          </el-select>
        </el-form-item>
        <el-form-item :label="isTarget ? '目标值' : '完成值'" required>
          <el-input-number v-model="form.value" :min="0" :precision="metricScale(form.metric_code)" :step="1" style="width:100%" controls-position="right" />
        </el-form-item>
        <el-form-item label="备注">
          <el-input v-model="form.remark" type="textarea" :rows="2" maxlength="100" show-word-limit />
        </el-form-item>
        <el-alert v-if="isTarget" type="warning" :closable="false" show-icon title="目标值为 0 将导致完成率无法计算，系统会在导入校验时拦截" />
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存并重算</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, Search, UploadFilled, Download } from '@element-plus/icons-vue'
import ImportDialog from './ImportDialog.vue'
import { authState } from '../store/auth'
import {
  BIZ,
  listBranches,
  listMetrics,
  listPeriods,
  queryValues,
  saveValue,
  removeValue,
  recompute,
  downloadTemplate as downloadTemplateApi
} from '../api'
import { fmtDateTime, fmtMoney, fmtNum, periodLabel } from '../utils/format'

const props = defineProps({
  biz: { type: String, default: 'TARGET' }
})

const isTarget = computed(() => props.biz === BIZ.TARGET)
const biz = computed(() => (isTarget.value ? BIZ.TARGET : BIZ.ACTUAL))
const periods = computed(() => listPeriods())
const metrics = computed(() => listMetrics())
const branches = computed(() => listBranches())
const isBranchUser = computed(() => authState.user?.role_code === 'BRANCH_USER')

const canEdit = computed(() => {
  if (authState.user?.role_code === 'SYS_ADMIN') return true
  if (isTarget.value) return authState.user?.role_code === 'BRANCH_USER'
  return authState.user?.role_code === 'CITY_ADMIN'
})

const filters = reactive({
  period: listPeriods().find((p) => p.status === 1)?.period || listPeriods()[0]?.period,
  branchId: isBranchUser.value ? authState.user.branch_id : null,
  metricCode: null,
  dataSource: null,
  keyword: ''
})

const page = ref(1)
const pageSize = 15
const loading = ref(false)
const rows = ref([])

const dragging = ref(false)
const importVisible = ref(false)
const importDialogRef = ref(null)
const editVisible = ref(false)
const saving = ref(false)

const form = reactive({
  id: null,
  period: filters.period,
  branch_id: isBranchUser.value ? authState.user.branch_id : listBranches()[0]?.id,
  metric_code: listMetrics()[0]?.metric_code,
  value: 0,
  remark: ''
})

async function load() {
  if (!filters.period) {
    rows.value = []
    return
  }
  loading.value = true
  try {
    rows.value = await queryValues(biz.value, {
      period: filters.period,
      branchId: isBranchUser.value ? authState.user.branch_id : filters.branchId,
      metricCode: filters.metricCode,
      dataSource: filters.dataSource,
      keyword: filters.keyword
    })
  } catch (e) {
    ElMessage.error(e.message || '数据加载失败')
    rows.value = []
  } finally {
    loading.value = false
  }
}

const pagedRows = computed(() => rows.value.slice((page.value - 1) * pageSize, page.value * pageSize))

watch(
  () => [filters.period, filters.branchId, filters.metricCode, filters.dataSource, filters.keyword, props.biz],
  () => {
    page.value = 1
    load()
  },
  { immediate: true }
)

function metricScale(code) {
  return metrics.value.find((x) => x.metric_code === code)?.value_scale ?? 2
}

function resetFilters() {
  filters.branchId = isBranchUser.value ? authState.user.branch_id : null
  filters.metricCode = null
  filters.dataSource = null
  filters.keyword = ''
}

function openImport() {
  importVisible.value = true
}

function onDrop(e) {
  dragging.value = false
  const file = e.dataTransfer?.files?.[0]
  if (!file) return
  importDialogRef.value?.openWithFile(file)
}

function onImported(res) {
  const s = res.summary
  if (s) {
    ElMessage.success(`导入完成，${s.computed} 条结果已自动重算，本期计提合计 ${fmtMoney(s.total)} 元`)
  }
  load()
}

function openEdit(row) {
  if (row) {
    Object.assign(form, {
      id: row.id,
      period: row.period,
      branch_id: row.branch_id,
      metric_code: row.metric_code,
      value: Number(row.value),
      remark: row.remark || ''
    })
  } else {
    Object.assign(form, {
      id: null,
      period: filters.period,
      branch_id: isBranchUser.value ? authState.user.branch_id : filters.branchId || branches.value[0]?.id,
      metric_code: filters.metricCode || metrics.value[0]?.metric_code,
      value: 0,
      remark: ''
    })
  }
  editVisible.value = true
}

async function save() {
  if (!form.branch_id || !form.metric_code) {
    ElMessage.warning('请选择单位与指标')
    return
  }
  if (form.value === null || form.value === undefined || Number.isNaN(Number(form.value))) {
    ElMessage.warning('请填写有效数值')
    return
  }
  if (isTarget.value && Number(form.value) === 0) {
    ElMessage.warning('目标值不能为 0，否则无法计算完成率')
    return
  }
  saving.value = true
  try {
    await saveValue(biz.value, { ...form })
    const calc = await recompute({ period: form.period })
    ElMessage.success(`保存成功，已重算 ${calc.computed} 条结果，合计 ${fmtMoney(calc.total)} 元`)
    editVisible.value = false
    filters.period = form.period
    await load()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(
      `确认删除 ${row.branch_name} ${periodLabel(row.period)} ${row.metric_name} 的记录吗？`,
      '删除确认',
      { type: 'warning' }
    )
  } catch (e) {
    return
  }
  try {
    await removeValue(biz.value, row.id)
    ElMessage.success('已删除')
    load()
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

async function downloadTemplate() {
  try {
    await downloadTemplateApi(
      biz.value,
      filters.period,
      isBranchUser.value ? authState.user.branch_id : null
    )
  } catch (e) {
    ElMessage.error(e.message || '模板下载失败')
  }
}
</script>
