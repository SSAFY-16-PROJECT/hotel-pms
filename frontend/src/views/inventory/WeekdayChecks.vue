<script setup>
import Checkbox from 'primevue/checkbox'

const model = defineModel({ type: Array, required: true })

defineProps({
  options: { type: Array, required: true },
  invalid: { type: Boolean, default: false },
})
</script>

<template>
  <div class="weekday-checks">
    <label v-for="weekday in options" :key="weekday.code" class="weekday-check">
      <Checkbox v-model="model" :value="weekday.code" :invalid="invalid" />
      <span>{{ weekday.label }}</span>
    </label>
  </div>
</template>

<style scoped>
.weekday-checks {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
}

.weekday-check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--p-pms-text);
}
</style>
