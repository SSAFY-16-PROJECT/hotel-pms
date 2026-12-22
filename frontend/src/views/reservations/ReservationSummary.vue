<!-- RSV-02 예약 내용 (16)~(20) -->
<script setup>
import { computed } from 'vue'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import { EMPTY, formatDateRange, formatGuests, formatMoney, formatShortDate } from '@/common/format'
import { PAYMENT_METHODS, cancelNotice } from './reservationForm'

const paymentMethod = defineModel('paymentMethod', { type: String, required: true })
const paymentConfirmed = defineModel('paymentConfirmed', { type: Boolean, required: true })

const props = defineProps({
  condition: { type: Object, default: null },
  result: { type: Object, default: null },
  guestName: { type: String, default: '' },
  blockedReason: { type: String, default: '' },
  paymentError: { type: String, default: '' },
  loading: { type: Boolean, default: false },
})

const emit = defineEmits(['confirm'])

const total = computed(() => props.result?.totalAmount ?? null)
const notice = computed(() => cancelNotice(props.result))
</script>

<template>
  <aside class="summary">
    <h2 class="summary-title">예약 내용</h2>
    <dl class="summary-grid">
      <dt>기간</dt>
      <dd>
        {{ condition ? formatDateRange(condition.checkInDate, condition.checkOutDate) : EMPTY }}
      </dd>
      <dt>객실</dt>
      <dd>{{ result ? `${result.roomTypeName} · ${result.ratePlanName}` : EMPTY }}</dd>
      <dt>인원</dt>
      <dd>{{ condition ? formatGuests(condition.adults, condition.children) : EMPTY }}</dd>
      <dt>게스트</dt>
      <dd>{{ guestName || EMPTY }}</dd>
    </dl>

    <ul v-if="result" class="summary-nights">
      <li v-for="rate in result.nightlyRates" :key="rate.stayDate">
        <span>{{ formatShortDate(rate.stayDate) }}</span>
        <span class="tabular-nums">{{ formatMoney(rate.amount) }}</span>
      </li>
    </ul>

    <div class="summary-total">
      <span>선결제 총액</span>
      <strong class="tabular-nums">{{ formatMoney(total) }}</strong>
    </div>

    <p v-if="notice" class="summary-notice">{{ notice }}</p>

    <fieldset class="summary-payment">
      <legend>결제 수단</legend>
      <label v-for="method in PAYMENT_METHODS" :key="method.value" class="summary-radio">
        <RadioButton
          v-model="paymentMethod"
          :value="method.value"
          :input-id="`pay-${method.value}`"
        />
        <span>{{ method.label }}</span>
      </label>
    </fieldset>

    <label class="summary-check">
      <Checkbox v-model="paymentConfirmed" binary input-id="pay-confirmed" :disabled="!result" />
      <span>{{ result ? `${formatMoney(total)} 결제 받음 확인` : '결제 받음 확인' }}</span>
    </label>
    <Message v-if="paymentError" severity="error" size="small" variant="simple">{{
      paymentError
    }}</Message>

    <div class="summary-actions">
      <small v-if="blockedReason" class="summary-blocked">{{ blockedReason }}</small>
      <Button
        label="예약 확정"
        :loading="loading"
        :disabled="!!blockedReason"
        @click="emit('confirm')"
      />
    </div>
  </aside>
</template>

<style scoped>
.summary {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 16px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  position: sticky;
  top: 16px;
}

.summary-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.summary-grid {
  display: grid;
  grid-template-columns: 56px 1fr;
  margin: -6px 0 0;
  font-size: 13px;
}

.summary-grid dt,
.summary-grid dd {
  display: flex;
  align-items: center;
  min-height: 32px;
  margin: 0;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.summary-grid dt {
  color: var(--p-pms-muted);
}

.summary-grid dd {
  justify-content: flex-end;
  color: var(--p-pms-strong);
  text-align: right;
}

.summary-nights {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
}

.summary-nights li,
.summary-total {
  display: flex;
  justify-content: space-between;
}

.summary-total {
  align-items: baseline;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.summary-total strong {
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.summary-notice {
  margin: 0;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.summary-payment {
  display: flex;
  gap: 16px;
  margin: 0;
  padding: 0;
  border: 0;
  font-size: 13px;
}

.summary-payment legend {
  margin-bottom: 6px;
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-head);
}

.summary-radio,
.summary-check {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  cursor: pointer;
}

.summary-actions {
  display: flex;
  flex-direction: column-reverse;
  gap: 8px;
}

.summary-actions :deep(.p-button) {
  width: 100%;
  height: 40px;
}

.summary-blocked {
  font-size: 12px;
  color: var(--p-pms-muted);
  text-align: center;
}
</style>
