<script setup>
import { computed } from 'vue'
import { formatPercent, formatShortDate } from '@/common/format'
import { SERIES_COLOR, isWeekend, smoothPath, weekdayOf } from './statsData'

const props = defineProps({
  days: { type: Array, required: true },
  average: { type: Number, default: null },
})

const WIDTH = 860
const HEIGHT = 268
const LEFT = 34
const RIGHT = 20
const TOP = 26
const BOTTOM = 40
const GRID = [0, 25, 50, 75, 100]

const step = computed(() => (WIDTH - LEFT - RIGHT - 48) / Math.max(props.days.length - 1, 1))

function xOf(index) {
  return LEFT + 24 + step.value * index
}

function yOf(value) {
  return TOP + (HEIGHT - TOP - BOTTOM) * (1 - value / 100)
}

const points = computed(() =>
  props.days
    .map((day, index) => ({ ...day, index, x: xOf(index), y: yOf(day.occupancy ?? 0) }))
    .filter((day) => day.occupancy !== null),
)
const line = computed(() => smoothPath(points.value.map((point) => [point.x, point.y])))
const area = computed(() => {
  if (points.value.length < 2) {
    return ''
  }
  const base = HEIGHT - BOTTOM
  return `${line.value} L${points.value.at(-1).x.toFixed(1)},${base} L${points.value[0].x.toFixed(1)},${base} Z`
})
const peak = computed(() =>
  points.value.reduce(
    (best, point) => (!best || point.occupancy > best.occupancy ? point : best),
    null,
  ),
)
const last = computed(() => points.value.at(-1) ?? null)
const dense = computed(() => props.days.length > 14)
</script>

<template>
  <svg
    :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
    width="100%"
    role="img"
    aria-label="일별 점유율"
    class="chart"
  >
    <defs>
      <linearGradient id="stats-occupancy-fill" x1="0" y1="0" x2="0" y2="1">
        <stop offset="0" :stop-color="SERIES_COLOR" stop-opacity="0.3" />
        <stop offset="1" :stop-color="SERIES_COLOR" stop-opacity="0.02" />
      </linearGradient>
    </defs>
    <template v-for="(day, index) in days" :key="`band-${day.date}`">
      <rect
        v-if="isWeekend(day.date)"
        :x="xOf(index) - step / 2"
        :y="TOP - 10"
        :width="step"
        :height="HEIGHT - TOP - BOTTOM + 10"
        class="weekend"
      />
    </template>
    <g v-for="value in GRID" :key="value">
      <line :x1="LEFT" :x2="WIDTH - RIGHT" :y1="yOf(value)" :y2="yOf(value)" class="grid" />
      <text :x="LEFT - 6" :y="yOf(value) + 4" text-anchor="end" class="axis">{{ value }}</text>
    </g>
    <path v-if="area" :d="area" fill="url(#stats-occupancy-fill)" />
    <path :d="line" fill="none" :stroke="SERIES_COLOR" stroke-width="2.5" stroke-linecap="round" />
    <template v-if="average !== null">
      <line :x1="LEFT" :x2="WIDTH - RIGHT" :y1="yOf(average)" :y2="yOf(average)" class="average" />
      <text :x="LEFT + 4" :y="yOf(average) - 6" class="axis">
        평균 {{ formatPercent(average) }}
      </text>
    </template>
    <g v-for="(day, index) in days" :key="day.date">
      <text :x="xOf(index)" :y="HEIGHT - 20" text-anchor="middle" class="axis">
        {{ day.date.slice(8) }}
      </text>
      <text
        :x="xOf(index)"
        :y="HEIGHT - 6"
        text-anchor="middle"
        :class="['axis', { 'is-weekend': isWeekend(day.date) }]"
      >
        {{ weekdayOf(day.date) }}
      </text>
    </g>
    <circle
      v-for="point in points"
      :key="`dot-${point.date}`"
      :cx="point.x"
      :cy="point.y"
      :r="point === peak || point === last ? 5 : dense ? 2.5 : 3"
      :fill="point === peak || point === last ? SERIES_COLOR : '#fff'"
      :stroke="point === peak || point === last ? '#fff' : SERIES_COLOR"
      stroke-width="2"
    >
      <title>
        {{ formatShortDate(point.date) }} ({{ weekdayOf(point.date) }})
        {{ formatPercent(point.occupancy) }}, {{ point.sold }} / {{ point.rooms }}실
      </title>
    </circle>
    <text v-if="peak" :x="peak.x" :y="peak.y - 12" text-anchor="middle" class="mark">
      최고 {{ formatPercent(peak.occupancy) }}
    </text>
    <text
      v-if="last && last !== peak && last.x - peak.x > 70"
      :x="last.x"
      :y="last.y - 12"
      text-anchor="middle"
      class="mark"
    >
      {{ formatPercent(last.occupancy) }}
    </text>
  </svg>
</template>

<style scoped>
.chart {
  display: block;
  font-variant-numeric: tabular-nums;
}

.weekend {
  fill: var(--p-pms-line-row);
}

.grid {
  stroke: var(--p-pms-line-section);
}

.average {
  stroke: var(--p-pms-muted);
  stroke-dasharray: 4 4;
}

.axis {
  font-size: 11px;
  fill: var(--p-pms-muted);
}

.axis.is-weekend {
  font-weight: 600;
  fill: var(--p-pms-strong);
}

.mark {
  font-size: 13px;
  font-weight: 700;
  fill: var(--p-pms-strong);
}
</style>
