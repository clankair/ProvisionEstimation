<template>
  <el-dialog
    v-model="visible"
    :title="biz === 'TARGET' ? '目标值导入（拖入解析）' : '完成值导入（拖入解析）'"
    width="980px"
    top="6vh"
    :close-on-click-modal="false"
    @closed="reset"
  >
    <el-steps :active="step" align-center finish-status="success" style="margin-bottom:18px">
      <el-step title="选择文件" description="拖入或点击选择 Excel / CSV" />
      <el-step title="预览校验" description="表头映射与逐行校验" />
      <el-step title="导入完成" description="入库并自动测算" />
    </el-steps>

    <!-- step 0 -->
    <div v-if="step === 0">
      <div
        class="drop-zone"
        :class="{ 'is-over': dragging }"
        @click="pickFile"
        @dragover.prevent="dragging = true"
        @dragleave.prevent="dragging = false"
        @drop.prevent="onDrop"
      >
        <div class="dz-icon"><el-icon><UploadFilled /></el-icon></div>
        <div class="dz-title">将 {{ biz === 'TARGET' ? '目标' : '完成值' }} 文件拖到此处，或点击选择文件</div>
        <div class="dz-tip">
          支持 .xlsx / .xls / .csv，默认导入期间
          <b>{{ periodLabel(period) }}</b>，文件提交后端自动识别表头（单位编码、指标编码、{{ biz === 'TARGET' ? '目标值' : '完成值' }} 等）并逐行校验
        </div>
      </div>
      <input ref="fileInput" type="file" accept=".xlsx,.xls,.csv" style="display:none" @change="onSelect" />

      <div class="toolbar" style="margin-top:14px">
        <el-button :icon="Download" @click="downloadTemplate">下载导入模板</el-button>
        <el-button :icon="MagicStick" @click="loadSample">载入示例数据（免文件演示）</el-button>
        <div class="spacer"></div>
        <span class="muted" style="font-size:12.5px">提示：文件上传后由后端解析，单文件不超过 5MB、单次不超过 5000 行</span>
      </div>

      <el-alert type="info" :closable="false" show-icon style="margin-top:14px">
        <template #title>
          必填列：{{ biz === 'TARGET' ? '单位编码（或单位名称）、指标编码（或指标名称）、目标值' : '单位编码（或单位名称）、指标编码（或指标名称）、完成值' }}；
          期间列可选，缺省取当前选择期间。
        </template>
      </el-alert>
    </div>

    <!-- step 1 -->
    <div v-if="step === 1 && preview">
      <el-alert
        v-if="preview.duplicate"
        type="error"
        show-icon
        :closable="false"
        style="margin-bottom:12px"
        title="重复导入拦截"
        :description="`该文件已于 ${preview.duplicate.created_at} 导入（批次号 ${preview.duplicate.batch_no}），请勿重复导入。`"
      />
      <el-alert
        v-if="preview.missing.length"
        type="error"
        show-icon
        :closable="false"
        style="margin-bottom:12px"
        title="缺少必填列"
        :description="`未识别到：${preview.missing.join('、')}，请检查表头或补充字段映射配置。`"
      />
      <el-alert
        v-if="preview.unknownHeaders.length"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom:12px"
        title="存在未识别表头"
        :description="`${preview.unknownHeaders.join('、')} 未匹配到系统字段，将被忽略。`"
      />

      <div class="grid-2">
        <div>
          <div class="mini-title">字段映射</div>
          <el-table :data="preview.mapping" size="small" border max-height="180">
            <el-table-column prop="header" label="Excel 表头" min-width="110" />
            <el-table-column label="映射系统字段" min-width="120">
              <template #default="{ row }">
                <el-tag v-if="row.field" size="small" type="success" effect="plain">{{ row.label }}</el-tag>
                <el-tag v-else size="small" type="info" effect="plain">未识别</el-tag>
              </template>
            </el-table-column>
          </el-table>
        </div>
        <div>
          <div class="mini-title">校验汇总</div>
          <div class="sum-grid">
            <div class="sum-item">
              <div class="s-label">文件</div>
              <div class="s-value" style="font-size:13px">{{ preview.fileName }}</div>
            </div>
            <div class="sum-item">
              <div class="s-label">总行数</div>
              <div class="s-value">{{ preview.totalRows }}</div>
            </div>
            <div class="sum-item">
              <div class="s-label">通过</div>
              <div class="s-value" style="color:#12b3a6">{{ preview.successRows }}</div>
            </div>
            <div class="sum-item">
              <div class="s-label">失败</div>
              <div class="s-value" :style="{ color: preview.failRows ? '#f56c6c' : '#1f2937' }">{{ preview.failRows }}</div>
            </div>
            <div class="sum-item">
              <div class="s-label">导入期间</div>
              <div class="s-value" style="font-size:13px">{{ periodLabel(preview.period) }}</div>
            </div>
          </div>
          <el-alert type="success" :closable="false" show-icon style="margin-top:10px" title="校验通过的行将在确认后入库，并自动触发该期间测算" />
        </div>
      </div>

      <div class="mini-title" style="margin-top:14px">数据预览</div>
      <el-table
        :data="preview.rows"
        size="small"
        border
        max-height="280"
        :row-class-name="({ row }) => (row.valid ? '' : 'row-invalid')"
      >
        <el-table-column prop="rowNo" label="行号" width="62" align="center" />
        <el-table-column prop="branch_name" label="单位" min-width="130" show-overflow-tooltip />
        <el-table-column prop="metric_name" label="指标" min-width="120" />
        <el-table-column prop="period" label="期间" width="92" align="center" />
        <el-table-column label="数值" width="110" align="right">
          <template #default="{ row }"><span class="num">{{ row.value === null ? '-' : fmtNum(row.value) }}</span></template>
        </el-table-column>
        <el-table-column label="校验结果" min-width="220">
          <template #default="{ row }">
            <el-tag v-if="row.valid" size="small" type="success" effect="plain">通过</el-tag>
            <span v-else style="color:#f56c6c;font-size:12.5px">{{ row.error }}</span>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- step 2 -->
    <div v-if="step === 2 && result">
      <el-result icon="success" title="导入完成" :sub-title="`批次号 ${result.batchNo}，成功导入 ${preview?.successRows || 0} 行`">
        <template #extra>
          <div class="calc-summary" v-if="result.summary">
            <div class="cs-item">
              <span class="cs-label">自动测算结果</span>
              <span class="cs-value">{{ result.summary.computed }} 条</span>
            </div>
            <div class="cs-item">
              <span class="cs-label">跳过（缺数据/无规则）</span>
              <span class="cs-value">{{ result.summary.skipped.length }} 条</span>
            </div>
            <div class="cs-item">
              <span class="cs-label">本期计提合计</span>
              <span class="cs-value">{{ fmtMoney(result.summary.total) }} 元</span>
            </div>
          </div>
          <el-button @click="visible = false; $router.push('/import')">查看导入批次</el-button>
          <el-button type="primary" @click="visible = false; $router.push('/result')">查看计提结果</el-button>
        </template>
      </el-result>
    </div>

    <template #footer>
      <div style="display:flex;align-items:center">
        <span v-if="step === 1 && preview" class="muted" style="font-size:12.5px">
          文件：{{ preview.fileName }}，{{ preview.totalRows }} 行
        </span>
        <div style="flex:1"></div>
        <el-button v-if="step === 0" @click="visible = false">取消</el-button>
        <template v-if="step === 1">
          <el-button @click="step = 0">重新选择</el-button>
          <el-button :loading="committing" type="primary" :disabled="!preview?.canCommit" @click="doCommit">
            确认导入并测算
          </el-button>
        </template>
        <el-button v-if="step === 2" type="primary" @click="visible = false">完成</el-button>
      </div>
    </template>
  </el-dialog>
