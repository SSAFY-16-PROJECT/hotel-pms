<!-- FRT-P03 체크아웃·영수증 다이얼로그 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Dialog from 'primevue/dialog'
import Message from 'primevue/message'
import MoneyText from '@/common/components/MoneyText.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatDate, formatDateRange, formatDateTime, formatMonthDay } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { checkOut, fetchReceipt, fetchStay } from '@/api/frontdesk'
import { fetchFolio } from '@/api/folios'
import FolioPaymentDialog from '@/views/folio/FolioPaymentDialog.vue'
import FolioRefundDialog from '@/views/folio/FolioRefundDialog.vue'
import { isStale, lateText } from './frontdeskFormat'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  reservationId: { type: Number, default: null },
})

const emit = defineEmits(['checked-out', 'changed'])

const { banner, handle, clear } = useApiError()

const stay = ref(null)
const folio = ref(null)
const receipt = ref(null)
const loading = ref(false)
const saving = ref(false)
const paymentVisible = ref(false)
const refundVisible = ref(false)

const reservation = computed(() => stay.value?.reservation ?? null)
const roomNo = computed(() => stay.value?.room?.roomNo ?? '')
const balance = computed(() => folio.value?.balance ?? 0)
const summary = computed(() => folio.value?.summary ?? null)
const isEarly = computed(
  () => stay.value && stay.value.businessDate < reservation.value.checkOutDate,
)
const title = computed(() => {
  if (receipt.value) {
    return '영수증'
  }
  return reservation.value ? `${reservation.value.guestName} 체크아웃` : '체크아웃'
})
const subtitle = computed(() => {
  if (receipt.value) {
    return receipt.value.reservationNo
  }
  if (!reservation.value) {
    return ''
  }
  const range = formatDateRange(reservation.value.checkInDate, reservation.value.checkOutDate)
  return [roomNo.value, reservation.value.roomTypeCode, range].filter(Boolean).join(' · ')
})
const context = computed(() => (reservation.value ? `${reservation.value.guestName} · ${roomNo.value}` : ''))

const blockedReason = computed(() => {
  if (!stay.value || !folio.value) {
    return ''
  }
  if (reservation.value.status !== 'IN_HOUSE') {
    return '체크아웃할 수 있는 예약이 아닙니다'
  }
  if (stay.value.nightAuditRunning) {
    return '일 마감 중입니다'
  }
  if (isEarly.value) {
    return '예정 체크아웃일 전입니다. 조기 퇴실로 처리하십시오'
  }
  if (balance.value !== 0) {
    return '잔액이 0원이 아니어서 체크아웃할 수 없습니다'
  }
  return ''
})

watch(visible, (open) => {
  if (open) {
    clear()
    stay.value = null
    folio.value = null
    receipt.value = null
    load()
  }
})

async function load() {
  loading.value = true
  try {
    stay.value = await fetchStay(props.reservationId)
    // 체크아웃한 예약은 영수증 모드로 바로 연다
    if (reservation.value.status === 'CHECKED_OUT' && stay.value.folio) {
      receipt.value = await fetchReceipt(stay.value.folio.folioId)
    } else {
      folio.value = await fetchFolio(props.reservationId)
    }
  } catch (error) {
    handle(error)
  } finally {
    loading.value = false
  }
}

async function save() {
  if (blockedReason.value || saving.value) {
    return
  }
  clear()
  saving.value = true
  const checkedOutRoomNo = roomNo.value
  try {
    const result = await checkOut(props.reservationId, { version: reservation.value.version })
    notifySuccess(`${checkedOutRoomNo}호 체크아웃했습니다`)
    receipt.value = result.receipt
    emit('checked-out', result)
  } catch (error) {
    handle(error)
    if (isStale(error)) {
      await load()
    }
  } finally {
    saving.value = false
  }
}

function onFolioChanged() {
  emit('changed')
  clear()
  load()
}

function print() {
  window.print()
}
</script>

