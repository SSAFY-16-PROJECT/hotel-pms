<!-- AI-01 종류 탭 표: 같은 틀(선택 + 이유), 열만 종류마다 다름(D-43) -->
<script setup>
import { computed } from 'vue'
import Checkbox from 'primevue/checkbox'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatTime } from '@/common/format'
import { alternativesText, periodText, roomText } from './proposalFormat'

const props = defineProps({
  kind: { type: String, required: true },
  rows: { type: Array, required: true },
  loading: { type: Boolean, default: false },
  activeId: { type: Number, default: null },
})

// 선택한 제안 id. PROPOSED 행만 고를 수 있음(7)
const selected = defineModel('selected', { type: Array, default: () => [] })
const emit = defineEmits(['open'])

const selectableIds = computed(() => props.rows.filter((row) => row.selectable).map((row) => row.id))
const allSelected = computed(
  () => selectableIds.value.length > 0 && selectableIds.value.every((id) => selected.value.includes(id)),
)

function toggleAll(checked) {
  selected.value = checked ? [...selectableIds.value] : []
}

function toggle(id, checked) {
  selected.value = checked ? [...selected.value, id] : selected.value.filter((value) => value !== id)
}

function rowClass(row) {
  return [row.id === props.activeId ? 'is-active' : '', row.selectable ? '' : 'is-failed']
}
</script>

