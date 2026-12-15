<script setup>
import { useId } from 'vue'
import Button from 'primevue/button'
import Dialog from 'primevue/dialog'

const visible = defineModel('visible', { type: Boolean, default: false })

defineProps({
  title: { type: String, required: true },
  subtitle: { type: String, default: '' },
  submitLabel: { type: String, default: '저장' },
  saving: { type: Boolean, default: false },
  submitDisabled: { type: Boolean, default: false },
})

const emit = defineEmits(['submit'])

const formId = useId()
</script>

<template>
  <Dialog
    v-model:visible="visible"
    modal
    :draggable="false"
    :closable="!saving"
    :close-on-escape="!saving"
    :style="{ width: '560px' }"
  >
    <template #header>
      <div class="form-dialog-header">
        <h2 class="form-dialog-title">{{ title }}</h2>
        <span v-if="subtitle" class="form-dialog-subtitle">{{ subtitle }}</span>
      </div>
    </template>
    <form :id="formId" class="form-dialog-body" novalidate @submit.prevent="emit('submit')">
      <slot />
    </form>
    <template #footer>
      <Button type="button" label="취소" text :disabled="saving" @click="visible = false" />
      <Button
        type="submit"
        :form="formId"
        :label="submitLabel"
        :loading="saving"
        :disabled="submitDisabled"
      />
    </template>
  </Dialog>
</template>

<style scoped>
.form-dialog-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.form-dialog-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.form-dialog-subtitle {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.form-dialog-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}
</style>
