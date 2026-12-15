<script setup>
import { useRoute } from 'vue-router'

const TABS = [
  { label: '객실 상태', to: '/rooms/status' },
  { label: '청소 배정', to: '/housekeeping/tasks' },
  { label: '호실 관리', to: '/rooms' },
]

const route = useRoute()
</script>

<template>
  <nav class="room-tabs">
    <RouterLink
      v-for="tab in TABS"
      :key="tab.to"
      :to="tab.to"
      :class="['room-tab', { 'is-active': route.path === tab.to }]"
    >
      {{ tab.label }}
    </RouterLink>
  </nav>
</template>

<style scoped>
.room-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.room-tab {
  padding: 8px 12px;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
  font-size: 14px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.room-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}
</style>
