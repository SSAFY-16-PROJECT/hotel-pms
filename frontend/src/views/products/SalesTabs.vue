<!-- SAL-01·SAL-02 화면 탭 -->
<script setup>
import { useRoute } from 'vue-router'

const TABS = [
  { label: '요금·재고', to: '/inventory' },
  { label: '객실 타입·요금제', to: '/products' },
]

const route = useRoute()
</script>

<template>
  <nav class="sales-tabs">
    <RouterLink
      v-for="tab in TABS"
      :key="tab.to"
      :to="tab.to"
      :class="['sales-tab', { 'is-active': route.path === tab.to }]"
    >
      {{ tab.label }}
    </RouterLink>
  </nav>
</template>

<style scoped>
.sales-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 16px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.sales-tab {
  padding: 8px 12px;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
  font-size: 14px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.sales-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}
</style>