<template>
  <DataTable
    :value="rows"
    :loading="loading"
    data-key="id"
    size="small"
    row-hover
    :row-class="rowClass"
    class="proposal-table"
    @row-click="emit('open', $event.data)"
  >
    <Column class="col-check">
      <template #header>
        <Checkbox
          :model-value="allSelected"
          binary
          :disabled="selectableIds.length === 0"
          aria-label="전체 선택"
          @update:model-value="toggleAll"
        />
      </template>
      <template #body="{ data }">
        <Checkbox
          v-if="data.selectable"
          :model-value="selected.includes(data.id)"
          binary
          :aria-label="`제안 ${data.id} 선택`"
          @click.stop
          @update:model-value="toggle(data.id, $event)"
        />
      </template>
    </Column>

    <template v-if="kind === 'ROOM_ASSIGN'">
      <Column header="예약" class="col-guest">
        <template #body="{ data }">
          <div class="cell-main">{{ data.detail.guestName ?? EMPTY }}</div>
          <div class="cell-sub tabular-nums">
            {{ data.detail.roomTypeCode }} · {{ data.detail.eta ? formatTime(data.detail.arrivalAt) : '도착 시각 미정' }}
          </div>
        </template>
      </Column>
      <Column header="요청" class="col-request">
        <template #body="{ data }">
          <span :class="['cell-request', { 'is-empty': !data.detail.specialRequest }]">
            {{ data.detail.specialRequest ?? '요청 없음' }}
          </span>
        </template>
      </Column>
      <Column header="제안 호실" class="col-room">
        <template #body="{ data }">
          <div class="cell-main tabular-nums">
            {{ roomText(data.detail.approvedRoomNo ?? data.detail.roomNo) }}
            <span v-if="data.modified" class="cell-modified">수정함</span>
          </div>
          <div class="cell-sub tabular-nums">{{ alternativesText(data.detail) }}</div>
        </template>
      </Column>
      <Column header="확인" class="col-check-result">
        <template #body="{ data }">
          <StatusBadge type="proposalCheck" :code="data.detail.check" />
        </template>
      </Column>
    </template>

    <template v-else-if="kind === 'HK_ASSIGN'">
      <Column header="호실" class="col-room">
        <template #body="{ data }">
          <span class="cell-main tabular-nums">{{ roomText(data.detail.roomNo) }}</span>
        </template>
      </Column>
      <Column header="작업 종류" class="col-room">
        <template #body="{ data }">
          <StatusBadge type="housekeepingTaskType" :code="data.detail.taskType" />
        </template>
      </Column>
      <Column header="제안 담당자" class="col-guest">
        <template #body="{ data }">
          {{ data.detail.approvedAssigneeName ?? data.detail.assigneeName ?? EMPTY }}
          <span v-if="data.modified" class="cell-modified">수정함</span>
        </template>
      </Column>
      <Column header="순서" class="col-number">
        <template #body="{ data }">{{ data.detail.seq ?? EMPTY }}</template>
      </Column>
    </template>

    <template v-else-if="kind === 'OUT_OF_ORDER'">
      <Column header="호실" class="col-room">
        <template #body="{ data }">
          <span class="cell-main tabular-nums">{{ roomText(data.detail.roomNo) }}</span>
        </template>
      </Column>
      <Column header="기간" class="col-guest">
        <template #body="{ data }">
          <span class="tabular-nums">{{ periodText(data.detail.startDate, data.detail.endDate) }}</span>
        </template>
      </Column>
      <Column header="영향 예약" class="col-number">
        <template #body="{ data }">{{ data.detail.affectedCount }}건</template>
      </Column>
      <Column header="요청한 사람" class="col-guest">
        <template #body="{ data }">{{ data.requestedByName ?? EMPTY }} (비서)</template>
      </Column>
    </template>

    <template v-else-if="kind === 'ROOM_MOVE'">
      <Column header="예약" class="col-guest">
        <template #body="{ data }">
          <div class="cell-main">{{ data.detail.guestName ?? EMPTY }}</div>
          <div class="cell-sub tabular-nums">{{ data.detail.reservationNo }}</div>
        </template>
      </Column>
      <Column header="지금 호실 → 제안 호실" class="col-guest">
        <template #body="{ data }">
          <span class="tabular-nums">
            {{ roomText(data.detail.fromRoomNo) }} →
            <strong>{{ roomText(data.detail.approvedRoomNo ?? data.detail.roomNo) }}</strong>
          </span>
          <span v-if="data.modified" class="cell-modified">수정함</span>
        </template>
      </Column>
      <Column header="남은 기간" class="col-number">
        <template #body="{ data }">{{ data.detail.remainingNights ?? EMPTY }}박</template>
      </Column>
    </template>

    <Column header="이유" class="col-reason">
      <template #body="{ data }">
        <div v-if="!data.selectable" class="cell-failed">
          <StatusBadge type="aiProposal" :code="data.status" />
          <span>{{ data.applyResult }}</span>
        </div>
        <div v-else class="cell-reason">{{ data.reason ?? EMPTY }}</div>
      </template>
    </Column>
  </DataTable>
</template>

<style scoped>
.proposal-table :deep(table) {
  table-layout: fixed;
}

.proposal-table :deep(tbody tr) {
  height: 50px;
  cursor: pointer;
}

.proposal-table :deep(tbody tr.is-active) {
  background: var(--p-pms-subtle);
}

.proposal-table :deep(tbody tr.is-active td:first-child) {
  box-shadow: inset 3px 0 0 var(--p-primary-color);
}

.proposal-table :deep(th),
.proposal-table :deep(td) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.proposal-table :deep(.col-check) {
  width: 44px;
}

.proposal-table :deep(.col-guest) {
  width: 160px;
}

.proposal-table :deep(.col-room) {
  width: 116px;
}

.proposal-table :deep(.col-check-result) {
  width: 84px;
}

.proposal-table :deep(.col-number) {
  width: 96px;
  text-align: right;
}

.cell-main {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.col-room .cell-main {
  font-size: 15px;
  font-weight: 600;
}

.cell-sub {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.cell-request {
  font-size: 13px;
}

.cell-request.is-empty,
.cell-reason {
  color: var(--p-pms-muted);
}

.cell-reason {
  overflow: hidden;
  text-overflow: ellipsis;
}

.cell-modified {
  margin-left: 6px;
  font-size: 12px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.cell-failed {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
}
</style>
