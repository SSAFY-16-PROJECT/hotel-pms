<script setup>
import ConfirmDialog from 'primevue/confirmdialog'
import Toast from 'primevue/toast'
</script>

<template>
  <Toast position="top-right" :breakpoints="{ '480px': { width: 'calc(100vw - 24px)' } }" />
  <ConfirmDialog
    :draggable="false"
    :style="{ width: '440px' }"
    :breakpoints="{ '480px': 'calc(100vw - 24px)' }"
  />
  <RouterView />
</template>

<style>
html,
body {
  margin: 0;
}

body {
  font-family: Pretendard, 'Apple SD Gothic Neo', 'Malgun Gothic', system-ui, sans-serif;
  font-size: 14px;
  color: var(--p-pms-text);
  background: var(--p-surface-0);
  word-break: keep-all;
}

.tabular-nums {
  font-variant-numeric: tabular-nums;
}
</style>
