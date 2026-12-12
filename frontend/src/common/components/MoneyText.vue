<script setup>
import { formatMoney } from '../format'

defineProps({
  value: { type: Number, default: null },
})
</script>

<template>
  <span class="tabular-nums">{{ formatMoney(value) }}</span>
</template>
