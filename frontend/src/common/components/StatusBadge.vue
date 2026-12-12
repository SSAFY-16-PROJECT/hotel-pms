<script setup>
import { computed } from 'vue'
import Tag from 'primevue/tag'
import { findStatus } from '../status'

const props = defineProps({
  type: { type: String, required: true },
  code: { type: String, default: null },
})

const status = computed(() => findStatus(props.type, props.code))
</script>

<template>
  <Tag v-if="status.severity === 'danger'" :value="status.label" class="status-solid" />
  <span v-else :class="['status-text', `is-${status.severity}`]">{{ status.label }}</span>
</template>

<style scoped>
.status-solid {
  background: var(--p-pms-danger);
  color: var(--p-surface-0);
  border-radius: 3px;
  font-size: 11px;
  font-weight: 600;
  padding: 0 6px;
}

.status-text {
  font-size: 13px;
  color: var(--p-pms-text);
}

.is-warn {
  color: var(--p-pms-warn);
  font-weight: 500;
}

.is-secondary {
  color: var(--p-pms-muted);
}
</style>
