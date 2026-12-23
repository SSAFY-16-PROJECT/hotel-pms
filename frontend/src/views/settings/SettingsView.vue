<script setup>
import { useRoute } from 'vue-router'

const TABS = [
  { label: '호텔', to: '/settings/hotel' },
  { label: '계정', to: '/settings/users' },
  { label: '감사 로그', to: '/settings/audit' },
]

const route = useRoute()
</script>

<template>
  <header class="settings-header">
    <h1 class="settings-title">설정</h1>
  </header>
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
.settings-header {
  display: flex;
  align-items: center;
  min-height: 36px;
}

.settings-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.settings-tabs {
  display: flex;
  gap: 4px;
  margin: 14px 0 20px;
  border-bottom: 1px solid var(--p-pms-line-head);
}

.settings-tab {
  height: 36px;
  padding: 0 14px;
  margin-bottom: -1px;
  border-bottom: 2px solid transparent;
  font-size: 14px;
  line-height: 36px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.settings-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}
</style>
