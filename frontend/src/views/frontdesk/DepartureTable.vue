<!-- FRT-01 출발 탭: 체크아웃 전 행, 이어서 체크아웃 완료 그룹. 바로가기는 잔액으로 정함 -->
<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DateRangeText from '@/common/components/DateRangeText.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY } from '@/common/format'
import { notifyWarn } from '@/common/notify'
import { fetchFolio } from '@/api/folios'
import FolioPaymentDialog from '@/views/folio/FolioPaymentDialog.vue'
import FolioRefundDialog from '@/views/folio/FolioRefundDialog.vue'
import CheckOutDialog from './CheckOutDialog.vue'
import { lateText } from './frontdeskFormat'

const props = defineProps({
  rows: { type: Array, required: true },
  nightAuditRunning: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
})

// 결제·환불·체크아웃 저장 뒤 목록과 요약을 다시 불러옴
const emit = defineEmits(['changed'])

const router = useRouter()

const checkOutVisible = ref(false)
const paymentVisible = ref(false)
const refundVisible = ref(false)
const target = ref(null)
const folio = ref(null)
const opening = ref(null)

const groups = computed(() => {
  const waiting = props.rows.filter((row) => row.status === 'IN_HOUSE')
  const done = props.rows.filter((row) => row.status === 'CHECKED_OUT')
  return [
    { key: 'waiting', rows: waiting },
    { key: 'done', rows: done },
  ].filter((group) => group.rows.length > 0)
})

const folioContext = computed(() =>
  target.value ? `${target.value.guestName} · ${target.value.roomNo ?? EMPTY}` : '',
)

// 잔액 0 → 체크아웃, > 0 → 결제, < 0 → 환불, 체크아웃 완료 → 영수증
function actionOf(row) {
  if (row.status === 'CHECKED_OUT') {
    return 'receipt'
  }
  if (row.balance > 0) {
    return 'payment'
  }
  return row.balance < 0 ? 'refund' : 'checkOut'
}

function openReservation(row) {
  router.push(`/reservations/${row.reservationNo}`)
}

function openCheckOut(row) {
  target.value = row
  checkOutVisible.value = true
}

// 결제·환불 다이얼로그는 폴리오 전체(항목·환불 가능액)가 필요해 열 때 읽음
async function openFolioInput(row, kind) {
  opening.value = row.reservationId
  try {
    folio.value = await fetchFolio(row.reservationId)
    target.value = row
    if (kind === 'payment') {
      paymentVisible.value = true
    } else {
      refundVisible.value = true
    }
  } catch (error) {
    if (!error.handled) {
      notifyWarn(error.response?.data?.message ?? '폴리오를 불러오지 못했습니다')
    }
  } finally {
    opening.value = null
  }
}

// 결제·환불을 저장하면 체크아웃 다이얼로그로 이어짐(FRT-01 17)
function onFolioSaved() {
  emit('changed')
  checkOutVisible.value = true
}

function runAction(row) {
  const action = actionOf(row)
  if (action === 'payment' || action === 'refund') {
    openFolioInput(row, action)
  } else {
    openCheckOut(row)
  }
}

const ACTION_LABEL = { checkOut: '체크아웃', payment: '결제', refund: '환불', receipt: '영수증' }
</script>

<template>
  <template v-for="(group, index) in groups" :key="group.key">
    <h2 class="list-group">
      {{ group.key === 'done' ? '체크아웃 완료' : '출발 예정' }} {{ group.rows.length }}
    </h2>
    <DataTable
      :value="group.rows"
      :loading="loading"
      :show-headers="index === 0"
      data-key="reservationId"
      size="small"
      row-hover
      :class="['departure-table', { 'is-done': group.key === 'done' }]"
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
          <div class="cell-sub tabular-nums">{{ data.guestPhone }}</div>
        </template>
      </Column>
      <Column header="상태" class="col-status">
        <template #body="{ data }">
          <span v-if="data.lateMinutes > 0" class="late-text tabular-nums">
            퇴실 지연 {{ lateText(data.lateMinutes) }}
          </span>
          <StatusBadge v-else type="reservation" :code="data.status" />
        </template>
      </Column>
      <Column header="잔액" class="col-money">
        <template #body="{ data }">
          <MoneyText :value="data.balance" />
        </template>
      </Column>
      <Column header="기간" class="col-period">
        <template #body="{ data }">
          <DateRangeText :from="data.checkInDate" :to="data.checkOutDate" />
        </template>
      </Column>
      <Column header="예약번호" class="col-no">
        <template #body="{ data }">
          <span class="reservation-no tabular-nums">{{ data.reservationNo }}</span>
        </template>
      </Column>
      <Column header="" class="col-action">
        <template #body="{ data }">
          <Button
            v-if="actionOf(data) === 'receipt'"
            label="영수증"
            text
            size="small"
            severity="secondary"
            class="row-button"
            @click.stop="openCheckOut(data)"
          />
          <!-- 일 마감 중이면 체크아웃·결제·환불을 막음(D-36) -->
          <span v-else v-tooltip.top="nightAuditRunning ? '일 마감 중입니다' : null" @click.stop>
            <Button
              :label="ACTION_LABEL[actionOf(data)]"
              :outlined="actionOf(data) !== 'checkOut'"
              size="small"
              class="row-button"
              :loading="opening === data.reservationId"
              :disabled="nightAuditRunning"
              @click="runAction(data)"
            />
          </span>
        </template>
      </Column>
    </DataTable>
  </template>

  <CheckOutDialog
    v-model:visible="checkOutVisible"
    :reservation-id="target?.reservationId"
    @checked-out="emit('changed')"
    @changed="emit('changed')"
  />
  <template v-if="folio">
    <FolioPaymentDialog
      v-model:visible="paymentVisible"
      :folio="folio"
      :context="folioContext"
      @saved="onFolioSaved"
      @stale="emit('changed')"
    />
    <FolioRefundDialog
      v-model:visible="refundVisible"
      :folio="folio"
      :context="folioContext"
      @saved="onFolioSaved"
      @stale="emit('changed')"
    />
  </template>
</template>

<style scoped>
.departure-table :deep(table) {
  table-layout: fixed;
}

.departure-table :deep(tbody tr) {
  height: 50px;
  cursor: pointer;
}

.departure-table.is-done :deep(tbody tr) {
  height: 46px;
  color: var(--p-pms-muted);
}

.departure-table :deep(.col-room) {
  width: 84px;
}

.departure-table :deep(.col-guest) {
  width: 180px;
}

.departure-table :deep(.col-status) {
  width: 120px;
}

.departure-table :deep(.col-money) {
  width: 100px;
  text-align: right;
}

.departure-table :deep(tr > .col-period.col-period) {
  padding-left: 24px;
  white-space: nowrap;
}

.departure-table :deep(.col-no) {
  width: 140px;
}

.departure-table :deep(.col-action) {
  width: 110px;
  text-align: right;
}

.list-group {
  display: flex;
  align-items: center;
  height: 32px;
  margin: 0;
  padding: 0 12px;
  border-bottom: 1px solid var(--p-pms-line-row);
  background: var(--p-pms-subtle);
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-strong);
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

.reservation-no {
  color: var(--p-pms-muted);
}

.late-text {
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-warn);
}

.row-button {
  min-width: 76px;
}

.is-done .cell-main,
.is-done .room-no {
  color: var(--p-pms-muted);
}

.departure-table :deep(th.col-money .p-datatable-column-header-content) {
  justify-content: flex-end;
}
</style>
