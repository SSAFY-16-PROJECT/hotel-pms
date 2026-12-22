<!-- FRT-01 투숙 중 탭: 호실 번호 순 -->
<script setup>
import { ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DateRangeText from '@/common/components/DateRangeText.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatMoney } from '@/common/format'
import RoomAssignDialog from './RoomAssignDialog.vue'

defineProps({
  rows: { type: Array, required: true },
  loading: { type: Boolean, default: false },
})

const emit = defineEmits(['changed'])

const router = useRouter()
const moveRow = ref(null)
const moveVisible = ref(false)

function isDueOut(row) {
  return row.nightsLeft < 1
}

function openMove(row) {
  moveRow.value = row
  moveVisible.value = true
}

function openReservation(row) {
  router.push(`/reservations/${row.reservationNo}`)
}

function openFolio(row) {
  router.push(`/reservations/${row.reservationNo}?tab=folio`)
}
</script>

<template>
  <DataTable
    :value="rows"
    :loading="loading"
    data-key="reservationId"
    size="small"
    row-hover
    class="inhouse-table"
    @row-click="openReservation($event.data)"
  >
    <Column header="호실" class="col-room">
      <template #body="{ data }">
        <div class="room-no tabular-nums">{{ data.roomNo ?? EMPTY }}</div>
        <div class="cell-sub">{{ data.roomTypeCode }}</div>
      </template>
    </Column>
    <Column header="게스트" class="col-guest">
      <template #body="{ data }">
        <div class="cell-main">{{ data.guestName ?? EMPTY }}</div>
        <div class="cell-sub tabular-nums">{{ data.reservationNo }}</div>
      </template>
    </Column>
    <Column header="기간" class="col-period">
      <template #body="{ data }">
        <DateRangeText :from="data.checkInDate" :to="data.checkOutDate" />
      </template>
    </Column>
    <Column header="남은 박" class="col-nights">
      <template #body="{ data }">
        <span class="tabular-nums">{{ data.nightsLeft }}박</span>
      </template>
    </Column>
    <Column header="잔액" class="col-money">
      <template #body="{ data }">
        <div><MoneyText :value="data.balance" /></div>
        <div v-if="data.amountDue > 0" class="cell-sub tabular-nums">
          받을 금액 {{ formatMoney(data.amountDue) }}
        </div>
      </template>
    </Column>
    <Column header="객실 상태" class="col-status">
      <template #body="{ data }">
        <StatusBadge v-if="data.roomStatusCode" type="roomCode" :code="data.roomStatusCode" />
        <span v-else class="cell-sub">{{ EMPTY }}</span>
      </template>
    </Column>
    <Column header="" class="col-action">
      <template #body="{ data }">
        <div class="row-actions" @click.stop>
          <span v-tooltip.top="isDueOut(data) ? '오늘 퇴실 예정인 예약입니다' : null">
            <Button
              label="객실 변경"
              outlined
              size="small"
              class="row-button"
              :disabled="isDueOut(data)"
              @click="openMove(data)"
            />
          </span>
          <Button
            label="폴리오"
            outlined
            size="small"
            severity="secondary"
            class="row-button"
            @click="openFolio(data)"
          />
        </div>
      </template>
    </Column>
  </DataTable>

  <RoomAssignDialog
    v-model:visible="moveVisible"
    :reservation-id="moveRow?.reservationId"
    @assigned="emit('changed')"
  />
</template>

<style scoped>
.inhouse-table :deep(table) {
  table-layout: fixed;
}

.inhouse-table :deep(tbody tr) {
  height: 50px;
  cursor: pointer;
}

.inhouse-table :deep(.col-room) {
  width: 84px;
}

.inhouse-table :deep(.col-guest) {
  width: 180px;
}

.inhouse-table :deep(.col-period) {
  width: 205px;
}

.inhouse-table :deep(.col-nights) {
  width: 70px;
  text-align: right;
}

.inhouse-table :deep(.col-money) {
  width: 130px;
  text-align: right;
}

.inhouse-table :deep(tr > .col-status.col-status) {
  padding-left: 32px;
  white-space: nowrap;
}

.inhouse-table :deep(.col-action) {
  width: 176px;
  text-align: right;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.row-button {
  min-width: 76px;
}

.room-no {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.cell-main {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.cell-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.inhouse-table :deep(th.col-money .p-datatable-column-header-content),
.inhouse-table :deep(th.col-nights .p-datatable-column-header-content) {
  justify-content: flex-end;
}
</style>