<template>
  <Dialog
    v-model:visible="visible"
    modal
    :draggable="false"
    :closable="!saving"
    :close-on-escape="!saving"
    :style="{ width: '560px' }"
  >
    <template #header>
      <div class="checkout-header">
        <h2 class="checkout-title">{{ title }}</h2>
        <span class="checkout-subtitle">{{ subtitle }}</span>
      </div>
    </template>

    <div class="checkout-body">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <p v-if="loading && !stay" class="checkout-muted">예약 정보를 불러오고 있습니다</p>

      <section v-if="receipt" class="receipt-print">
        <div class="receipt-head">
          <strong>{{ receipt.hotelName }} 영수증</strong>
          <span class="checkout-muted">{{ formatDateTime(receipt.issuedAt) }} 발행</span>
        </div>
        <dl class="checkout-info">
          <dt>예약번호</dt>
          <dd class="tabular-nums">{{ receipt.reservationNo }}</dd>
          <dt>게스트</dt>
          <dd>{{ receipt.guestName }}</dd>
          <dt>호실·기간</dt>
          <dd>
            {{ receipt.roomNos.join(', ') }} ·
            {{ formatDateRange(receipt.checkInDate, receipt.checkOutDate) }}
          </dd>
        </dl>
        <table class="receipt-table">
          <thead>
            <tr>
              <th>영업일</th>
              <th>내용</th>
              <th class="receipt-amount">금액</th>
            </tr>
          </thead>
          <tbody>
            <tr v-for="(item, index) in receipt.items" :key="index" :class="{ 'is-adjusted': item.adjusted }">
              <td class="tabular-nums">{{ formatDate(item.businessDate) }}</td>
              <td>{{ item.label }}</td>
              <td class="receipt-amount"><MoneyText :value="item.amount" /></td>
            </tr>
          </tbody>
          <tfoot>
            <tr>
              <th colspan="2">잔액</th>
              <th class="receipt-amount"><MoneyText :value="receipt.balance" /></th>
            </tr>
          </tfoot>
        </table>
      </section>

      <template v-else-if="stay && folio">
        <dl class="checkout-info">
          <dt>객실료 전기</dt>
          <dd>
            <MoneyText :value="summary.roomCharges" />
            <span class="checkout-muted"> ({{ summary.roomChargeNights }}박, 일 마감 전기)</span>
          </dd>
          <dt>부대 매출</dt>
          <dd><MoneyText :value="summary.incidentals" /></dd>
          <template v-if="summary.fees !== 0">
            <dt>위약금</dt>
            <dd><MoneyText :value="summary.fees" /></dd>
          </template>
          <template v-if="summary.otherAdjustments !== 0">
            <dt>보상·할인</dt>
            <dd><MoneyText :value="summary.otherAdjustments" /></dd>
          </template>
          <dt>결제·선결제</dt>
          <dd><MoneyText :value="summary.payments" /></dd>
          <dt>잔액</dt>
          <dd class="checkout-balance">
            <MoneyText :class="{ 'is-due': balance !== 0 }" :value="balance" />
            <Button
              v-if="balance > 0"
              label="결제 입력"
              size="small"
              outlined
              :disabled="stay.nightAuditRunning"
              @click="paymentVisible = true"
            />
            <Button
              v-else-if="balance < 0"
              label="환불 입력"
              size="small"
              outlined
              :disabled="stay.nightAuditRunning"
              @click="refundVisible = true"
            />
          </dd>
        </dl>

        <p v-if="folio.preauthAmount" class="checkout-muted">
          카드 가승인 <MoneyText :value="folio.preauthAmount" /> · 사용
          <MoneyText :value="folio.preauthUsed" /> → 체크아웃 시 단말기에서 해제(기록 없음)
        </p>
        <p v-if="stay.lateCheckOutMinutes > 0" class="checkout-late">
          퇴실 지연 {{ lateText(stay.lateCheckOutMinutes) }}
        </p>
        <div v-if="isEarly" class="checkout-early">
          <span>
            예정 체크아웃 {{ formatMonthDay(reservation.checkOutDate) }}보다 이르면 조기 퇴실로 처리합니다
          </span>
          <span v-tooltip.top="'조기 퇴실 화면을 준비하고 있습니다'">
            <Button label="조기 퇴실 처리" severity="danger" text size="small" disabled />
          </span>
        </div>
      </template>
    </div>

    <template #footer>
      <template v-if="receipt">
        <Button type="button" label="닫기" text @click="visible = false" />
        <Button type="button" label="인쇄" @click="print" />
      </template>
      <template v-else>
        <span v-if="blockedReason" class="checkout-blocked">{{ blockedReason }}</span>
        <Button type="button" label="취소" text :disabled="saving" @click="visible = false" />
        <Button
          type="button"
          label="체크아웃"
          :loading="saving"
          :disabled="!!blockedReason || !folio"
          @click="save"
        />
      </template>
    </template>

    <template v-if="folio">
      <FolioPaymentDialog
        v-model:visible="paymentVisible"
        :folio="folio"
        :context="context"
        @saved="onFolioChanged"
        @stale="onFolioChanged"
      />
      <FolioRefundDialog
        v-model:visible="refundVisible"
        :folio="folio"
        :context="context"
        @saved="onFolioChanged"
        @stale="onFolioChanged"
      />
    </template>
  </Dialog>
</template>

<style scoped>
.checkout-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.checkout-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.checkout-subtitle {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.checkout-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.checkout-info {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 8px;
  margin: 0;
}

.checkout-info dt {
  color: var(--p-pms-muted);
}

.checkout-info dd {
  margin: 0;
}

.checkout-balance {
  display: flex;
  align-items: center;
  gap: 12px;
}

.is-due {
  font-weight: 700;
  color: var(--p-pms-strong);
}

.checkout-late {
  margin: 0;
  font-weight: 500;
  color: var(--p-pms-warn);
}

.checkout-early {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
}

.checkout-muted {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.checkout-blocked {
  margin-right: auto;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.receipt-print {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.receipt-head {
  display: flex;
  justify-content: space-between;
  align-items: baseline;
}

.receipt-table {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
}

.receipt-table th,
.receipt-table td {
  padding: 6px 4px;
  border-bottom: 1px solid var(--p-pms-line-section);
  text-align: left;
}

.receipt-table .receipt-amount {
  text-align: right;
}

.receipt-table .is-adjusted td {
  text-decoration: line-through;
  color: var(--p-pms-muted);
}
</style>

<style>
/* 인쇄: 영수증 영역만 */
@media print {
  body:has(.receipt-print) {
    overflow: visible !important;
  }

  body:has(.receipt-print) > *:not(:has(.receipt-print)),
  .p-dialog:has(.receipt-print) > *:not(:has(.receipt-print)) {
    display: none !important;
  }

  .p-dialog-mask:has(.receipt-print),
  .p-dialog:has(.receipt-print),
  .p-dialog-content:has(.receipt-print) {
    display: block !important;
    position: static !important;
    width: 100% !important;
    height: auto !important;
    max-height: none !important;
    overflow: visible !important;
    padding: 0;
    border: 0;
    box-shadow: none;
    transform: none !important;
  }

  .receipt-print .receipt-table tfoot {
    display: table-row-group;
  }

  .receipt-print .receipt-table tr {
    break-inside: avoid;
  }
}
</style>
