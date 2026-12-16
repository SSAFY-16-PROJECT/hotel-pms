<script setup>
defineProps({
  text: { type: String, required: true },
})
</script>

<template>
  <div class="empty-state">
    <p class="empty-state-text">{{ text }}</p>
    <slot />
  </div>
</template>

<style scoped>
.empty-state {
  display: flex;
  flex-direction: column;
  align-items: center;
  gap: 12px;
  padding: 40px 16px;
}

.empty-state-text {
  margin: 0;
  font-size: 14px;
  color: var(--p-pms-muted);
}
</style>
