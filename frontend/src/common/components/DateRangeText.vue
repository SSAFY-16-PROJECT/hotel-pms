<script setup>
import { formatDateRange } from '../format'

defineProps({
  from: { type: String, default: null },
  to: { type: String, default: null },
})
</script>

<template>
  <span class="tabular-nums">{{ formatDateRange(from, to) }}</span>
</template>
