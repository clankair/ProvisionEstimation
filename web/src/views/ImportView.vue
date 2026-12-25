<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">导入批次</h1>
        <p class="page-desc">记录每次目标 / 完成值文件的解析结果，含逐行校验结论，可追溯到原始行数据。</p>
      </div>
      <div class="toolbar">
        <el-tag type="info" effect="plain" size="small">文件由后端解析，批次与行级校验结果全程留痕</el-tag>
      </div>
    </div>

    <div class="card">
      <div class="card-body">
        <div class="toolbar">
          <el-select v-model="filters.bizType" style="width:150px" clearable placeholder="全部类型">
            <el-option label="目标" value="TARGET" />
            <el-option label="完成值" value="ACTUAL" />
          </el-select>
          <el-select v-model="filters.period" style="width:150px" clearable placeholder="全部期间">
            <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period" />
          </el-select>
          <el-input v-model="filters.keyword" style="width:220px" clearable placeholder="批次号 / 文件名" :prefix-icon="Search" />
          <div class="spacer"></div>
          <span class="muted" style="font-size:12.5px">共 {{ rows.length }} 个批次</span>
        </div>
      </div>
    </div>

    <div class="card">
      <el-table :data="rows" stripe>
        <el-table-column label="批次号" width="175">
          <template #default="{ row }"><span class="mono" style="font-size:12.5px">{{ row.batch_no }}</span></template>
        </el-table-column>
        <el-table-column label="类型" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" effect="plain" :type="row.biz_type === 'TARGET' ? 'warning' : 'primary'">
              {{ row.biz_type === 'TARGET' ? '目标' : '完成值' }}
            </el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="period" label="期间" width="95" align="center" />
        <el-table-column prop="branch_name" label="所属单位" width="130" />
        <el-table-column prop="file_name" label="文件名" min-width="220" show-overflow-tooltip />
        <el-table-column label="行数（成功/失败）" width="160" align="center">
          <template #default="{ row }">
            <span style="color:#12b3a6">{{ row.success_rows }}</span>
            <span class="muted"> / </span>
            <span :style="{ color: row.fail_rows ? '#f56c6c' : '#94a3b8' }">{{ row.fail_rows }}</span>
            <span class="muted" style="font-size:12px">（共 {{ row.total_rows }}）</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="100" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)" effect="dark">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column prop="uploader_name" label="上传人" width="95" />
        <el-table-column prop="created_at" label="上传时间" width="165">
          <template #default="{ row }"><span class="muted" style="font-size:12.5px">{{ fmtDateTime(row.created_at) }}</span></template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">明细</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <el-dialog v-model="detailVisible" title="批次明细" width="880px">
      <template v-if="current">
        <el-descriptions :column="3" size="small" border>
          <el-descriptions-item label="批次号">{{ current.batch_no }}</el-descriptions-item>
          <el-descriptions-item label="导入类型">{{ current.biz_type === 'TARGET' ? '目标' : '完成值' }}</el-descriptions-item>
          <el-descriptions-item label="考核期间">{{ current.period }}</el-descriptions-item>
          <el-descriptions-item label="文件名" :span="2">{{ current.file_name }}</el-descriptions-item>
          <el-descriptions-item label="文件大小">{{ (current.file_size / 1024).toFixed(1) }} KB</el-descriptions-item>
          <el-descriptions-item label="总行数">{{ current.total_rows }}</el-descriptions-item>
          <el-descriptions-item label="成功">{{ current.success_rows }}</el-descriptions-item>
          <el-descriptions-item label="失败">{{ current.fail_rows }}</el-descriptions-item>
          <el-descriptions-item label="上传人">{{ current.uploader_name }}</el-descriptions-item>
          <el-descriptions-item label="上传时间">{{ fmtDateTime(current.created_at) }}</el-descriptions-item>
          <el-descriptions-item label="状态">
            <el-tag size="small" :type="statusTag(current.status)" effect="dark">{{ statusText(current.status) }}</el-tag>
          </el-descriptions-item>
        </el-descriptions>

        <el-alert
          v-if="current.error_msg"
          type="error"
          :closable="false"
          show-icon
          :title="current.error_msg"
          style="margin-top:12px"
        />

        <div class="mini-title" style="margin:16px 0 8px">行级解析结果</div>
        <el-table v-if="details.length" :data="details" size="small" border max-height="320" :row-class-name="({ row }) => (row.valid_flag ? '' : 'row-invalid')">
          <el-table-column prop="row_no" label="行号" width="60" align="center" />
          <el-table-column label="单位" min-width="140">
            <template #default="{ row }">{{ row.row_data?.branchName || row.row_data?.单位名称 || '-' }}</template>
          </el-table-column>
          <el-table-column label="指标" min-width="120">
            <template #default="{ row }">{{ row.row_data?.metricName || row.row_data?.指标名称 || row.row_data?.指标编码 || '-' }}</template>
          </el-table-column>
          <el-table-column label="期间" width="95" align="center">
            <template #default="{ row }">{{ row.row_data?.period || row.row_data?.期间 || '-' }}</template>
          </el-table-column>
          <el-table-column label="数值" width="110" align="right">
            <template #default="{ row }">{{ row.row_data?.value ?? row.row_data?.目标值 ?? row.row_data?.完成值 ?? '-' }}</template>
          </el-table-column>
          <el-table-column label="校验" min-width="200">
            <template #default="{ row }">
              <el-tag v-if="row.valid_flag" size="small" type="success" effect="plain">通过</el-tag>
              <span v-else style="color:#f56c6c;font-size:12.5px">{{ row.error_msg }}</span>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-else description="该批次未保存行级明细（演示数据）" :image-size="70" />
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Search } from '@element-plus/icons-vue'
import { listPeriods, queryBatches, queryBatchDetails } from '../api'
import { fmtDateTime } from '../utils/format'

const periods = computed(() => listPeriods())
const filters = reactive({ bizType: null, period: null, keyword: '' })
const detailVisible = ref(false)
const current = ref(null)
const rows = ref([])
const details = ref([])

async function load() {
  try {
    rows.value = await queryBatches(filters)
  } catch (e) {
    ElMessage.error(e.message || '导入批次加载失败')
    rows.value = []
  }
}

watch(() => [filters.bizType, filters.period, filters.keyword], load, { immediate: true })

function statusText(s) {
  return ['待解析', '解析中', '导入成功', '部分失败', '导入失败'][s] || '未知'
}
function statusTag(s) {
  return s === 2 ? 'success' : s === 3 ? 'warning' : s === 4 ? 'danger' : 'info'
}

async function openDetail(row) {
  current.value = row
  detailVisible.value = true
  details.value = []
  try {
    details.value = await queryBatchDetails(row.id)
  } catch (e) {
    ElMessage.error(e.message || '批次明细加载失败')
  }
}
</script>

<style scoped>
.mini-title { font-size: 13px; font-weight: 600; color: #334155; }
:deep(.row-invalid) { background: #fff5f5 !important; }
</style>
