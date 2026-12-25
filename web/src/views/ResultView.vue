<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">计提结果</h1>
        <p class="page-desc">
          按期间 + 单位 + 指标沉淀测算结果，记录命中规则版本、档位金额、封顶/保底调整与否决标记，可查看完整计算过程并导出。
        </p>
      </div>
      <div class="toolbar">
        <el-button :icon="Download" @click="exportCsv">导出 CSV</el-button>
        <el-button type="primary" :icon="RefreshRight" @click="recalcVisible = true">重新测算</el-button>
      </div>
    </div>

    <div class="card">
      <div class="card-body">
        <div class="toolbar">
          <el-select v-model="filters.period" style="width:150px">
            <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period" />
          </el-select>
          <el-select v-model="filters.branchId" style="width:180px" clearable placeholder="全部单位" :disabled="isBranchUser">
            <el-option v-for="b in branches" :key="b.id" :label="b.branch_name" :value="b.id" />
          </el-select>
          <el-select v-model="filters.metricCode" style="width:170px" clearable placeholder="全部指标">
            <el-option v-for="m in metrics" :key="m.metric_code" :label="m.metric_name" :value="m.metric_code" />
          </el-select>
          <el-input v-model="filters.keyword" style="width:190px" clearable placeholder="单位 / 指标关键字" :prefix-icon="Search" />
          <el-checkbox v-model="filters.vetoOnly" label="仅看否决项" border size="small" />
          <div class="spacer"></div>
          <span class="muted" style="font-size:12.5px">共 {{ rows.length }} 条</span>
        </div>
      </div>
    </div>

    <div class="summary-strip">
      <div class="ss-item">
        <span class="ss-label">本期计提合计</span>
        <span class="ss-value">{{ fmtMoney(totalAmount) }} <i>元</i></span>
      </div>
      <div class="ss-item">
        <span class="ss-label">结果条数</span>
        <span class="ss-value">{{ rows.length }}</span>
      </div>
      <div class="ss-item">
        <span class="ss-label">平均完成率</span>
        <span class="ss-value">{{ fmtPct(avgRate) }}</span>
      </div>
      <div class="ss-item">
        <span class="ss-label">触发否决</span>
        <span class="ss-value" :style="{ color: vetoCount ? '#f56c6c' : '#1f2937' }">{{ vetoCount }}</span>
      </div>
      <div class="ss-item">
        <span class="ss-label">最近测算</span>
        <span class="ss-value" style="font-size:14px">{{ lastCalcTime }}</span>
      </div>
    </div>

    <div class="card">
      <el-table :data="pagedRows" stripe>
        <el-table-column label="单位" min-width="140">
          <template #default="{ row }">
            <div>{{ row.branch_name }}</div>
            <div class="muted mono" style="font-size:11.5px">{{ row.branch_code }}</div>
          </template>
        </el-table-column>
        <el-table-column prop="metric_name" label="指标" width="130" />
        <el-table-column label="目标值" width="100" align="right">
          <template #default="{ row }"><span class="num">{{ fmtNum(row.target_value) }}</span></template>
        </el-table-column>
        <el-table-column label="完成值" width="100" align="right">
          <template #default="{ row }"><span class="num">{{ fmtNum(row.actual_value) }}</span></template>
        </el-table-column>
        <el-table-column label="完成率" width="170">
          <template #default="{ row }">
            <el-progress
              :percentage="Math.min(100, Math.round((row.completion_rate || 0) * 100))"
              :color="rateColor(row.completion_rate)"
              :stroke-width="8"
              :show-text="false"
            />
            <span style="font-size:12px;color:#475569">{{ fmtPct(row.completion_rate) }}</span>
          </template>
        </el-table-column>
        <el-table-column label="命中规则" width="165">
          <template #default="{ row }">
            <span class="mono" style="font-size:12px">{{ row.rule_code }} v{{ row.rule_version }}</span>
          </template>
        </el-table-column>
        <el-table-column label="计基 / 档位金额" width="150" align="right">
          <template #default="{ row }">
            <div class="num">{{ fmtNum(row.base_amount) }}</div>
            <div class="muted num" style="font-size:12px">{{ fmtNum(row.tier_amount) }}</div>
          </template>
        </el-table-column>
        <el-table-column label="封顶/保底" width="130">
          <template #default="{ row }">
            <template v-if="row.cap_amount !== null">
              <el-tag size="small" type="warning" effect="plain">封顶 {{ fmtNum(row.cap_amount) }}</el-tag>
            </template>
            <template v-else-if="row.floor_amount !== null">
              <el-tag size="small" type="info" effect="plain">保底 {{ fmtNum(row.floor_amount) }}</el-tag>
            </template>
            <span v-else class="muted" style="font-size:12.5px">未触发</span>
          </template>
        </el-table-column>
        <el-table-column label="否决" width="80" align="center">
          <template #default="{ row }">
            <el-tag v-if="row.veto_flag === 1" size="small" type="danger">否决</el-tag>
            <span v-else class="muted" style="font-size:12.5px">-</span>
          </template>
        </el-table-column>
        <el-table-column label="最终计提（元）" width="135" align="right">
          <template #default="{ row }"><b class="num">{{ fmtMoney(row.final_amount) }}</b></template>
        </el-table-column>
        <el-table-column label="操作" width="90" fixed="right" align="center">
          <template #default="{ row }">
            <el-button link type="primary" size="small" @click="openDetail(row)">计算明细</el-button>
          </template>
        </el-table-column>
      </el-table>
      <div class="pager-bar" style="padding:12px 18px 16px">
        <el-pagination v-model:current-page="page" :page-size="15" :total="rows.length" layout="total, prev, pager, next" background />
      </div>
    </div>

    <!-- 重新测算 -->
    <el-dialog v-model="recalcVisible" title="重新测算" width="540px" :close-on-click-modal="false">
      <el-alert
        type="info"
        :closable="false"
        show-icon
        title="测算将按当前生效的规则版本覆盖本期间已有结果，不会影响其他期间数据"
        style="margin-bottom:14px"
      />
      <el-form label-width="90px">
        <el-form-item label="考核期间">
          <el-select v-model="recalcPeriod" style="width:100%">
            <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period" />
          </el-select>
        </el-form-item>
        <el-form-item label="测算范围">
          <el-select v-model="recalcBranch" style="width:100%" :disabled="isBranchUser">
            <el-option label="全部单位" value="" />
            <el-option v-for="b in branches" :key="b.id" :label="b.branch_name" :value="b.id" />
          </el-select>
        </el-form-item>
      </el-form>
      <div v-if="lastResult" style="margin-top:6px">
        <el-alert
          :type="lastResult.computed ? 'success' : 'warning'"
          :closable="false"
          show-icon
          :title="`测算完成：生成 ${lastResult.computed} 条结果，合计 ${fmtMoney(lastResult.total)} 元，跳过 ${lastResult.skipped.length} 条`"
        />
        <el-collapse v-if="lastResult.skipped.length" style="margin-top:10px">
          <el-collapse-item :title="`查看被跳过的 ${lastResult.skipped.length} 条明细`">
            <el-table :data="lastResult.skipped" size="small" max-height="220">
              <el-table-column prop="branch_name" label="单位" />
              <el-table-column prop="metric_name" label="指标" width="120" />
              <el-table-column prop="reason" label="跳过原因" />
            </el-table>
          </el-collapse-item>
        </el-collapse>
      </div>
      <template #footer>
        <el-button @click="recalcVisible = false">关闭</el-button>
        <el-button type="primary" :loading="calculating" @click="doRecalc">
          {{ calculating ? '测算中…' : '开始测算' }}
        </el-button>
      </template>
    </el-dialog>

    <!-- 明细 -->
    <el-drawer v-model="detailVisible" title="计算过程明细" size="560px">
      <template v-if="detail">
        <div class="detail-head">
          <div>
            <div style="font-size:16px;font-weight:700">{{ detail.branch_name }} · {{ detail.metric_name }}</div>
            <div class="muted" style="font-size:12.5px;margin-top:4px">
              {{ periodLabel(detail.period) }} · 批次号 {{ detail.calc_batch_no }}
            </div>
          </div>
          <div class="amount-badge">{{ fmtMoney(detail.final_amount) }} 元</div>
        </div>

        <el-descriptions :column="2" size="small" border style="margin-top:14px">
          <el-descriptions-item label="目标值">{{ fmtNum(detail.target_value) }}</el-descriptions-item>
          <el-descriptions-item label="完成值">{{ fmtNum(detail.actual_value) }}</el-descriptions-item>
          <el-descriptions-item label="完成率">{{ fmtPct(detail.completion_rate) }}</el-descriptions-item>
          <el-descriptions-item label="命中规则">{{ detail.rule_code }} v{{ detail.rule_version }}</el-descriptions-item>
          <el-descriptions-item label="计基金额">{{ fmtNum(detail.base_amount) }}</el-descriptions-item>
          <el-descriptions-item label="档位原始金额">{{ fmtNum(detail.tier_amount) }}</el-descriptions-item>
          <el-descriptions-item label="封顶金额">{{ detail.cap_amount === null ? '-' : fmtNum(detail.cap_amount) }}</el-descriptions-item>
          <el-descriptions-item label="保底金额">{{ detail.floor_amount === null ? '-' : fmtNum(detail.floor_amount) }}</el-descriptions-item>
          <el-descriptions-item label="否决标记">
            <el-tag size="small" :type="detail.veto_flag ? 'danger' : 'success'" effect="plain">
              {{ detail.veto_flag ? '已触发否决' : '未触发' }}
            </el-tag>
          </el-descriptions-item>
          <el-descriptions-item label="计算时间">{{ fmtDateTime(detail.calc_time) }}</el-descriptions-item>
        </el-descriptions>

        <div class="mini-title" style="margin:18px 0 10px">计算过程</div>
        <el-timeline style="padding-left:4px">
          <el-timeline-item
            v-for="(s, i) in detail.calc_detail?.steps || []"
            :key="i"
            :color="i === (detail.calc_detail?.steps || []).length - 1 ? '#12b3a6' : '#1f6feb'"
          >
            <div style="font-size:13px;font-weight:600">{{ s.name }}</div>
            <div class="muted" style="font-size:12.5px;margin-top:2px">{{ s.detail }}</div>
          </el-timeline-item>
        </el-timeline>

        <el-button v-if="isAdmin" type="primary" plain style="width:100%;margin-top:8px" @click="$router.push('/rule')">
          查看当前规则配置
        </el-button>
      </template>
    </el-drawer>
  </div>
