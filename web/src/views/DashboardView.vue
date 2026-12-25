<template>
  <div class="page">
    <div class="page-head">
      <div>
        <h1 class="page-title">工作台</h1>
        <p class="page-desc">
          考核期间 {{ periodLabel(period) }} · {{ authState.user?.role_code === 'BRANCH_USER' ? '本单位数据概览' : '全量乡镇计提概览' }}
        </p>
      </div>
      <div class="toolbar">
        <el-select v-model="period" style="width:150px">
          <el-option v-for="p in periods" :key="p.period" :label="p.period_name" :value="p.period">
            <span>{{ p.period_name }}</span>
            <span class="muted" style="float:right;font-size:12px">{{ p.status === 1 ? '进行中' : '已封存' }}</span>
          </el-option>
        </el-select>
        <el-button :icon="Refresh" @click="refresh">刷新</el-button>
        <el-button v-if="canImport" type="primary" :icon="UploadFilled" @click="$router.push('/actual')">
          导入完成值
        </el-button>
        <el-button v-else type="primary" :icon="Aim" @click="$router.push('/target')">录入目标</el-button>
      </div>
    </div>

    <div class="kpi-grid">
      <div class="kpi">
        <div class="kpi-label">本期计提总额（元）</div>
        <div class="kpi-value">{{ fmtMoney(stats.totalAmount) }}</div>
        <div class="kpi-sub">覆盖 {{ stats.resultCount }} 条测算结果 · {{ stats.branchCount }} 个乡镇单位</div>
      </div>
      <div class="kpi">
        <div class="kpi-label">平均完成率</div>
        <div class="kpi-value" :style="{ color: rateColor(stats.avgRate) }">{{ fmtPct(stats.avgRate) }}</div>
        <div class="kpi-sub">全部指标完成率算术平均</div>
      </div>
      <div class="kpi">
        <div class="kpi-label">达标乡镇数</div>
        <div class="kpi-value" :style="{ color: '#1f6feb' }">{{ stats.qualifiedBranches }}<span style="font-size:15px;color:#64748b"> / {{ stats.branchCount }}</span></div>
        <div class="kpi-sub">单位内至少一项指标完成率 ≥ 100%</div>
      </div>
      <div class="kpi">
        <div class="kpi-label">否决/低完成（&lt;60%）</div>
        <div class="kpi-value" :style="{ color: stats.vetoCount ? '#f56c6c' : '#1f2937' }">{{ vetoLowCount }}</div>
        <div class="kpi-sub">触发否决项 {{ stats.vetoCount }} 条，需重点跟进</div>
      </div>
    </div>

    <div class="split-2" style="margin-top:16px">
      <div class="card">
        <div class="card-head">
          <div class="card-title">各乡镇计提金额排名</div>
          <span class="muted" style="font-size:12px">单位：元</span>
        </div>
        <div class="card-body">
          <EChart :option="barOption" :height="310" />
        </div>
      </div>
      <div class="card">
        <div class="card-head">
          <div class="card-title">指标完成率分布</div>
          <span class="muted" style="font-size:12px">条数</span>
        </div>
        <div class="card-body">
          <EChart :option="pieOption" :height="310" />
        </div>
      </div>
    </div>

    <div class="split-2" style="margin-top:16px">
      <div class="card">
        <div class="card-head">
          <div class="card-title">计提金额趋势</div>
          <span class="muted" style="font-size:12px">近 {{ stats.trend.length }} 个考核期间</span>
        </div>
        <div class="card-body">
          <EChart :option="lineOption" :height="260" />
        </div>
      </div>
      <div class="card">
        <div class="card-head">
          <div class="card-title">最近导入批次</div>
          <el-button link type="primary" size="small" @click="$router.push('/import')">查看全部</el-button>
        </div>
        <div class="card-body" style="padding-top:8px">
          <el-table :data="stats.recentBatches" size="small" :show-header="false">
            <el-table-column width="70">
              <template #default="{ row }">
                <el-tag size="small" :type="row.biz_type === 'TARGET' ? 'warning' : 'primary'" effect="plain">
                  {{ row.biz_type === 'TARGET' ? '目标' : '完成值' }}
                </el-tag>
              </template>
            </el-table-column>
            <el-table-column prop="file_name" show-overflow-tooltip>
              <template #default="{ row }">
                <div style="line-height:1.35">
                  <div style="font-size:13px">{{ row.file_name }}</div>
                  <div class="muted" style="font-size:11.5px">{{ row.batch_no }}</div>
                </div>
              </template>
            </el-table-column>
            <el-table-column width="130">
              <template #default="{ row }">
                <span :class="row.status === 3 ? 'text-warn' : 'muted'" style="font-size:12.5px">
                  {{ row.success_rows }}/{{ row.total_rows }} 行
                </span>
              </template>
            </el-table-column>
            <el-table-column prop="created_at" width="150" align="right">
              <template #default="{ row }"><span class="muted" style="font-size:12px">{{ row.created_at }}</span></template>
            </el-table-column>
          </el-table>
        </div>
      </div>
    </div>

    <div class="card" style="margin-top:16px">
      <div class="card-head">
        <div class="card-title">测算结果速览</div>
        <el-button link type="primary" size="small" @click="$router.push('/result')">进入计提结果</el-button>
      </div>
      <div class="card-body" style="padding-top:6px">
        <el-table :data="topRows" size="small" stripe>
          <el-table-column prop="branch_name" label="乡镇单位" min-width="140" />
          <el-table-column prop="metric_name" label="指标" width="140" />
          <el-table-column label="目标值" width="110" align="right">
            <template #default="{ row }"><span class="num">{{ fmtNum(row.target_value) }}</span></template>
          </el-table-column>
          <el-table-column label="完成值" width="110" align="right">
            <template #default="{ row }"><span class="num">{{ fmtNum(row.actual_value) }}</span></template>
          </el-table-column>
          <el-table-column label="完成率" width="180">
            <template #default="{ row }">
              <el-progress
                :percentage="Math.min(100, Math.round((row.completion_rate || 0) * 100))"
                :color="rateColor(row.completion_rate)"
                :stroke-width="10"
              >
                <span style="font-size:12px">{{ fmtPct(row.completion_rate) }}</span>
              </el-progress>
            </template>
          </el-table-column>
          <el-table-column label="规则版本" width="150">
            <template #default="{ row }">
              <span class="mono" style="font-size:12.5px">{{ row.rule_code }} v{{ row.rule_version }}</span>
            </template>
          </el-table-column>
          <el-table-column label="最终计提（元）" width="140" align="right">
            <template #default="{ row }"><b class="num">{{ fmtMoney(row.final_amount) }}</b></template>
          </el-table-column>
        </el-table>
      </div>
    </div>
  </div>
