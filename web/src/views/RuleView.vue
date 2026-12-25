<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">规则配置</h1>
        <p class="page-desc">
          规则按版本管理，支持阶梯档位、封顶、保底、否决项与生效期间；新增或调整规则版本后无需改代码，重算即生效。
        </p>
      </div>
      <div class="toolbar">
        <el-button :icon="RefreshRight" @click="openTrial()">规则试算</el-button>
        <el-button type="primary" :icon="Plus" @click="openEdit()">新增规则</el-button>
      </div>
    </div>

    <div class="card">
      <div class="card-body">
        <div class="toolbar">
          <el-select v-model="filterMetric" style="width:180px" clearable placeholder="全部指标">
            <el-option v-for="m in metrics" :key="m.metric_code" :label="m.metric_name" :value="m.metric_code" />
          </el-select>
          <el-select v-model="filterStatus" style="width:160px" clearable placeholder="全部状态">
            <el-option label="草稿" :value="0" />
            <el-option label="生效中" :value="1" />
            <el-option label="已停用" :value="2" />
          </el-select>
          <div class="spacer"></div>
          <span class="muted" style="font-size:12.5px">共 {{ rules.length }} 个规则版本</span>
        </div>
      </div>
    </div>

    <div class="card">
      <el-table :data="rules" stripe>
        <el-table-column label="规则" min-width="250">
          <template #default="{ row }">
            <div style="font-weight:600">{{ row.rule_name }}</div>
            <div class="muted mono" style="font-size:11.5px;margin-top:2px">
              {{ row.rule_code }} · v{{ row.version }}
            </div>
          </template>
        </el-table-column>
        <el-table-column prop="metric_name" label="适用指标" width="130" />
        <el-table-column label="计算方式" width="110">
          <template #default="{ row }">
            <el-tag size="small" effect="plain">{{ calcModeText(row.calc_mode) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="计基" width="110">
          <template #default="{ row }">
            <span style="font-size:12.5px">
              {{ row.base_type === 'TARGET' ? '目标值' : row.base_type === 'ACTUAL' ? '完成值' : '固定额' }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="档位依据" width="100">
          <template #default="{ row }">
            <span style="font-size:12.5px">{{ row.tier_field === 'RATE' ? '完成率' : '完成值' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="生效期间" width="185">
          <template #default="{ row }">
            <span style="font-size:12.5px">{{ row.start_period }} ~ {{ row.end_period || '长期' }}</span>
          </template>
        </el-table-column>
        <el-table-column label="封顶 / 保底" width="150">
          <template #default="{ row }">
            <span class="muted" style="font-size:12.5px">
              {{ row.cap_amount === null ? '不封顶' : fmtNum(row.cap_amount) }} /
              {{ row.floor_amount === null ? '不保底' : fmtNum(row.floor_amount) }}
            </span>
          </template>
        </el-table-column>
        <el-table-column label="否决项" width="110">
          <template #default="{ row }">
            <el-tag v-if="row.veto_enabled" size="small" type="danger" effect="plain">{{ row.veto_condition }}</el-tag>
            <span v-else class="muted" style="font-size:12.5px">未启用</span>
          </template>
        </el-table-column>
        <el-table-column label="状态" width="90" align="center">
          <template #default="{ row }">
            <el-tag size="small" :type="statusTag(row.status)" effect="dark">{{ statusText(row.status) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column label="操作" width="230" fixed="right">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openEdit(row)">编辑</el-button>
            <el-button link type="primary" size="small" @click="openTrial(row)">试算</el-button>
            <el-button link type="primary" size="small" @click="upgrade(row)">升版</el-button>
            <el-button
              v-if="row.status !== 1"
              link
              type="success"
              size="small"
              @click="changeStatus(row, 1)"
            >启用</el-button>
            <el-button v-else link type="warning" size="small" @click="changeStatus(row, 2)">停用</el-button>
            <el-button link type="danger" size="small" @click="remove(row)">删除</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <!-- 编辑规则 -->
    <el-dialog v-model="editVisible" :title="form.id ? `编辑规则（版本 v${form.version}）` : '新增规则'" width="940px" top="5vh">
      <el-alert
        v-if="form.id && form.status === 1"
        type="warning"
        show-icon
        :closable="false"
        style="margin-bottom:14px"
        title="该版本正在生效中，修改后需重新测算才会影响已生成结果"
      />
      <el-form :model="form" label-width="96px">
        <div class="form-grid">
          <el-form-item label="规则编码" required>
            <el-input v-model="form.rule_code" :disabled="!!form.id" placeholder="如 R-REV-001" />
          </el-form-item>
          <el-form-item label="规则名称" required>
            <el-input v-model="form.rule_name" placeholder="如 乡镇营业收入计提（现行）" />
          </el-form-item>
          <el-form-item label="适用指标" required>
            <el-select v-model="form.metric_code" style="width:100%">
              <el-option v-for="m in metrics" :key="m.metric_code" :label="`${m.metric_name}（${m.unit}）`" :value="m.metric_code" />
            </el-select>
          </el-form-item>
          <el-form-item label="计算方式" required>
            <el-select v-model="form.calc_mode" style="width:100%">
              <el-option label="阶梯（按档位）" value="TIER" />
              <el-option label="比例（单一比例）" value="RATE" />
              <el-option label="固定金额" value="FIXED" />
            </el-select>
          </el-form-item>
          <el-form-item label="计基类型" required>
            <el-select v-model="form.base_type" style="width:100%">
              <el-option label="目标值" value="TARGET" />
              <el-option label="完成值" value="ACTUAL" />
              <el-option label="固定金额" value="FIXED" />
            </el-select>
          </el-form-item>
          <el-form-item v-if="form.base_type === 'FIXED'" label="固定计基">
            <el-input v-model="form.base_amount" placeholder="固定计基金额（元）" />
          </el-form-item>
          <el-form-item v-else label="档位依据">
            <el-select v-model="form.tier_field" style="width:100%">
              <el-option label="完成率（完成值/目标值）" value="RATE" />
              <el-option label="完成值" value="ACTUAL" />
            </el-select>
          </el-form-item>
        </div>

        <el-divider content-position="left">生效期间</el-divider>
        <div class="form-grid">
          <el-form-item label="起始期间" required>
            <el-date-picker v-model="form.start_period" type="month" value-format="YYYY-MM" placeholder="yyyy-MM" style="width:100%" />
          </el-form-item>
          <el-form-item label="结束期间">
            <el-date-picker v-model="form.end_period" type="month" value-format="YYYY-MM" placeholder="留空表示长期有效" style="width:100%" />
          </el-form-item>
        </div>

        <el-divider content-position="left">阶梯档位（按{{ form.tier_field === 'RATE' ? '完成率' : '完成值' }}分档，上下限左闭右开）</el-divider>
        <el-table :data="form.tiers" size="small" border class="tier-editor">
          <el-table-column label="档位" width="60" align="center">
            <template #default="{ $index }">{{ $index + 1 }}</template>
          </el-table-column>
          <el-table-column label="下限（含）" min-width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.lower_bound" :controls="false" :min="0" placeholder="无下限" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="上限（不含）" min-width="130">
            <template #default="{ row }">
              <el-input-number v-model="row.upper_bound" :controls="false" :min="0" placeholder="无上限" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="计提比例（%）" min-width="140">
            <template #default="{ row }">
              <el-input-number v-model="row.rate_pct" :controls="false" :min="0" :precision="4" placeholder="仅比例档位填写" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="固定金额（元）" min-width="140">
            <template #default="{ row }">
              <el-input-number v-model="row.fixed_amount" :controls="false" :min="0" :precision="2" placeholder="仅固定档位填写" style="width:100%" />
            </template>
          </el-table-column>
          <el-table-column label="" width="60" align="center">
            <template #default="{ $index }">
              <el-button link type="danger" size="small" @click="form.tiers.splice($index, 1)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-button size="small" :icon="Plus" style="margin-top:8px" @click="addTier">添加档位</el-button>

        <el-divider content-position="left">封顶 / 保底</el-divider>
        <div class="form-grid">
          <el-form-item label="封顶金额">
            <el-input v-model="form.cap_amount" placeholder="留空表示不封顶" />
          </el-form-item>
          <el-form-item label="保底金额">
            <el-input v-model="form.floor_amount" placeholder="留空表示不保底" />
          </el-form-item>
        </div>

        <el-divider content-position="left">否决项</el-divider>
        <div class="form-grid">
          <el-form-item label="启用否决">
            <el-switch v-model="form.veto_enabled" />
          </el-form-item>
          <el-form-item label="否决条件">
            <el-input v-model="form.veto_condition" :disabled="!form.veto_enabled" placeholder="如 RATE<0.6（支持 RATE / ACTUAL）" />
          </el-form-item>
          <el-form-item label="否决后金额">
            <el-input v-model="form.veto_amount" :disabled="!form.veto_enabled" placeholder="触发否决后的计提金额，一般填 0" />
          </el-form-item>
        </div>

        <div class="form-grid">
          <el-form-item label="版本状态">
            <el-radio-group v-model="form.status">
              <el-radio :value="0">草稿</el-radio>
              <el-radio :value="1">生效</el-radio>
              <el-radio :value="2">停用</el-radio>
            </el-radio-group>
          </el-form-item>
          <el-form-item label="版本说明">
            <el-input v-model="form.remark" placeholder="本次调整说明" />
          </el-form-item>
        </div>
      </el-form>
      <template #footer>
        <el-button @click="editVisible = false">取消</el-button>
        <el-button type="primary" :loading="saving" @click="save">保存</el-button>
      </template>
    </el-dialog>

    <!-- 试算 -->
    <el-dialog v-model="trialVisible" title="规则试算" width="680px">
      <el-form :model="trial" label-width="88px">
        <el-form-item label="选择规则">
          <el-select v-model="trial.ruleId" style="width:100%">
            <el-option
              v-for="r in rules"
              :key="r.id"
              :label="`${r.rule_name} · v${r.version}（${statusText(r.status)}）`"
              :value="r.id"
            />
          </el-select>
        </el-form-item>
        <div class="form-grid">
          <el-form-item label="目标值">
            <el-input-number v-model="trial.target" :controls="false" :min="0" :precision="2" style="width:100%" />
          </el-form-item>
          <el-form-item label="完成值">
            <el-input-number v-model="trial.actual" :controls="false" :min="0" :precision="2" style="width:100%" />
          </el-form-item>
        </div>
      </el-form>

      <div v-if="trialResult">
        <el-alert
          v-if="!trialResult.ok"
          type="error"
          :closable="false"
          show-icon
          :title="`试算失败：${trialResult.error}`"
          style="margin-bottom:12px"
        />
        <div v-else class="trial-result">
          <div class="tr-item">
            <span class="tr-label">完成率</span>
            <b>{{ fmtPct(trialResult.completionRate) }}</b>
          </div>
          <div class="tr-item">
            <span class="tr-label">计基金额</span>
            <b>{{ fmtNum(trialResult.baseAmount) }}</b>
          </div>
          <div class="tr-item">
            <span class="tr-label">档位原始金额</span>
            <b>{{ fmtNum(trialResult.tierAmount) }}</b>
          </div>
          <div class="tr-item">
            <span class="tr-label">是否否决</span>
            <b :style="{ color: trialResult.vetoFlag ? '#f56c6c' : '#12b3a6' }">{{ trialResult.vetoFlag ? '是' : '否' }}</b>
          </div>
          <div class="tr-item highlight">
            <span class="tr-label">最终计提金额</span>
            <b>{{ fmtMoney(trialResult.finalAmount) }} 元</b>
          </div>
        </div>

        <div class="mini-title" style="margin:14px 0 8px">计算过程</div>
        <el-timeline style="padding-left:4px">
          <el-timeline-item
            v-for="(s, i) in trialResult.steps"
            :key="i"
            :color="i === trialResult.steps.length - 1 ? '#12b3a6' : '#1f6feb'"
          >
            <div style="font-size:13px;font-weight:600">{{ s.name }}</div>
            <div class="muted" style="font-size:12.5px;margin-top:2px">{{ s.detail }}</div>
          </el-timeline-item>
        </el-timeline>
      </div>
    </el-dialog>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { Plus, RefreshRight } from '@element-plus/icons-vue'
import {
  listMetrics,
  queryRules,
  saveRule,
  changeRuleStatus,
  newRuleVersion,
  deleteRule,
  trialRule
} from '../api'
import { fmtMoney, fmtNum, fmtPct } from '../utils/format'

const metrics = computed(() => listMetrics())
const filterMetric = ref(null)
const filterStatus = ref(null)

const rules = ref([])

async function load() {
  try {
    rules.value = await queryRules({ metricCode: filterMetric.value, status: filterStatus.value })
  } catch (e) {
    ElMessage.error(e.message || '规则加载失败')
    rules.value = []
  }
}

watch([filterMetric, filterStatus], load, { immediate: true })

const editVisible = ref(false)
const saving = ref(false)
const form = reactive({
  id: null,
  version: 1,
  rule_code: '',
  rule_name: '',
  metric_code: metrics.value[0]?.metric_code,
  calc_mode: 'TIER',
  base_type: 'TARGET',
  base_amount: '',
  tier_field: 'RATE',
  start_period: '',
  end_period: '',
  cap_amount: '',
  floor_amount: '',
  veto_enabled: true,
  veto_condition: 'RATE<0.6',
  veto_amount: '0',
  status: 0,
  remark: '',
  tiers: []
})

const trialVisible = ref(false)
const trial = reactive({ ruleId: null, target: 500, actual: 520 })
const trialResult = ref(null)

async function runTrial() {
  if (!trial.ruleId) {
    trialResult.value = null
    return
  }
  try {
    trialResult.value = await trialRule({
      ruleId: trial.ruleId,
      target: Number(trial.target || 0),
      actual: Number(trial.actual || 0)
    })
  } catch (e) {
    trialResult.value = { ok: false, error: e.message || '试算失败', steps: [] }
  }
}

watch(() => [trial.ruleId, trial.target, trial.actual], runTrial)

function statusText(s) {
  return s === 1 ? '生效中' : s === 2 ? '已停用' : '草稿'
}
function statusTag(s) {
  return s === 1 ? 'success' : s === 2 ? 'info' : 'warning'
}
function calcModeText(m) {
  return m === 'RATE' ? '比例' : m === 'FIXED' ? '固定' : '阶梯'
}

function emptyForm() {
  return {
    id: null,
    version: 1,
    rule_code: '',
    rule_name: '',
    metric_code: metrics.value[0]?.metric_code,
    calc_mode: 'TIER',
    base_type: 'TARGET',
    base_amount: '',
    tier_field: 'RATE',
    start_period: '',
    end_period: '',
    cap_amount: '',
    floor_amount: '',
    veto_enabled: false,
    veto_condition: '',
    veto_amount: '0',
    status: 0,
    remark: '',
    tiers: [{ lower_bound: null, upper_bound: null, rate_pct: null, fixed_amount: null }]
  }
}

function openEdit(row) {
  if (!row) {
    Object.assign(form, emptyForm())
  } else {
    Object.assign(form, {
      id: row.id,
      version: row.version,
      rule_code: row.rule_code,
      rule_name: row.rule_name,
      metric_code: row.metric_code,
      calc_mode: row.calc_mode,
      base_type: row.base_type,
      base_amount: row.base_amount ?? '',
      tier_field: row.tier_field,
      start_period: row.start_period,
      end_period: row.end_period || '',
      cap_amount: row.cap_amount ?? '',
      floor_amount: row.floor_amount ?? '',
      veto_enabled: !!row.veto_enabled,
      veto_condition: row.veto_condition || '',
      veto_amount: String(row.veto_amount ?? 0),
      status: row.status,
      remark: row.remark || '',
      tiers: row.tiers.map((t) => ({
        lower_bound: t.lower_bound === undefined ? null : t.lower_bound,
        upper_bound: t.upper_bound === undefined ? null : t.upper_bound,
        rate_pct: t.rate === null || t.rate === undefined ? null : Number((Number(t.rate) * 100).toFixed(6)),
        fixed_amount: t.fixed_amount === null || t.fixed_amount === undefined ? null : Number(t.fixed_amount)
      }))
    })
  }
  editVisible.value = true
}

function addTier() {
  form.tiers.push({ lower_bound: null, upper_bound: null, rate_pct: null, fixed_amount: null })
}

const numOrNull = (v) => (v === '' || v === null || v === undefined ? null : Number(v))

async function save() {
  if (!form.rule_code || !form.rule_name || !form.metric_code || !form.start_period) {
    ElMessage.warning('请填写规则编码、名称、适用指标与起始期间')
    return
  }
  if (form.calc_mode !== 'FIXED' && !form.tiers.length) {
    ElMessage.warning('请至少配置一个阶梯档位')
    return
  }
  if (form.calc_mode !== 'FIXED' && form.tiers.some((t) => t.rate_pct === null && t.fixed_amount === null)) {
    ElMessage.warning('每个档位需填写计提比例或固定金额')
    return
  }
  saving.value = true
  try {
    await saveRule({
      ...form,
      base_amount: numOrNull(form.base_amount),
      cap_amount: numOrNull(form.cap_amount),
      floor_amount: numOrNull(form.floor_amount),
      veto_enabled: form.veto_enabled ? 1 : 0,
      veto_amount: numOrNull(form.veto_amount) || 0,
      end_period: form.end_period || null,
      tiers: form.tiers.map((t) => ({
        lower_bound: numOrNull(t.lower_bound),
        upper_bound: numOrNull(t.upper_bound),
        rate: t.rate_pct === null ? null : Number(t.rate_pct) / 100,
        fixed_amount: numOrNull(t.fixed_amount)
      }))
    })
    ElMessage.success('规则已保存，可在计提结果页重新测算')
    editVisible.value = false
    await load()
  } catch (e) {
    ElMessage.error(e.message || '保存失败')
  } finally {
    saving.value = false
  }
}

async function changeStatus(row, status) {
  try {
    await changeRuleStatus(row.id, status)
    ElMessage.success(status === 1 ? `已启用 v${row.version}` : `已停用 v${row.version}`)
    await load()
  } catch (e) {
    ElMessage.error(e.message || '状态更新失败')
  }
}

async function upgrade(row) {
  try {
    const created = await newRuleVersion(row.id)
    ElMessage.success(`已基于 v${row.version} 生成新版本 v${created.version}（草稿）`)
    await load()
    openEdit(rules.value.find((r) => r.id === created.id))
  } catch (e) {
    ElMessage.error(e.message || '升版失败')
  }
}

async function remove(row) {
  try {
    await ElMessageBox.confirm(`确认删除 ${row.rule_name} v${row.version} 吗？`, '删除确认', { type: 'warning' })
  } catch (e) {
    return
  }
  try {
    await deleteRule(row.id)
    ElMessage.success('已删除')
    await load()
  } catch (e) {
    ElMessage.error(e.message || '删除失败')
  }
}

function openTrial(row) {
  trial.ruleId = row ? row.id : rules.value[0]?.id
  trialVisible.value = true
  runTrial()
}
</script>

<style scoped>
.form-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 0 18px;
}

.trial-result {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 10px;
  background: #f7faff;
  border: 1px solid #e3ecfd;
  border-radius: 10px;
  padding: 14px;
}

.tr-item { text-align: center; }
.tr-label { display: block; font-size: 12px; color: var(--text-sub); margin-bottom: 6px; }
.tr-item b { font-size: 16px; }
.tr-item.highlight b { font-size: 19px; color: #1f6feb; }

.mini-title { font-size: 13px; font-weight: 600; color: #334155; }
</style>
