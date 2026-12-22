<!-- FRT-01 투숙 중 탭: 호실 번호 순, 행 ⋯ 메뉴 -->
<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import Menu from 'primevue/menu'
import DateRangeText from '@/common/components/DateRangeText.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatMoney } from '@/common/format'
import { PENDING_SCREENS } from './frontDeskLinks'
import RoomAssignDialog from './RoomAssignDialog.vue'

defineProps({
  rows: { type: Array, required: true },
  loading: { type: Boolean, default: false },
})

const emit = defineEmits(['changed'])

const router = useRouter()
const rowMenu = ref(null)
const menuRow = ref(null)
const moveVisible = ref(false)

const menuItems = computed(() => {
  const isDueOut = menuRow.value !== null && menuRow.value.nightsLeft < 1
  return [
    {
      label: '객실 변경',
      command: () => (moveVisible.value = true),
      reason: isDueOut ? '오늘 퇴실 예정인 예약입니다' : null,
      disabled: isDueOut,
    },
    { label: '연장·조기 퇴실', reason: PENDING_SCREENS.stayChange, disabled: true },
    { label: '폴리오', command: () => openFolio() },
  ]
})

function openMenu(event, row) {
  menuRow.value = row
  rowMenu.value.toggle(event)
}

function openReservation(row) {
  router.push(`/reservations/${row.reservationNo}`)
}

function openFolio() {
  router.push(`/reservations/${menuRow.value.reservationNo}?tab=folio`)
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
        <div class="cell-main tabular-nums">{{ data.roomNo ?? EMPTY }}</div>
        <div class="cell-sub">{{ data.roomTypeCode }}</div>
      </template>
    </Column>
    <Column header="게스트" class="col-guest">
      <template #body="{ data }">
        <div class="cell-main">{{ data.guestName ?? EMPTY }}</div>
        <div class="cell-sub tabular-nums">{{ data.reservationNo }}</div>
      </template>
    </Column>
    <Column header="기간">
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
        <Button
          icon="pi pi-ellipsis-h"
          text
          rounded
          size="small"
          severity="secondary"
          aria-label="더 보기"
          @click.stop="openMenu($event, data)"
        />
      </template>
    </Column>
  </DataTable>

  <Menu ref="rowMenu" :model="menuItems" popup>
    <template #item="{ item }">
      <div class="menu-item">
        <span>{{ item.label }}</span>
        <span v-if="item.reason" class="menu-reason">{{ item.reason }}</span>
      </div>
    </template>
  </Menu>
  <RoomAssignDialog
    v-model:visible="moveVisible"
    :reservation-id="menuRow?.reservationId"
    @assigned="emit('changed')"
  />
</template>

<style scoped>
.inhouse-table :deep(table) {
  table-layout: fixed;
}

.inhouse-table :deep(tbody tr) {
  height: 42px;
  cursor: pointer;
}

.inhouse-table :deep(.col-room) {
  width: 90px;
}

.inhouse-table :deep(.col-guest) {
  width: 200px;
}

.inhouse-table :deep(.col-nights) {
  width: 90px;
  text-align: right;
}

.inhouse-table :deep(.col-money) {
  width: 150px;
  text-align: right;
}

.inhouse-table :deep(.col-status) {
  width: 180px;
}

.inhouse-table :deep(.col-action) {
  width: 64px;
  text-align: right;
}

.cell-main {
  color: var(--p-pms-strong);
}

.cell-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.menu-item {
  display: flex;
  flex-direction: column;
  padding: 6px 12px;
}

.menu-reason {
  font-size: 11px;
  color: var(--p-pms-muted);
}
</style>
