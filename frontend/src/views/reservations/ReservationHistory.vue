<!-- RSV-03 변경 이력 탭 -->
<script setup>
import { onMounted, ref } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import EmptyState from '@/common/components/EmptyState.vue'
import { EMPTY, formatDateTime } from '@/common/format'
import { fetchReservationHistory } from '@/api/reservations'
import { fetchRoomTypes } from '@/api/roomTypes'
import { actionText, changeLines } from './reservationLabels'

const props = defineProps({
  reservationId: { type: Number, required: true },
})

const items = ref([])
const typeCodes = ref({})
const loading = ref(true)

async function load() {
  loading.value = true
  try {
    const [history, types] = await Promise.all([
      fetchReservationHistory(props.reservationId),
      fetchRoomTypes(),
    ])
    items.value = history
    typeCodes.value = Object.fromEntries(types.map((type) => [type.id, type.code]))
  } finally {
    loading.value = false
  }
}

defineExpose({ load })

onMounted(load)
</script>

<template>
  <RouterLink
    :to="{ path: '/settings/audit', query: { type: 'RESERVATION', targetId: reservationId } }"
    class="history-audit"
  >
    감사 로그 보기
  </RouterLink>
  <DataTable :value="items" :loading="loading" data-key="id" size="small">
    <template #empty><EmptyState v-if="!loading" text="변경 이력이 없습니다" /></template>
    <Column header="시각">
      <template #body="{ data }">
        <span class="tabular-nums">{{ formatDateTime(data.createdAt) }}</span>
      </template>
    </Column>
    <Column header="작업자">
      <template #body="{ data }">{{ data.actorName ?? EMPTY }}</template>
    </Column>
    <Column header="작업">
      <template #body="{ data }">{{ actionText(data) }}</template>
    </Column>
    <Column header="변경 전 → 후">
      <template #body="{ data }">
        <div v-for="line in changeLines(data, typeCodes)" :key="line" class="history-line">
          {{ line }}
        </div>
      </template>
    </Column>
    <Column header="사유">
      <template #body="{ data }">{{ data.reason ?? EMPTY }}</template>
    </Column>
  </DataTable>
</template>

<style scoped>
.history-audit {
  display: block;
  width: fit-content;
  margin: 0 0 8px auto;
  font-size: 13px;
  color: var(--p-primary-color);
}

.history-line {
  font-size: 13px;
}
</style>
