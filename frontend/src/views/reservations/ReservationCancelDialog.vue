<!-- RSV-P02 예약 취소 확인 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Dialog from 'primevue/dialog'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Textarea from 'primevue/textarea'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatMoney, formatMonthDay, formatTime } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { cancelReservation, fetchCancelQuote } from '@/api/reservations'
import { methodText } from './reservationLabels'

const BASIS_LABELS = { NONE: '', FIRST_NIGHT: ' (첫 박)', FULL: ' (전액)' }

const visible = defineModel('visible', { type: Boolean, default: false })
const props = defineProps({
  reservation: { type: Object, required: true },
})
const emit = defineEmits(['done', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()
const hotelFault = ref(false)
const reason = ref('')
const quote = ref(null)
const saving = ref(false)

const subtitle = computed(
  () =>
    `${props.reservation.guest?.nameKo ?? props.reservation.bookedGuestName} (${props.reservation.reservationNo})`,
)
const deadlineText = computed(() => {
  if (!quote.value?.freeCancelDeadline) {
    return '환불 불가 요금제'
  }
  const deadline = quote.value.freeCancelDeadline
  return `${formatMonthDay(deadline)} ${formatTime(deadline)}${quote.value.deadlinePassed ? ' · 지남' : ''}`
})

async function loadQuote() {
  clear()
  try {
    quote.value = await fetchCancelQuote(props.reservation.id, hotelFault.value)
  } catch (error) {
    quote.value = null
    handle(error)
  }
}

async function submit() {
  clear()
  if (!reason.value.trim()) {
    fieldErrors.value = { reason: '취소 사유를 입력하십시오' }
    return
  }
  saving.value = true
  try {
    const result = await cancelReservation(props.reservation.id, {
      reason: reason.value,
      hotelFault: hotelFault.value,
      expectedRefundAmount: quote.value.refundAmount,
      version: props.reservation.version,
    })
    const refund =
      result.refundAmount > 0
        ? ` 환불 ${formatMoney(result.refundAmount)}(${methodText(result.refundMethod)})`
        : ''
    notifySuccess(`예약을 취소했습니다.${refund}`)
    visible.value = false
    emit('done')
  } catch (error) {
    if (error.response?.data?.code === 'C004') {
      visible.value = false
      emit('stale')
      return
    }
    handle(error)
    if (error.response?.data?.code === 'S019') {
      const kept = banner.value
      await loadQuote()
      banner.value = kept
    }
  } finally {
    saving.value = false
  }
}

watch(visible, (open) => {
  if (open) {
    hotelFault.value = false
    reason.value = ''
    quote.value = null
    loadQuote()
  }
})

watch(hotelFault, () => {
  if (visible.value) {
    loadQuote()
  }
})
</script>

<template>
  <Dialog
    v-model:visible="visible"
    modal
    :draggable="false"
    :closable="!saving"
    :close-on-escape="!saving"
    :style="{ width: '520px' }"
  >
    <template #header>
      <div class="cancel-header">
        <h2 class="cancel-title">예약을 취소합니다</h2>
        <span class="cancel-subtitle">{{ subtitle }}</span>
      </div>
    </template>
    <div class="cancel-body">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <dl v-if="quote" class="cancel-values">
        <dt>선결제</dt>
        <dd class="tabular-nums">
          {{ formatMoney(quote.prepaidAmount) }} ({{ methodText(quote.prepaidMethod) }})
        </dd>
        <dt>무료 취소 기한</dt>
        <dd class="tabular-nums">{{ deadlineText }}</dd>
        <dt>위약금</dt>
        <dd class="tabular-nums">
          {{ formatMoney(quote.penaltyAmount) }}{{ BASIS_LABELS[quote.penaltyBasis] }}
        </dd>
        <dt>환불</dt>
        <dd class="tabular-nums cancel-strong">
          {{ formatMoney(quote.refundAmount) }} · {{ methodText(quote.refundMethod) }}
        </dd>
      </dl>
      <FormField label="취소 구분" required>
        <div class="cancel-options">
          <label class="cancel-option">
            <RadioButton v-model="hotelFault" name="cancel-fault" :value="false" />
            <span>고객 사정</span>
          </label>
          <label class="cancel-option">
            <RadioButton v-model="hotelFault" name="cancel-fault" :value="true" />
            <span>호텔 사정 (위약금 없음)</span>
          </label>
        </div>
      </FormField>
      <FormField label="취소 사유" for-id="cancel-reason" required :error="fieldErrors.reason">
        <Textarea
          id="cancel-reason"
          v-model="reason"
          rows="2"
          maxlength="500"
          auto-resize
          fluid
          :invalid="!!fieldErrors.reason"
        />
      </FormField>
      <p class="cancel-note">취소하면 재고가 돌아가고 폴리오가 닫힙니다. 되돌릴 수 없습니다.</p>
    </div>
    <template #footer>
      <Button label="닫기" text :disabled="saving" @click="visible = false" />
      <Button
        label="예약 취소"
        severity="danger"
        :loading="saving"
        :disabled="!quote || !reason.trim()"
        @click="submit"
      />
    </template>
  </Dialog>
</template>

<style scoped>
.cancel-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.cancel-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.cancel-subtitle {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.cancel-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.cancel-values {
  display: grid;
  grid-template-columns: 120px 1fr;
  gap: 6px 12px;
  margin: 0;
  font-size: 14px;
}

.cancel-values dt {
  color: var(--p-pms-muted);
}

.cancel-values dd {
  margin: 0;
}

.cancel-strong {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.cancel-options {
  display: flex;
  gap: 16px;
}

.cancel-option {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
}

.cancel-note {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}
</style>
