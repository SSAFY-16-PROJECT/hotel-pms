<script setup>
import { EMPTY, formatShortDate } from '@/common/format'
import { isWeekend, weekdayOf } from './statsData'

defineProps({
  dates: { type: Array, required: true },
  types: { type: Array, required: true },
})

const LIGHT = [225, 236, 247]
const DARK = [16, 54, 99]
const STEPS = [0, 0.25, 0.5, 0.75, 1]

function colorAt(ratio) {
  const channels = LIGHT.map((channel, index) =>
    Math.round(channel + (DARK[index] - channel) * ratio),
  )
  return `rgb(${channels.join(', ')})`
}

function cellStyle(value) {
  if (value === null) {
    return {}
  }
  const ratio = Math.min(Math.max(value / 100, 0), 1)
  return { background: colorAt(ratio), color: ratio >= 0.5 ? '#fff' : 'var(--p-pms-strong)' }
}
</script>

<template>
  <div class="heatmap" :style="{ '--stats-days': dates.length }">
    <template v-for="type in types" :key="type.code">
      <b class="heatmap-type">{{ type.code }}</b>
      <div
        v-for="(value, index) in type.values"
        :key="dates[index]"
        v-tooltip.top="
          `${type.code} ${formatShortDate(dates[index])} (${weekdayOf(dates[index])}) ${value === null ? EMPTY : `${Math.round(value)}%`}`
        "
        class="heatmap-cell"
        :style="cellStyle(value)"
      >
        {{ value === null ? EMPTY : dates.length > 14 ? '' : Math.round(value) }}
      </div>
    </template>
    <span />
    <span
      v-for="(date, index) in dates"
      :key="date"
      :class="['heatmap-date', { 'is-weekend': isWeekend(date) }]"
    >
      {{ dates.length > 14 && index % 2 === 1 ? '' : date.slice(8) }}
    </span>
  </div>
  <div class="heatmap-scale">
    <span>0%</span>
    <span class="heatmap-steps">
      <i v-for="step in STEPS" :key="step" :style="{ background: colorAt(step) }" />
    </span>
    <span>100%</span>
  </div>
</template>

<style scoped>
.heatmap {
  display: grid;
  grid-template-columns: 34px repeat(var(--stats-days), minmax(0, 1fr));
  gap: 2px;
  align-items: center;
  font-size: 11px;
  font-variant-numeric: tabular-nums;
}

.heatmap-type {
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.heatmap-cell {
  display: flex;
  align-items: center;
  justify-content: center;
  height: 38px;
  border-radius: 3px;
  background: var(--p-pms-subtle);
  font-weight: 500;
  color: var(--p-pms-muted);
}

.heatmap-date {
  padding-top: 4px;
  text-align: center;
  color: var(--p-pms-muted);
}

.heatmap-date.is-weekend {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.heatmap-scale {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-top: 10px;
  font-size: 11px;
  color: var(--p-pms-muted);
}

.heatmap-steps {
  display: flex;
  gap: 1px;
}

.heatmap-steps i {
  width: 24px;
  height: 8px;
}
</style>
