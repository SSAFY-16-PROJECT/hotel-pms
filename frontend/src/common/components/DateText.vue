<script setup>
import { formatDate } from '../format'

defineProps({
  value: { type: String, default: null },
})
</script>

<template>
  <span class="tabular-nums">{{ formatDate(value) }}</span>
</template>
