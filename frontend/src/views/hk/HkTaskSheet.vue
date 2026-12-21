<!-- HKM-P01 작업 더보기 -->
<script setup>
import Button from 'primevue/button'
import Drawer from 'primevue/drawer'
import { findStatus } from '@/common/status'

const visible = defineModel('visible', { type: Boolean, default: false })

defineProps({
  task: { type: Object, default: null },
})

// skip: { task, reason }, report: task
const emit = defineEmits(['skip', 'report'])

function choose(event, payload) {
  visible.value = false
  emit(event, payload)
}
</script>

<template>
  <Drawer
    v-model:visible="visible"
    position="bottom"
    :show-close-icon="false"
    :style="{ height: 'auto' }"
  >
    <template #header>
      <span v-if="task" class="sheet-title">
        {{ task.roomNo }} {{ task.roomTypeCode }} ·
        {{ findStatus('housekeepingTaskType', task.taskType).label }}
      </span>
    </template>
    <div v-if="task" class="sheet-actions">
      <Button
        label="건너뛰기 · 방해 금지(DND)"
        severity="secondary"
        fluid
        :disabled="task.status === 'DONE' || task.status === 'SKIPPED'"
        @click="choose('skip', { task, reason: 'DND' })"
      />
      <Button
        label="건너뛰기 · 정비 거절"
        severity="secondary"
        fluid
        :disabled="task.status === 'DONE' || task.status === 'SKIPPED'"
        @click="choose('skip', { task, reason: 'REFUSED' })"
      />
      <Button label="고장 알리기" severity="secondary" fluid @click="choose('report', task)" />
      <Button label="닫기" text fluid @click="visible = false" />
    </div>
  </Drawer>
</template>

<style scoped>
.sheet-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.sheet-actions {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.sheet-actions :deep(.p-button) {
  min-height: 48px;
}
</style>
