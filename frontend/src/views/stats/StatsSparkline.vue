<script setup>
import { computed } from 'vue'
import { SERIES_COLOR, smoothPath } from './statsData'

const props = defineProps({
  values: { type: Array, required: true },
})

const WIDTH = 132
const HEIGHT = 40

const points = computed(() => {
  const values = props.values.map((value) => value ?? 0)
  const low = Math.min(...values)
  const span = Math.max(...values) - low || 1
  const step = (WIDTH - 8) / Math.max(values.length - 1, 1)
  return values.map((value, index) => [
    4 + step * index,
    5 + (HEIGHT - 10) * (1 - (value - low) / span),
  ])
})
const line = computed(() => smoothPath(points.value))
const area = computed(
  () =>
    `${line.value} L${points.value.at(-1)[0].toFixed(1)},${HEIGHT} L${points.value[0][0].toFixed(1)},${HEIGHT} Z`,
)
</script>

<template>
  <svg
    v-if="values.length > 1"
    :viewBox="`0 0 ${WIDTH} ${HEIGHT}`"
    :width="WIDTH"
    :height="HEIGHT"
    aria-hidden="true"
  >
    <path :d="area" :fill="SERIES_COLOR" fill-opacity="0.12" />
    <path :d="line" fill="none" :stroke="SERIES_COLOR" stroke-width="2" stroke-linecap="round" />
    <circle
      :cx="points.at(-1)[0]"
      :cy="points.at(-1)[1]"
      r="3.5"
      :fill="SERIES_COLOR"
      stroke="#fff"
      stroke-width="1.5"
    />
  </svg>
</template>
