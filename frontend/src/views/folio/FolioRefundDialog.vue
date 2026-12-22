<!-- RSV-P07 환불 입력 -->
<script setup>
import { computed, ref, watch } from 'vue'
import InputNumber from 'primevue/inputnumber'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Select from 'primevue/select'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { formatMoney } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { recordRefund } from '@/api/folios'
import { PAYMENT_METHODS, amountError, itemSummary, methodLabel } from './folioLabels'
import { isStale } from './folioErrors'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  folio: { type: Object, required: true },
  context: { type: String, default: '' },
})

const emit = defineEmits(['saved', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const refItemId = ref(null)
const method = ref(null)
const amount = ref(null)
const reason = ref('')
const saving = ref(false)

// 환불할 결제: 이 폴리오의 결제 중 남은 환불 가능액이 있는 것
const payments = computed(() =>
  props.folio.items
    .filter((item) => item.itemType === 'PAYMENT' && item.refundable > 0)
    .map((item) => ({ ...item, label: paymentLabel(item) })),
)
const payment = computed(() => payments.value.find((item) => item.itemId === refItemId.value))
// 한도: min(초과 결제분, 결제 − 이미 환불한 금액)(FR-B7-04)
const maxAmount = computed(() =>
  payment.value ? Math.min(props.folio.maxRefund, payment.value.refundable) : 0,
)
const amountMessage = computed(() => amountError(amount.value))
const overLimit = computed(() => amount.value > maxAmount.value)
const canSave = computed(
  () =>
    !!payment.value &&
    method.value !== null &&
    amount.value !== null &&
    !amountMessage.value &&
    !overLimit.value &&
    reason.value.trim() !== '',
)

watch(
  visible,
  (open) => {
    if (!open) {
      return
    }
    clear()
    reason.value = ''
    selectPayment(payments.value[0]?.itemId ?? null)
  },
  { immediate: true },
)

function paymentLabel(item) {
  const refunded = item.refundedAmount > 0 ? ` · 환불 가능 ${formatMoney(item.refundable)}` : ''
  return `${itemSummary(item)}${refunded}`
}

// 결제 선택: 수단은 원 결제 수단, 금액은 한도로 채움
function selectPayment(itemId) {
  refItemId.value = itemId
  method.value = payment.value?.method ?? null
  amount.value = maxAmount.value > 0 ? maxAmount.value : null
}

async function save() {
  if (!canSave.value || saving.value) {
    return
  }
  const refunded = amount.value
  const ok = await confirmAction({
    header: '환불 기록',
    message: `${formatMoney(refunded)}을 ${methodLabel(method.value)}(으)로 환불한 것으로 기록합니다.`,
    acceptLabel: '환불 기록',
  })
  if (!ok) {
    return
  }
  clear()
  saving.value = true
  try {
    await recordRefund(props.folio.folioId, {
      refItemId: refItemId.value,
      method: method.value,
      amount: refunded,
      reason: reason.value.trim(),
    })
    notifySuccess(`환불 ${formatMoney(refunded)}을 기록했습니다`)
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    if (isStale(error)) {
      emit('stale')
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <FormDialog
    v-model:visible="visible"
    title="환불 입력"
    :subtitle="context"
    submit-label="환불 기록"
    :saving="saving"
    :submit-disabled="!canSave"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField
      label="환불할 결제"
      for-id="folio-refund-payment"
      required
      :error="fieldErrors.refItemId"
    >
      <Select
        :model-value="refItemId"
        input-id="folio-refund-payment"
        :options="payments"
        option-label="label"
        option-value="itemId"
        placeholder="결제 선택"
        :invalid="!!fieldErrors.refItemId"
        fluid
        @update:model-value="selectPayment"
      />
    </FormField>
    <FormField label="수단" required :error="fieldErrors.method">
      <div class="folio-methods">
        <label v-for="option in PAYMENT_METHODS" :key="option.value" class="folio-method">
          <RadioButton v-model="method" name="folio-refund-method" :value="option.value" />
          <span>{{ option.label }}</span>
        </label>
      </div>
    </FormField>
    <FormField
      label="금액"
      for-id="folio-refund-amount"
      required
      :help="payment ? `최대 ${formatMoney(maxAmount)}` : ''"
      :error="
        fieldErrors.amount ||
        amountMessage ||
        (overLimit ? `환불할 수 있는 금액은 최대 ${formatMoney(maxAmount)}입니다` : '')
      "
    >
      <InputNumber
        v-model="amount"
        input-id="folio-refund-amount"
        locale="ko-KR"
        suffix=" 원"
        :max-fraction-digits="2"
        :invalid="!!(fieldErrors.amount || amountMessage) || overLimit"
        fluid
      />
    </FormField>
    <FormField label="사유" for-id="folio-refund-reason" required :error="fieldErrors.reason">
      <Textarea
        id="folio-refund-reason"
        v-model="reason"
        rows="3"
        maxlength="200"
        auto-resize
        :invalid="!!fieldErrors.reason"
        fluid
      />
    </FormField>
  </FormDialog>
</template>

<style scoped>
.folio-methods {
  display: flex;
  flex-wrap: wrap;
  gap: 16px;
}

.folio-method {
  display: flex;
  align-items: center;
  gap: 6px;
}
</style>
