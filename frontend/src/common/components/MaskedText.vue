<script setup>
import Button from 'primevue/button'
import { EMPTY } from '../format'

const props = defineProps({
  masked: { type: String, default: null },
  full: { type: String, default: null },
  loading: { type: Boolean, default: false },
  revealable: { type: Boolean, default: true },
})

const emit = defineEmits(['reveal'])
</script>

<template>
  <span class="masked-text">
    <span class="tabular-nums">{{ props.full ?? props.masked ?? EMPTY }}</span>
    <Button
      v-if="revealable && masked && full === null"
      label="전체 보기"
      text
      size="small"
      :loading="loading"
      class="masked-text-reveal"
      @click="emit('reveal')"
    />
  </span>
</template>

<style scoped>
.masked-text {
  display: inline-flex;
  align-items: center;
  gap: 4px;
}

.masked-text-reveal {
  padding: 0 4px;
  font-size: 12px;
}
</style>
