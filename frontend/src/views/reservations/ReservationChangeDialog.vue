<!-- RSV-P01 예약 변경 다이얼로그 -->
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DatePicker from 'primevue/datepicker'
import InputNumber from 'primevue/inputnumber'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Select from 'primevue/select'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatDateRange, formatMoney, formatMonthDay } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { changeReservation, fetchChangeQuote } from '@/api/reservations'
import { useHotelStore } from '@/stores/hotel'
import { PAYMENT_METHODS, toDate, toIso } from './reservationForm'

const QUOTE_DELAY_MS = 300
const KIND_LABELS = { KEPT: '기존', NEW: '새 날 · 현재 요금', REMOVED: '빠지는 날' }

const visible = defineModel('visible', { type: Boolean, default: false })
const props = defineProps({
  reservation: { type: Object, required: true },
})
const emit = defineEmits(['done', 'stale'])

const hotel = useHotelStore()
const { fieldErrors, banner, handle, clear } = useApiError()
const range = ref(null)
const adults = ref(2)
const children = ref(0)
const roomTypeId = ref(null)
const paymentMethod = ref(null)
const quote = ref(null)
const quoting = ref(false)
const saving = ref(false)
let quoteTimer = null
let requestNo = 0

const minDate = computed(() =>
  hotel.setting?.currentBusinessDate ? toDate(hotel.setting.currentBusinessDate) : null,
)
const checkInDate = computed(() => (range.value?.[0] ? toIso(range.value[0]) : null))
const checkOutDate = computed(() => (range.value?.[1] ? toIso(range.value[1]) : null))
const subtitle = computed(() => {
  const current = props.reservation
  const name = current.guest?.nameKo ?? current.bookedGuestName
  return `${name} (${current.reservationNo}) · 현재 ${current.roomType.code} ${formatDateRange(current.checkInDate, current.checkOutDate)}`
})
const changed = computed(
  () =>
    checkInDate.value !== props.reservation.checkInDate ||
    checkOutDate.value !== props.reservation.checkOutDate ||
    adults.value !== props.reservation.adults ||
    children.value !== props.reservation.children ||
    roomTypeId.value !== props.reservation.roomType.id,
)
const typeOptions = computed(() =>
  (quote.value?.roomTypeOptions ?? []).map((option) => ({
    ...option,
    label: `${option.code} ${option.nameKo} · 남은 ${option.available}실`,
    disabled: !option.selectable && option.roomTypeId !== roomTypeId.value,
  })),
)
const moneyText = computed(() => {
  if (!quote.value) {
    return ''
  }
  const parts = [`새 총액 ${formatMoney(quote.value.newTotalAmount)}`]
  if (quote.value.additionalPrepaidAmount > 0) {
    parts.push(`추가 선결제 ${formatMoney(quote.value.additionalPrepaidAmount)}`)
  }
  if (quote.value.penaltyAmount > 0) {
    parts.push(`위약금 ${formatMoney(quote.value.penaltyAmount)}`)
  }
  if (quote.value.refundAmount > 0 || quote.value.penaltyAmount > 0) {
    parts.push(`환불 ${formatMoney(quote.value.refundAmount)}`)
  }
  return parts.join(' · ')
})
const assignmentText = computed(() => {
  const assignment = quote.value?.assignment
  if (!assignment || assignment.effect === 'KEEP') {
    return ''
  }
  if (assignment.effect === 'MOVE_DATES') {
    return `${assignment.roomNo}호 배정 기간을 새 기간으로 바꿉니다.`
  }
  if (assignment.releaseReason === 'TYPE_CHANGED') {
    return `객실 타입이 바뀌어 ${assignment.roomNo}호 배정이 해제됩니다.`
  }
  const when = assignment.conflictDate ? `${formatMonthDay(assignment.conflictDate)}에 ` : ''
  return `${assignment.roomNo}호가 ${when}다른 예약에 배정되어 있거나 쓸 수 없어 배정이 해제됩니다.`
})
const needsPayment = computed(() => (quote.value?.additionalPrepaidAmount ?? 0) > 0)
const complete = computed(
  () =>
    !!checkInDate.value &&
    !!checkOutDate.value &&
    adults.value !== null &&
    children.value !== null &&
    !!roomTypeId.value,
)
const submitDisabled = computed(
  () =>
    !complete.value ||
    !quote.value ||
    quoting.value ||
    !changed.value ||
    !quote.value.changeable ||
    (needsPayment.value && !paymentMethod.value),
)

function scheduleQuote() {
  clearTimeout(quoteTimer)
  if (!complete.value) {
    return
  }
  quoteTimer = setTimeout(loadQuote, QUOTE_DELAY_MS)
}

async function loadQuote() {
  const no = ++requestNo
  quoting.value = true
  clear()
  try {
    const result = await fetchChangeQuote(props.reservation.id, {
      checkInDate: checkInDate.value,
      checkOutDate: checkOutDate.value,
      adults: adults.value,
      children: children.value,
      roomTypeId: roomTypeId.value,
    })
    if (no === requestNo) {
      quote.value = result
    }
  } catch (error) {
    if (no === requestNo) {
      quote.value = null
      handle(error)
    }
  } finally {
    if (no === requestNo) {
      quoting.value = false
    }
  }
}

