<script setup>
import Message from 'primevue/message'

defineProps({
  label: { type: String, required: true },
  forId: { type: String, default: null },
  required: { type: Boolean, default: false },
  help: { type: String, default: '' },
  error: { type: String, default: '' },
})
</script>

<template>
  <div class="form-field">
    <label :for="forId" class="form-field-label">
      {{ label }}<span v-if="required" class="form-field-required">*</span>
    </label>
    <slot />
    <Message v-if="error" severity="error" size="small" variant="simple">{{ error }}</Message>
    <small v-else-if="help" class="form-field-help">{{ help }}</small>
  </div>
</template>

<style scoped>
.form-field {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.form-field-label {
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.form-field-required {
  margin-left: 2px;
  color: var(--p-pms-danger);
}

.form-field-help {
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
