<!-- RSV-01·GST-01 화면 탭 -->
<script setup>
import { useRoute } from 'vue-router'

const TABS = [
  { label: '예약', to: '/reservations' },
  { label: '게스트', to: '/guests' },
]

const route = useRoute()
</script>

<template>
  <nav class="reservation-tabs">
    <RouterLink
      v-for="tab in TABS"
      :key="tab.to"
      :to="tab.to"
      :class="['reservation-tab', { 'is-active': route.path === tab.to }]"
    >
      {{ tab.label }}
    </RouterLink>
  </nav>
</template>

<style scoped>
.reservation-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.reservation-tab {
  padding: 8px 12px;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
  font-size: 14px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.reservation-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}
</style>
