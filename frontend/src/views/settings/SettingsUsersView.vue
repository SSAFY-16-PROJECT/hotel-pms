<!-- SET-02 설정 — 계정 -->
<script setup>
import { onMounted, ref } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import { fetchUsers } from '@/api/settings'
import { ROLE_LABEL } from '@/stores/auth'

const users = ref([])
const loading = ref(true)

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
  <DataTable :value="users" :loading="loading" data-key="id" size="small" class="users-table">
    <Column field="loginId" header="아이디" />
    <Column field="name" header="이름" />
    <Column header="역할">
      <template #body="{ data }">{{ ROLE_LABEL[data.role] }}</template>
    </Column>
    <Column header="사용">
      <template #body="{ data }">
        <span :class="{ 'users-muted': data.role === 'SYSTEM' || !data.active }">
          {{ usage(data) }}
        </span>
      </template>
    </Column>
  </DataTable>
</template>

<style scoped>
.users-table {
  max-width: 720px;
}

.users-muted {
  color: var(--p-pms-muted);
}
</style>