</template>

<script setup>
import { computed, reactive, ref, watch } from 'vue'
import { ElMessage } from 'element-plus'
import { Download, RefreshRight, Search } from '@element-plus/icons-vue'
import { authState } from '../store/auth'
import { listBranches, listMetrics, listPeriods, queryResults, recompute, exportResults } from '../api'
import { fmtDateTime, fmtMoney, fmtNum, fmtPct, periodLabel } from '../utils/format'

const periods = computed(() => listPeriods())
const metrics = computed(() => listMetrics())
const branches = computed(() => listBranches())
const isBranchUser = computed(() => authState.user?.role_code === 'BRANCH_USER')
const isAdmin = computed(() => authState.user?.role_code === 'SYS_ADMIN')

const filters = reactive({
  period: listPeriods().find((p) => p.status === 1)?.period || listPeriods()[0]?.period,
  branchId: isBranchUser.value ? authState.user.branch_id : null,
  metricCode: null,
  keyword: '',
  vetoOnly: false
})

const page = ref(1)
const recalcVisible = ref(false)
const calculating = ref(false)
const recalcPeriod = ref(filters.period)
const recalcBranch = ref(isBranchUser.value ? authState.user.branch_id : '')
const lastResult = ref(null)

const detailVisible = ref(false)
const detail = ref(null)
const rows = ref([])

