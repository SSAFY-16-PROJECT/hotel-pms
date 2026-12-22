<!-- SET-02 설정 — 계정 -->
<script setup>
import { computed, onMounted, ref } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import { fetchUsers } from '@/api/settings'
import { ROLE_LABEL } from '@/stores/auth'

const users = ref([])
const loading = ref(true)
const activeCount = computed(
  () => users.value.filter((user) => user.role !== 'SYSTEM' && user.active).length,
)

function usage(user) {
  if (user.role === 'SYSTEM') {
    return '로그인 불가'
  }
  return user.active ? '사용' : '사용 안 함'
}

onMounted(async () => {
  try {
    users.value = await fetchUsers()
  } finally {
    loading.value = false
  }
})
</script>

<template>
  <p class="users-summary tabular-nums">
    계정 <b>{{ users.length }}</b> <span class="users-dot">·</span> 사용 <b>{{ activeCount }}</b>
  </p>
  <DataTable :value="users" :loading="loading" data-key="id" size="small" class="users-table">
    <Column field="loginId" header="아이디" class="col-id" />
    <Column header="이름">
      <template #body="{ data }"><span class="users-name">{{ data.name }}</span></template>
    </Column>
    <Column header="역할" class="col-role">
      <template #body="{ data }">{{ ROLE_LABEL[data.role] }}</template>
    </Column>
    <Column header="사용" class="col-usage">
      <template #body="{ data }">
        <span :class="{ 'users-muted': data.role === 'SYSTEM' || !data.active }">
          {{ usage(data) }}
        </span>
      </template>
    </Column>
  </DataTable>
</template>

<style scoped>
.users-summary {
  margin: 0 0 10px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.users-summary b {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.users-dot {
  margin: 0 4px;
}

.users-table {
  max-width: 760px;
}

.users-table :deep(table) {
  table-layout: fixed;
}

.users-table :deep(tbody tr) {
  height: 44px;
}

.users-table :deep(.col-id) {
  width: 160px;
}

.users-table :deep(td.col-id) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.users-table :deep(.col-role) {
  width: 160px;
}

.users-table :deep(.col-usage) {
  width: 120px;
}

.users-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.users-muted {
  color: var(--p-pms-muted);
}
</style>
