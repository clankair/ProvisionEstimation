<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">基础数据</h1>
        <p class="page-desc">维护组织单位、指标字典与考核期间，供目标、完成值与规则配置引用。</p>
      </div>
    </div>

    <div class="card">
      <el-tabs v-model="tab" style="padding:0 18px">
        <el-tab-pane label="组织单位" name="branch">
          <div class="toolbar" style="margin-bottom:12px">
            <span class="muted" style="font-size:12.5px">共 {{ branches.length }} 个单位</span>
            <div class="spacer"></div>
            <el-button type="primary" size="small" :icon="Plus" @click="openBranch()">新增单位</el-button>
          </div>
          <el-table :data="branches" stripe size="small">
            <el-table-column prop="branch_code" label="单位编码" width="120" />
            <el-table-column prop="branch_name" label="单位名称" min-width="160" />
            <el-table-column label="上级单位" width="130">
              <template #default="{ row }">{{ row.parent_code ? '市公司本级' : '—' }}</template>
            </el-table-column>
            <el-table-column prop="leader_name" label="乡镇负责人" width="130" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status ? 'success' : 'info'" effect="plain">
                  {{ row.status ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="created_at" label="创建时间" width="170" />
            <el-table-column label="操作" width="90" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openBranch(row)">编辑</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="指标字典" name="metric">
          <div class="toolbar" style="margin-bottom:12px">
            <span class="muted" style="font-size:12.5px">共 {{ metrics.length }} 个指标</span>
            <div class="spacer"></div>
            <el-button type="primary" size="small" :icon="Plus" @click="openMetric()">新增指标</el-button>
          </div>
          <el-table :data="metrics" stripe size="small">
            <el-table-column prop="metric_code" label="指标编码" width="140" />
            <el-table-column prop="metric_name" label="指标名称" min-width="160" />
            <el-table-column prop="unit" label="计量单位" width="110" />
            <el-table-column prop="value_scale" label="小数位" width="90" align="center" />
            <el-table-column label="状态" width="90" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status ? 'success' : 'info'" effect="plain">
                  {{ row.status ? '启用' : '停用' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="remark" label="备注" min-width="180" show-overflow-tooltip />
            <el-table-column label="操作" width="90" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openMetric(row)">编辑</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>

        <el-tab-pane label="考核期间" name="period">
          <div class="toolbar" style="margin-bottom:12px">
            <span class="muted" style="font-size:12.5px">共 {{ periods.length }} 个期间</span>
            <div class="spacer"></div>
            <el-button type="primary" size="small" :icon="Plus" @click="openPeriod()">新增期间</el-button>
          </div>
          <el-table :data="periods" stripe size="small">
            <el-table-column prop="period" label="期间编码" width="120" />
            <el-table-column prop="period_name" label="期间名称" min-width="150" />
            <el-table-column prop="start_date" label="开始日期" width="130" />
            <el-table-column prop="end_date" label="结束日期" width="130" />
            <el-table-column label="状态" width="100" align="center">
              <template #default="{ row }">
                <el-tag size="small" :type="row.status ? 'success' : 'info'" effect="plain">
                  {{ row.status ? '进行中' : '已封存' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column label="操作" width="90" align="center">
              <template #default="{ row }">
                <el-button link type="primary" size="small" @click="openPeriod(row)">编辑</el-button>
              </template>
            </el-table-column>
          </el-table>
        </el-tab-pane>
      </el-tabs>
    </div>

    <el-dialog v-model="branchVisible" :title="branchForm.id ? '编辑单位' : '新增单位'" width="460px">
      <el-form :model="branchForm" label-width="90px">
        <el-form-item label="单位编码" required>
          <el-input v-model="branchForm.branch_code" :disabled="!!branchForm.id" placeholder="如 BF13" />
        </el-form-item>
        <el-form-item label="单位名称" required>
          <el-input v-model="branchForm.branch_name" placeholder="如 新城分公司" />
        </el-form-item>
        <el-form-item label="乡镇负责人">
          <el-input v-model="branchForm.leader_name" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="branchForm.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="branchVisible = false">取消</el-button>
        <el-button type="primary" @click="saveBranchForm">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="metricVisible" :title="metricForm.isNew ? '新增指标' : '编辑指标'" width="460px">
      <el-form :model="metricForm" label-width="90px">
        <el-form-item label="指标编码" required>
          <el-input v-model="metricForm.metric_code" :disabled="!metricForm.isNew" placeholder="如 NEW_REV" />
        </el-form-item>
        <el-form-item label="指标名称" required>
          <el-input v-model="metricForm.metric_name" />
        </el-form-item>
        <el-form-item label="计量单位">
          <el-input v-model="metricForm.unit" placeholder="如 万元 / 户 / %" />
        </el-form-item>
        <el-form-item label="小数位">
          <el-input-number v-model="metricForm.value_scale" :min="0" :max="4" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="metricForm.status" :active-value="1" :inactive-value="0" active-text="启用" inactive-text="停用" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="metricVisible = false">取消</el-button>
        <el-button type="primary" @click="saveMetricForm">保存</el-button>
      </template>
    </el-dialog>

    <el-dialog v-model="periodVisible" :title="periodForm.isNew ? '新增考核期间' : '编辑考核期间'" width="460px">
      <el-form :model="periodForm" label-width="90px">
        <el-form-item label="期间" required>
          <el-date-picker v-model="periodForm.period" type="month" value-format="YYYY-MM" placeholder="yyyy-MM" style="width:100%" :disabled="!periodForm.isNew" @change="fillPeriod" />
        </el-form-item>
        <el-form-item label="期间名称">
          <el-input v-model="periodForm.period_name" />
        </el-form-item>
        <el-form-item label="开始日期">
          <el-date-picker v-model="periodForm.start_date" type="date" value-format="YYYY-MM-DD" style="width:100%" />
        </el-form-item>
        <el-form-item label="结束日期">
          <el-date-picker v-model="periodForm.end_date" type="date" value-format="YYYY-MM-DD" style="width:100%" />
        </el-form-item>
        <el-form-item label="状态">
          <el-switch v-model="periodForm.status" :active-value="1" :inactive-value="0" active-text="进行中" inactive-text="已封存" />
        </el-form-item>
      </el-form>
      <template #footer>
        <el-button @click="periodVisible = false">取消</el-button>
        <el-button type="primary" @click="savePeriodForm">保存</el-button>
      </template>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref } from 'vue'
import { ElMessage } from 'element-plus'
import { Plus } from '@element-plus/icons-vue'
import { listBranches, listAllMetrics, listPeriods, saveBranch, saveMetric, savePeriod } from '../api'

const tab = ref('branch')
const branches = computed(() => listBranches(true))
const metrics = computed(() => listAllMetrics())
const periods = computed(() => listPeriods().slice().sort((a, b) => (a.period < b.period ? -1 : 1)))

const branchVisible = ref(false)
const branchForm = reactive({ id: null, branch_code: '', branch_name: '', leader_name: '', status: 1 })

function openBranch(row) {
  Object.assign(branchForm, row || { id: null, branch_code: '', branch_name: '', leader_name: '', status: 1 })
  branchVisible.value = true
}
async function saveBranchForm() {
  if (!branchForm.branch_code || !branchForm.branch_name) {
    ElMessage.warning('请填写单位编码与名称')
    return
  }
  try {
    await saveBranch({ ...branchForm })
    ElMessage.success('已保存')
    branchVisible.value = false
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  }
}

const metricVisible = ref(false)
const metricForm = reactive({ isNew: true, metric_code: '', metric_name: '', unit: '', value_scale: 2, status: 1, remark: '' })

function openMetric(row) {
  Object.assign(metricForm, row ? { ...row, isNew: false } : { isNew: true, metric_code: '', metric_name: '', unit: '万元', value_scale: 2, status: 1, remark: '' })
  metricVisible.value = true
}
async function saveMetricForm() {
  if (!metricForm.metric_code || !metricForm.metric_name) {
    ElMessage.warning('请填写指标编码与名称')
    return
  }
  try {
    await saveMetric({ ...metricForm })
    ElMessage.success('已保存')
    metricVisible.value = false
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  }
}

const periodVisible = ref(false)
const periodForm = reactive({ isNew: true, period: '', period_name: '', start_date: '', end_date: '', status: 1 })

function openPeriod(row) {
  Object.assign(
    periodForm,
    row ? { ...row, isNew: false } : { isNew: true, period: '', period_name: '', start_date: '', end_date: '', status: 1 }
  )
  periodVisible.value = true
}
function fillPeriod(v) {
  if (!v) return
  const [y, m] = v.split('-')
  periodForm.period_name = `${y}年${Number(m)}月`
  const last = new Date(Number(y), Number(m), 0).getDate()
  periodForm.start_date = `${v}-01`
  periodForm.end_date = `${v}-${String(last).padStart(2, '0')}`
}
async function savePeriodForm() {
  if (!periodForm.period) {
    ElMessage.warning('请选择期间')
    return
  }
  try {
    await savePeriod({ ...periodForm })
    ElMessage.success('已保存')
    periodVisible.value = false
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  }
}
</script>
