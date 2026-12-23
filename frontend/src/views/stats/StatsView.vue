<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import SelectButton from 'primevue/selectbutton'
import EmptyState from '@/common/components/EmptyState.vue'
import { EMPTY, formatDate, formatMonthDay, formatPercent } from '@/common/format'
import { useHotelStore } from '@/stores/hotel'
import StatsArrivalBars from './StatsArrivalBars.vue'
import StatsOccupancyChart from './StatsOccupancyChart.vue'
import StatsSparkline from './StatsSparkline.vue'
import StatsTypeHeatmap from './StatsTypeHeatmap.vue'
import { SOURCES, loadStats } from './statsData'

const PERIODS = [
  { label: '7일', value: 7 },
  { label: '14일', value: 14 },
  { label: '30일', value: 30 },
]

const hotel = useHotelStore()
const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)

const period = ref(14)
const stats = ref(null)
const loading = ref(false)
const failed = ref(false)
let requestNo = 0

async function load() {
  if (!businessDate.value) {
    return
  }
  const no = ++requestNo
  loading.value = true
  failed.value = false
  try {
    const next = await loadStats(businessDate.value, period.value)
    if (no === requestNo) {
      stats.value = next
    }
  } catch {
    if (no === requestNo) {
      failed.value = true
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

watch([businessDate, period], load, { immediate: true })

const current = computed(() => stats.value?.current ?? null)
const previous = computed(() => stats.value?.previous ?? null)
const rangeText = computed(() =>
  current.value ? `${formatDate(current.value.from)} – ${formatMonthDay(current.value.to)}` : '',
)
const sourceTotal = computed(() =>
  current.value ? current.value.sources.reduce((sum, source) => sum + source.count, 0) : 0,
)

function decimal(value) {
  return value === null ? EMPTY : value.toFixed(1)
}

function share(count) {
  return sourceTotal.value > 0 ? (count / sourceTotal.value) * 100 : 0
}

function delta(key, unit, digits = 0) {
  const now = current.value?.[key]
  const before = previous.value?.[key]
  if (!previous.value?.hasData || now === null || now === undefined || before === null) {
    return null
  }
  const diff = now - before
  const size = Math.abs(diff).toFixed(digits)
  if (Number(size) === 0) {
    return '변동 없음'
  }
  return `${diff > 0 ? '▲' : '▼'} ${size}${unit}`
}

const tiles = computed(() => {
  if (!current.value) {
    return []
  }
  const stat = current.value
  return [
    {
      key: 'soldNights',
      label: '판매 객실 수',
      value: `${stat.soldNights.toLocaleString('ko-KR')}박`,
      delta: delta('soldNights', '박'),
      values: stat.days.map((day) => day.sold),
    },
    {
      key: 'arrivalCount',
      label: '도착 예약',
      value: `${stat.arrivalCount.toLocaleString('ko-KR')}건`,
      delta: delta('arrivalCount', '건'),
      values: stat.arrivals.map((day) =>
        SOURCES.reduce((sum, source) => sum + day[source.code], 0),
      ),
    },
    {
      key: 'cancelRate',
      label: '취소율',
      value: formatPercent(stat.cancelRate),
      delta: delta('cancelRate', '%p', 1),
      values: stat.cancels,
    },
    {
      key: 'outOfOrderPerDay',
      label: '고장 객실',
      value: `하루 평균 ${stat.outOfOrderPerDay.toFixed(1)}실`,
      delta: delta('outOfOrderPerDay', '실', 1),
      values: stat.days.map((day) => day.outOfOrder),
    },
  ]
})

const facts = computed(() => {
  if (!current.value) {
    return []
  }
  const stat = current.value
  const dayText = (day) =>
    day ? `${formatPercent(day.occupancy)} · ${formatMonthDay(day.date)}` : EMPTY
  return [
    { label: '주말 평균', value: formatPercent(stat.weekendOccupancy) },
    { label: '평일 평균', value: formatPercent(stat.weekdayOccupancy) },
    { label: '최고', value: dayText(stat.best) },
    { label: '최저', value: dayText(stat.worst) },
  ]
})
</script>

<template>
  <div class="stats-page">
    <header class="stats-header">
      <h1 class="stats-title">통계</h1>
      <span class="stats-range tabular-nums">{{ rangeText }}</span>
      <SelectButton
        v-model="period"
        :options="PERIODS"
        option-label="label"
        option-value="value"
        :allow-empty="false"
        size="small"
        aria-label="기간"
        class="stats-period"
      />
    </header>

    <EmptyState v-if="failed" text="통계를 불러오지 못했습니다">
      <Button label="다시 시도" text size="small" @click="load" />
    </EmptyState>
    <EmptyState v-else-if="!current" text="통계를 불러오는 중입니다" />
    <div v-else :class="['stats-body', { 'is-loading': loading }]">
      <section class="stats-panel stats-hero">
        <div class="hero-side">
          <div class="hero-label">평균 점유율</div>
          <div class="hero-value tabular-nums">
            {{ decimal(current.occupancy) }}<span class="hero-unit">%</span>
          </div>
          <div v-if="delta('occupancy', '%p', 1)" class="hero-delta tabular-nums">
            이전 {{ period }}일보다 <b>{{ delta('occupancy', '%p', 1) }}</b>
          </div>
          <dl class="fact-list">
            <template v-for="fact in facts" :key="fact.label">
              <dt>{{ fact.label }}</dt>
              <dd class="tabular-nums">{{ fact.value }}</dd>
            </template>
          </dl>
        </div>
        <div class="hero-chart">
          <div class="panel-head">
            <h2 class="panel-title">일별 점유율</h2>
            <span class="panel-note">판매 객실 ÷ 판매 가능 객실, 회색 띠는 주말</span>
          </div>
          <StatsOccupancyChart :days="current.days" :average="current.occupancy" />
        </div>
      </section>

      <div class="stats-row">
        <section v-for="tile in tiles" :key="tile.key" class="stats-panel stats-tile">
          <div>
            <div class="tile-label">{{ tile.label }}</div>
            <div class="tile-value tabular-nums">{{ tile.value }}</div>
            <div v-if="tile.delta" class="tile-delta tabular-nums">
              이전 {{ period }}일보다 <b>{{ tile.delta }}</b>
            </div>
          </div>
          <StatsSparkline :values="tile.values" />
        </section>
      </div>

      <div class="stats-row">
        <section class="stats-panel is-wide">
          <div class="panel-head">
            <h2 class="panel-title">일별 도착 예약</h2>
            <span class="panel-note">체크인 날짜 기준, 취소 제외</span>
            <span class="legend">
              <span v-for="source in SOURCES" :key="source.code" class="legend-item">
                <i :style="{ background: source.color }" />{{ source.label }}
              </span>
            </span>
          </div>
          <StatsArrivalBars :dates="current.dates" :arrivals="current.arrivals" />
        </section>
        <section class="stats-panel is-wide">
          <div class="panel-head">
            <h2 class="panel-title">타입별 점유율</h2>
            <span class="panel-note">단위 %</span>
          </div>
          <StatsTypeHeatmap :dates="current.dates" :types="current.types" />
        </section>
        <section class="stats-panel is-narrow">
          <div class="panel-head">
            <h2 class="panel-title">예약 경로</h2>
            <span class="panel-note tabular-nums">예약 {{ sourceTotal }}건</span>
          </div>
          <div class="source-hero tabular-nums">
            {{ formatPercent(share(current.sources[1].count)) }}
            <span class="source-hero-label">OTA 비중</span>
          </div>
          <div class="source-bar" role="img" aria-label="예약 경로 비중">
            <template v-for="source in current.sources" :key="source.code">
              <div
                v-if="source.count > 0"
                v-tooltip.top="`${source.label} ${source.count}건`"
                :style="{ flex: source.count, background: source.color }"
              />
            </template>
          </div>
          <div class="source-legend">
            <span
              v-for="source in current.sources"
              :key="source.code"
              class="legend-item tabular-nums"
            >
              <i :style="{ background: source.color }" />{{ source.label }} {{ source.count }}건
            </span>
          </div>
          <dl class="fact-list is-source">
            <dt>취소율</dt>
            <dd class="tabular-nums">{{ formatPercent(current.cancelRate) }}</dd>
            <dt>노쇼</dt>
            <dd class="tabular-nums">{{ current.noShowCount }}건</dd>
            <dt>평균 숙박</dt>
            <dd class="tabular-nums">
              {{ current.averageNights === null ? EMPTY : `${current.averageNights.toFixed(1)}박` }}
            </dd>
          </dl>
        </section>
      </div>
    </div>
  </div>
</template>

<style scoped>
.stats-page {
  max-width: 1384px;
}

.stats-header {
  display: flex;
  align-items: center;
  gap: 16px;
  min-height: 36px;
  margin-bottom: 14px;
}

.stats-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.stats-range {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.stats-period {
  margin-left: auto;
}

.stats-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.stats-body.is-loading {
  opacity: 0.6;
}

.stats-panel {
  min-width: 0;
  padding: 16px 18px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
}

.stats-row {
  display: flex;
  gap: 12px;
}

.stats-row > .stats-panel {
  flex: 1;
}

.stats-row > .is-wide {
  flex: 1.15;
}

.stats-row > .is-narrow {
  flex: 0.56;
}

.stats-hero {
  display: flex;
  gap: 24px;
  padding: 18px 20px 12px;
}

.hero-side {
  display: flex;
  flex: 0 0 236px;
  flex-direction: column;
}

.hero-chart {
  flex: 1;
  min-width: 0;
}

.hero-label,
.tile-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.hero-value {
  margin-top: 2px;
  font-size: 56px;
  font-weight: 700;
  line-height: 64px;
  letter-spacing: -1px;
  color: var(--p-pms-strong);
}

.hero-unit {
  font-size: 28px;
  font-weight: 600;
}

.hero-delta,
.tile-delta {
  font-size: 12px;
  white-space: nowrap;
  color: var(--p-pms-muted);
}

.hero-delta {
  font-size: 13px;
}

.hero-delta b,
.tile-delta b {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.fact-list {
  display: grid;
  grid-template-columns: 1fr auto;
  row-gap: 8px;
  margin: auto 0 0;
  padding-top: 14px;
  border-top: 1px solid var(--p-pms-line-section);
  font-size: 13px;
}

.fact-list dt {
  color: var(--p-pms-text);
}

.fact-list dd {
  margin: 0;
  text-align: right;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.fact-list.is-source {
  margin-top: 16px;
  padding-top: 12px;
}

.panel-head {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin-bottom: 12px;
}

.panel-title {
  margin: 0;
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.panel-note {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.stats-tile {
  display: flex;
  align-items: flex-end;
  justify-content: space-between;
  gap: 8px;
  padding: 14px 16px;
}

.tile-value {
  margin-top: 4px;
  font-size: 22px;
  font-weight: 700;
  line-height: 30px;
  white-space: nowrap;
  color: var(--p-pms-strong);
}

.legend {
  display: flex;
  gap: 14px;
  margin-left: auto;
}

.legend-item {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 12px;
  white-space: nowrap;
  color: var(--p-pms-text);
}

.legend-item i {
  width: 10px;
  height: 10px;
  border-radius: 2px;
}

.source-hero {
  display: flex;
  align-items: baseline;
  gap: 8px;
  font-size: 30px;
  font-weight: 700;
  line-height: 36px;
  color: var(--p-pms-strong);
}

.source-hero-label {
  font-size: 13px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.source-bar {
  display: flex;
  gap: 2px;
  height: 20px;
  margin-top: 10px;
  overflow: hidden;
  border-radius: 4px;
  background: var(--p-pms-line-row);
}

.source-legend {
  display: flex;
  justify-content: space-between;
  margin-top: 8px;
}
</style>