async function load() {
  if (!filters.period) {
    rows.value = []
    return
  }
  try {
    rows.value = await queryResults({
      period: filters.period,
      branchId: isBranchUser.value ? authState.user.branch_id : filters.branchId,
      metricCode: filters.metricCode,
      keyword: filters.keyword,
      vetoOnly: filters.vetoOnly
    })
  } catch (e) {
    ElMessage.error(e.message || '计提结果加载失败')
    rows.value = []
  }
}

const pagedRows = computed(() => rows.value.slice((page.value - 1) * 15, page.value * 15))
const totalAmount = computed(() => rows.value.reduce((s, r) => s + Number(r.final_amount || 0), 0))
const avgRate = computed(() => {
  const list = rows.value.filter((r) => r.completion_rate !== null)
  return list.length ? list.reduce((s, r) => s + Number(r.completion_rate), 0) / list.length : null
})
const vetoCount = computed(() => rows.value.filter((r) => r.veto_flag === 1).length)
const lastCalcTime = computed(() => {
  const times = rows.value.map((r) => r.calc_time).filter(Boolean).sort()
  return times.length ? times[times.length - 1] : '-'
})

watch(
  () => [filters.period, filters.branchId, filters.metricCode, filters.keyword, filters.vetoOnly],
  () => {
    page.value = 1
    load()
  },
  { immediate: true }
)

