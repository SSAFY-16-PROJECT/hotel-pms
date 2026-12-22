<script setup>
import { computed } from 'vue'
import { formatShortDate } from '@/common/format'
import { SOURCES, isWeekend, weekdayOf } from './statsData'

const props = defineProps({
  dates: { type: Array, required: true },
  arrivals: { type: Array, required: true },
})

const WIDTH = 470
const HEIGHT = 214
const LEFT = 30
const RIGHT = 6
const TOP = 16
const BOTTOM = 26
const BASE = HEIGHT - BOTTOM

const totals = computed(() =>
  props.arrivals.map((day) => SOURCES.reduce((sum, source) => sum + day[source.code], 0)),
)
const ceiling = computed(() => {
  const step = Math.max(1, Math.ceil(Math.max(...totals.value, 1) / 4))
  return step * 4
})
const ticks = computed(() => [0, 1, 2, 3, 4].map((index) => (ceiling.value / 4) * index))
const slot = computed(() => (WIDTH - LEFT - RIGHT) / props.dates.length)
const labelEvery = computed(() => (props.dates.length > 14 ? 2 : 1))
const peakIndex = computed(() => totals.value.indexOf(Math.max(...totals.value)))

function yOf(value) {
  return TOP + (BASE - TOP) * (1 - value / ceiling.value)
}

const bars = computed(() =>
  props.dates.map((date, index) => {
    const x = LEFT + slot.value * index + slot.value * 0.2
    const width = slot.value * 0.6
    let stacked = 0
    const segments = SOURCES.filter((source) => props.arrivals[index][source.code] > 0).map(
      (source) => {
        const count = props.arrivals[index][source.code]
        const bottom = yOf(stacked)
        stacked += count
        return { ...source, count, y: yOf(stacked), height: Math.max(bottom - yOf(stacked) - 1, 1) }
      },
    )
    return { date, x, width, segments, total: totals.value[index] }
  }),
)
</script>

<template>
  <svg
    :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
    width="100%"
    role="img"
    aria-label="일별 도착 예약"
    class="chart"
  >
    <g v-for="tick in ticks" :key="tick">
      <line :x1="LEFT" :x2="WIDTH - RIGHT" :y1="yOf(tick)" :y2="yOf(tick)" class="grid" />
      <text :x="LEFT - 6" :y="yOf(tick) + 4" text-anchor="end" class="axis">{{ tick }}</text>
    </g>
    <g v-for="(bar, index) in bars" :key="bar.date">
      <rect
        v-for="segment in bar.segments"
        :key="segment.code"
        :x="bar.x"
        :y="segment.y"
        :width="bar.width"
        :height="segment.height"
        :fill="segment.color"
        rx="2"
      >
        <title>
          {{ formatShortDate(bar.date) }} ({{ weekdayOf(bar.date) }}) {{ segment.label }}
          {{ segment.count }}건
        </title>
      </rect>
      <text
        v-if="index % labelEvery === 0"
        :x="bar.x + bar.width / 2"
        :y="HEIGHT - 8"
        text-anchor="middle"
        :class="['axis', { 'is-weekend': isWeekend(bar.date) }]"
      >
        {{ bar.date.slice(8) }}
      </text>
      <text
        v-if="index === peakIndex && bar.total > 0"
        :x="bar.x + bar.width / 2"
        :y="yOf(bar.total) - 5"
        text-anchor="middle"
        class="mark"
      >
        {{ bar.total }}
      </text>
    </g>
  </svg>
</template>

<style scoped>
.chart {
  display: block;
  font-variant-numeric: tabular-nums;
}

.grid {
  stroke: var(--p-pms-line-section);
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
  font-size: 12px;
  font-weight: 700;
  fill: var(--p-pms-strong);
}
</style>