async function submit() {
  if (submitDisabled.value) {
    return
  }
  clear()
  saving.value = true
  try {
    await changeReservation(props.reservation.id, {
      checkInDate: checkInDate.value,
      checkOutDate: checkOutDate.value,
      adults: adults.value,
      children: children.value,
      roomTypeId: roomTypeId.value,
      paymentMethod: needsPayment.value ? paymentMethod.value : null,
      expectedNewTotalAmount: quote.value.newTotalAmount,
      version: props.reservation.version,
    })
    notifySuccess('예약을 변경했습니다')
    visible.value = false
    emit('done')
  } catch (error) {
    const code = error.response?.data?.code
    if (code === 'C004') {
      visible.value = false
      emit('stale')
      return
    }
    handle(error)
    if (code === 'S003') {
      banner.value = {
        ...banner.value,
        text: '새 조건에 남은 객실이 없습니다. 기존 예약은 그대로입니다.',
      }
    }
    if (error.response?.status === 409 || error.response?.status === 422) {
      const kept = banner.value
      await loadQuote()
      banner.value = kept
    }
  } finally {
    saving.value = false
  }
}

function rowClass(row) {
  return row.kind === 'REMOVED' ? 'is-removed' : ''
}

watch(visible, (open) => {
  if (!open) {
    return
  }
  const current = props.reservation
  range.value = [toDate(current.checkInDate), toDate(current.checkOutDate)]
  adults.value = current.adults
  children.value = current.children
  roomTypeId.value = current.roomType.id
  paymentMethod.value = null
  quote.value = null
  clear()
  loadQuote()
})

watch([checkInDate, checkOutDate, adults, children, roomTypeId], () => {
  if (visible.value) {
    scheduleQuote()
  }
})

onBeforeUnmount(() => clearTimeout(quoteTimer))
</script>

<template>
  <FormDialog
    v-model:visible="visible"
    title="예약 변경"
    :subtitle="subtitle"
    submit-label="변경 저장"
    :saving="saving"
    :submit-disabled="submitDisabled"
    @submit="submit"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
    <FormField
      label="체크인 – 체크아웃"
      for-id="change-range"
      required
      :error="fieldErrors.checkInDate || fieldErrors.checkOutDate"
    >
      <DatePicker
        v-model="range"
        input-id="change-range"
        selection-mode="range"
        date-format="yy.mm.dd"
        :min-date="minDate"
        :manual-input="false"
        hide-on-range-selection
        show-icon
        fluid
      />
    </FormField>
    <div class="change-row">
      <FormField label="성인" for-id="change-adults" required :error="fieldErrors.adults">
        <InputNumber
          v-model="adults"
          input-id="change-adults"
          :min="1"
          :max="9"
          show-buttons
          fluid
          @input="adults = $event.value"
        />
      </FormField>
      <FormField label="아동" for-id="change-children" :error="fieldErrors.children">
        <InputNumber
          v-model="children"
          input-id="change-children"
          :min="0"
          :max="9"
          show-buttons
          fluid
          @input="children = $event.value"
        />
      </FormField>
      <FormField label="객실 타입" for-id="change-type" required>
        <Select
          v-model="roomTypeId"
          input-id="change-type"
          :options="typeOptions"
          option-label="label"
          option-value="roomTypeId"
          option-disabled="disabled"
          :loading="!quote && quoting"
          fluid
        />
      </FormField>
    </div>

    <Message v-if="quote && !quote.changeable" severity="warn">{{ quote.blockMessage }}</Message>

    <DataTable
      v-if="quote"
      :value="quote.nightRows"
      size="small"
      :row-class="rowClass"
      class="change-nights"
    >
      <Column header="숙박일">
        <template #body="{ data }">
          <span class="tabular-nums">{{ formatMonthDay(data.stayDate) }}</span>
        </template>
      </Column>
      <Column header="요금" class="change-amount">
        <template #body="{ data }">
          <span class="tabular-nums">{{ formatMoney(data.amount) }}</span>
        </template>
      </Column>
      <Column header="비고">
        <template #body="{ data }">{{ KIND_LABELS[data.kind] }}</template>
      </Column>
    </DataTable>

    <p v-if="quote" class="change-money tabular-nums">{{ moneyText }}</p>

    <FormField
      v-if="needsPayment"
      label="추가 선결제 수단"
      required
      :error="fieldErrors.paymentMethod"
    >
      <div class="change-options">
        <label v-for="method in PAYMENT_METHODS" :key="method.value" class="change-option">
          <RadioButton v-model="paymentMethod" name="change-payment" :value="method.value" />
          <span>{{ method.label }}</span>
        </label>
      </div>
    </FormField>

    <Message v-if="assignmentText" severity="secondary">{{ assignmentText }}</Message>
  </FormDialog>
</template>

<style scoped>
.change-row {
  display: grid;
  grid-template-columns: 110px 110px 1fr;
  gap: 12px;
}

.change-nights :deep(.change-amount) {
  text-align: right;
}

.change-nights :deep(.change-amount .p-datatable-column-header-content) {
  justify-content: flex-end;
}

.change-nights :deep(tr.is-removed td) {
  color: var(--p-pms-muted);
  text-decoration: line-through;
}

.change-money {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.change-options {
  display: flex;
  gap: 16px;
}

.change-option {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}
</style>