function rateColor(v) {
  if (v === null || v === undefined) return '#94a3b8'
  if (v >= 1) return '#12b3a6'
  if (v >= 0.8) return '#1f6feb'
  if (v >= 0.6) return '#e6a23c'
  return '#f56c6c'
}

function openDetail(row) {
  detail.value = row
  detailVisible.value = true
}

async function doRecalc() {
  calculating.value = true
  try {
    const res = await recompute({ period: recalcPeriod.value, branchId: recalcBranch.value || null })
    lastResult.value = res
    filters.period = recalcPeriod.value
    await load()
    ElMessage.success(`测算完成，生成 ${res.computed} 条结果，合计 ${fmtMoney(res.total)} 元`)
  } catch (e) {
    ElMessage.error(e.message || '测算失败')
  } finally {
    calculating.value = false
  }
}

async function exportCsv() {
  if (!rows.value.length) {
    ElMessage.warning('当前筛选条件下没有可导出的数据')
    return
  }
  try {
    await exportResults({
      period: filters.period,
      branchId: isBranchUser.value ? authState.user.branch_id : filters.branchId,
      metricCode: filters.metricCode,
      vetoOnly: filters.vetoOnly
    })
    ElMessage.success(`已导出 ${rows.value.length} 条结果`)
  } catch (e) {
    ElMessage.error(e.message || '导出失败')
  }
}
</script>

<style scoped>
.summary-strip {
  display: grid;
  grid-template-columns: repeat(5, 1fr);
  gap: 12px;
  margin: 16px 0;
}

.ss-item {
  background: #fff;
  border: 1px solid var(--line);
  border-radius: 10px;
  padding: 12px 16px;
}

.ss-label { display: block; font-size: 12px; color: var(--text-sub); }
.ss-value { display: block; font-size: 20px; font-weight: 700; margin-top: 5px; }
.ss-value i { font-size: 12px; font-style: normal; color: var(--text-sub); font-weight: 400; }

.detail-head {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 14px;
  background: linear-gradient(120deg, #eef4ff, #f7fbff);
  border: 1px solid #e2ecfd;
  border-radius: 10px;
  padding: 14px 16px;
}

.amount-badge {
  font-size: 19px;
  font-weight: 700;
  color: #1f6feb;
  white-space: nowrap;
}

.mini-title { font-size: 13px; font-weight: 600; color: #334155; }
</style>
