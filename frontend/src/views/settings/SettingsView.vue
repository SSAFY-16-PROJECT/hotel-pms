<script setup>
import { useRoute } from 'vue-router'
import PageHeader from '@/common/components/PageHeader.vue'

const TABS = [
  { label: '호텔', to: '/settings/hotel' },
  { label: '계정', to: '/settings/users' },
]

const route = useRoute()
</script>

<template>
  <PageHeader title="설정" />
  <nav class="settings-tabs">
    <RouterLink
      v-for="tab in TABS"
      :key="tab.to"
      :to="tab.to"
      :class="['settings-tab', { 'is-active': route.path === tab.to }]"
    >
      {{ tab.label }}
    </RouterLink>
  </nav>
  <RouterView />
</template>

<style scoped>
.settings-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 20px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.settings-tab {
  padding: 8px 12px;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
  font-size: 14px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.settings-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}
</style>
