<!-- AI-01 처리 완료 탭: 결과·처리자·시각을 읽기 전용으로 -->
<script setup>
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatDateTime } from '@/common/format'
import { KIND_LABEL, targetText } from './proposalFormat'

defineProps({
  result: { type: Object, required: true },
  pageSize: { type: Number, required: true },
  page: { type: Number, required: true },
  loading: { type: Boolean, default: false },
})

const emit = defineEmits(['page'])
</script>

<template>
  <DataTable
    :value="result.content"
    :loading="loading"
    data-key="id"
    size="small"
    lazy
    :paginator="result.totalElements > pageSize"
    :rows="pageSize"
    :first="page * pageSize"
    :total-records="result.totalElements"
    class="proposal-done-table"
    @page="emit('page', $event.page)"
  >
    <Column header="번호" class="col-number">
      <template #body="{ data }"><span class="tabular-nums">#{{ data.id }}</span></template>
    </Column>
    <Column header="종류">
      <template #body="{ data }">{{ KIND_LABEL[data.kind] }}</template>
    </Column>
    <Column header="대상">
      <template #body="{ data }"><span class="tabular-nums">{{ targetText(data) }}</span></template>
    </Column>
    <Column header="결과">
      <template #body="{ data }">
        <div>{{ data.applyResult ?? EMPTY }}</div>
        <div v-if="data.modified" class="cell-sub">수정 승인</div>
      </template>
    </Column>
    <Column header="처리자">
      <template #body="{ data }">{{ data.reviewedByName ?? EMPTY }}</template>
    </Column>
    <Column header="처리 시각">
      <template #body="{ data }">
        <span class="tabular-nums">{{ formatDateTime(data.reviewedAt ?? data.createdAt) }}</span>
      </template>
    </Column>
    <Column header="상태">
      <template #body="{ data }"><StatusBadge type="aiProposal" :code="data.status" /></template>
    </Column>
  </DataTable>
</template>

<style scoped>
.proposal-done-table :deep(.col-number) {
  width: 72px;
}

.cell-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
