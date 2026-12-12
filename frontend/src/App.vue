<script setup>
import Toast from 'primevue/toast'
</script>

<template>
  <Toast position="top-right" />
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