</template>

<script setup>
import { computed, ref, watch } from 'vue'
import { Refresh, UploadFilled, Aim } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import EChart from '../components/EChart.vue'
import { authState } from '../store/auth'
import { dashboardStats, ensureReferenceData, listPeriods, queryResults } from '../api'
import { fmtMoney, fmtNum, fmtPct, periodLabel } from '../utils/format'

const periods = computed(() => listPeriods())
const period = ref(listPeriods().find((p) => p.status === 1)?.period || listPeriods()[0]?.period)

const scopeBranch = computed(() =>
  authState.user?.role_code === 'BRANCH_USER' ? authState.user.branch_id : null
)

const canImport = computed(() => ['CITY_ADMIN', 'SYS_ADMIN'].includes(authState.user?.role_code))

const emptyStats = () => ({
  totalAmount: 0,
  avgRate: null,
  qualifiedBranches: 0,
  branchCount: 0,
  vetoCount: 0,
  resultCount: 0,
  trend: [],
  byBranch: [],
  dist: [
    { label: '达标（≥100%）', count: 0, color: '#12b3a6' },
    { label: '接近达标（80%~100%）', count: 0, color: '#1f6feb' },
    { label: '待提升（60%~80%）', count: 0, color: '#e6a23c' },
    { label: '否决/低于60%', count: 0, color: '#f56c6c' }
  ],
  recentBatches: [],
  recentLogs: []
})

const stats = ref(emptyStats())
const topRows = ref([])