</template>

<script setup>
import { computed, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { UploadFilled, Download, MagicStick } from '@element-plus/icons-vue'
import { previewImport, commitImport, downloadTemplate as downloadTemplateApi, sampleRows } from '../api'
import { fmtMoney, fmtNum, periodLabel } from '../utils/format'

const props = defineProps({
  modelValue: { type: Boolean, default: false },
  biz: { type: String, default: 'TARGET' },
  period: { type: String, required: true },
  branchId: { type: [Number, String], default: null }
})
const emit = defineEmits(['update:modelValue', 'imported'])

const visible = computed({
  get: () => props.modelValue,
  set: (v) => emit('update:modelValue', v)
})

const step = ref(0)
const dragging = ref(false)
const fileInput = ref(null)
const preview = ref(null)
const result = ref(null)
const committing = ref(false)
const uploading = ref(false)

function reset() {
  step.value = 0
  dragging.value = false
  preview.value = null
  result.value = null
  committing.value = false
  uploading.value = false
  if (fileInput.value) fileInput.value.value = ''
}

function pickFile() {
  fileInput.value && fileInput.value.click()
}

function onSelect(e) {
  const file = e.target.files?.[0]
  if (file) handleFile(file)
}

function onDrop(e) {
  dragging.value = false
  const file = e.dataTransfer?.files?.[0]
  if (file) handleFile(file)
}

async function uploadFile(file, fileName) {
  uploading.value = true
  try {
    preview.value = await previewImport({
      bizType: props.biz,
      period: props.period,
      branchId: props.branchId,
      file: fileName ? new File([file], fileName, { type: 'text/csv' }) : file
    })
    step.value = 1
  } catch (e) {
    ElMessage.error(e.message || '文件解析失败，请检查文件格式')
    reset()
  } finally {
    uploading.value = false
  }
}

async function handleFile(file) {
  const name = String(file.name || '')
  const ext = name.split('.').pop().toLowerCase()
  if (!['xlsx', 'xls', 'csv'].includes(ext)) {
    ElMessage.error('文件格式不支持，仅支持 .xlsx / .xls / .csv')
    return
  }
  if (file.size === 0) {
    ElMessage.error('文件为空，请检查后重新上传')
    return
  }
  if (file.size > 5 * 1024 * 1024) {
    ElMessage.error('文件超过 5MB，请拆分后导入')
    return
  }
  await uploadFile(file)
}

function loadSample() {
  const rows = sampleRows(props.biz, props.period, props.branchId)
  if (!rows.length) {
    ElMessage.warning('暂无可用指标或单位，无法生成示例数据')
    return
  }
  const headers = Object.keys(rows[0])
  const csv = [headers.join(','), ...rows.map((r) => headers.map((h) => r[h] ?? '').join(','))].join('\r\n')
  uploadFile(csv, `示例-${props.biz === 'TARGET' ? '目标' : '完成值'}-${props.period}.csv`)
}

async function doCommit() {
  if (!preview.value?.batchId) {
    ElMessage.warning('预览已失效，请重新选择文件')
    return
  }
  committing.value = true
  try {
    const res = await commitImport(preview.value.batchId)
    result.value = res
    step.value = 2
    emit('imported', res)
    ElMessage.success(`导入成功，批次号 ${res.batchNo}`)
  } catch (e) {
    ElMessage.error(e.message || '导入失败')
  } finally {
    committing.value = false
  }
}

async function downloadTemplate() {
  try {
    await downloadTemplateApi(props.biz, props.period, props.branchId)
  } catch (e) {
    ElMessage.error(e.message || '模板下载失败')
  }
}

async function openWithFile(file) {
  preview.value = null
  result.value = null
  step.value = 0
  emit('update:modelValue', true)
  handleFile(file)
}

defineExpose({ reset, openWithFile, loadSample })
</script>

<style scoped>
.mini-title {
  font-size: 13px;
  font-weight: 600;
  margin-bottom: 8px;
  color: #334155;
}

.grid-2 {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px;
}

.sum-grid {
  display: grid;
  grid-template-columns: repeat(3, 1fr);
  gap: 8px;
}

.sum-item {
  border: 1px solid var(--line);
  border-radius: 8px;
  padding: 8px 10px;
  background: #fafcff;
}

.s-label { font-size: 11.5px; color: var(--text-sub); }
.s-value { font-size: 19px; font-weight: 700; margin-top: 2px; }

:deep(.row-invalid) {
  background: #fff5f5 !important;
}

.calc-summary {
  display: flex;
  justify-content: center;
  gap: 26px;
  margin: 4px 0 18px;
  background: #f6f9ff;
  border: 1px solid #e3ecfd;
  border-radius: 10px;
  padding: 14px 18px;
}

.cs-item { text-align: center; }
.cs-label { display: block; font-size: 12px; color: var(--text-sub); }
.cs-value { display: block; font-size: 17px; font-weight: 700; color: #1f6feb; margin-top: 4px; }
</style>