async function load() {
  try {
    await ensureReferenceData()
    if (!period.value) {
      period.value = listPeriods().find((p) => p.status === 1)?.period || listPeriods()[0]?.period
    }
    if (!period.value) return
    stats.value = await dashboardStats(period.value, scopeBranch.value)
    const rows = await queryResults({ period: period.value, branchId: scopeBranch.value })
    topRows.value = rows.slice(0, 8)
  } catch (e) {
    ElMessage.error(e.message || '工作台数据加载失败')
    stats.value = emptyStats()
    topRows.value = []
  }
}

watch([period, scopeBranch], load, { immediate: true })

const vetoLowCount = computed(() => stats.value.dist[3]?.count || 0)

function rateColor(v) {
  if (v === null || v === undefined) return '#94a3b8'
  if (v >= 1) return '#12b3a6'
  if (v >= 0.8) return '#1f6feb'
  if (v >= 0.6) return '#e6a23c'
  return '#f56c6c'
}

const barOption = computed(() => {
  const data = stats.value.byBranch.map((b) => b.amount)
  const names = stats.value.byBranch.map((b) => b.branch_name.replace('分公司', ''))
  return {
    grid: { left: 8, right: 16, top: 20, bottom: 8, containLabel: true },
    tooltip: { trigger: 'axis', valueFormatter: (v) => fmtMoney(v) + ' 元' },
    xAxis: { type: 'category', data: names, axisLabel: { color: '#64748b', fontSize: 11 }, axisLine: { lineStyle: { color: '#e5e9f2' } } },
    yAxis: {
      type: 'value',
      axisLabel: { color: '#94a3b8', fontSize: 11 },
      splitLine: { lineStyle: { color: '#eef2f8' } }
    },
    series: [
      {
        type: 'bar',
        data,
        barWidth: '52%',
        itemStyle: {
          borderRadius: [4, 4, 0, 0],
          color: {
            type: 'linear',
            x: 0, y: 0, x2: 0, y2: 1,
            colorStops: [
              { offset: 0, color: '#3b8bf5' },
              { offset: 1, color: '#1f6feb' }
            ]
          }
        }
      }
    ]
  }
})

const pieOption = computed(() => ({
  tooltip: { trigger: 'item', formatter: '{b}: {c} 条 ({d}%)' },
  legend: { bottom: 0, icon: 'circle', itemWidth: 8, itemHeight: 8, textStyle: { fontSize: 11, color: '#64748b' } },
  series: [
    {
      type: 'pie',
      radius: ['46%', '68%'],
      center: ['50%', '44%'],
      avoidLabelOverlap: true,
      itemStyle: { borderColor: '#fff', borderWidth: 2 },
      label: { show: false },
      data: stats.value.dist.map((d) => ({ value: d.count, name: d.label, itemStyle: { color: d.color } }))
    }
  ]
}))

const lineOption = computed(() => ({
  grid: { left: 8, right: 18, top: 24, bottom: 8, containLabel: true },
  tooltip: { trigger: 'axis', valueFormatter: (v) => fmtMoney(v) + ' 元' },
  xAxis: {
    type: 'category',
    boundaryGap: false,
    data: stats.value.trend.map((t) => t.period),
    axisLabel: { color: '#64748b', fontSize: 11 },
    axisLine: { lineStyle: { color: '#e5e9f2' } }
  },
  yAxis: {
    type: 'value',
    axisLabel: { color: '#94a3b8', fontSize: 11 },
    splitLine: { lineStyle: { color: '#eef2f8' } }
  },
  series: [
    {
      type: 'line',
      smooth: true,
      symbolSize: 7,
      data: stats.value.trend.map((t) => t.amount),
      lineStyle: { width: 3, color: '#1f6feb' },
      itemStyle: { color: '#1f6feb' },
      areaStyle: {
        color: {
          type: 'linear',
          x: 0, y: 0, x2: 0, y2: 1,
          colorStops: [
            { offset: 0, color: 'rgba(31,111,235,.28)' },
            { offset: 1, color: 'rgba(31,111,235,0)' }
          ]
        }
      }
    }
  ]
}))

async function refresh() {
  await load()
  ElMessage.success('数据已刷新')
}
</script>
