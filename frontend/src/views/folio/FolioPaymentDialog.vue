<!-- RSV-P06 결제 입력 -->
<script setup>
import { computed, ref, watch } from 'vue'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatMoney } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { recordPayment } from '@/api/folios'
import { PAYMENT_METHODS, amountError, methodLabel } from './folioLabels'
import { isStale } from './folioErrors'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  folio: { type: Object, required: true },
  context: { type: String, default: '' },
})

const emit = defineEmits(['saved', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()

const method = ref(null)
const amount = ref(null)
const description = ref('')
const saving = ref(false)

const amountDue = computed(() => props.folio.amountDue)
const subtitle = computed(() =>
  [props.context, `받을 금액 ${formatMoney(amountDue.value)}`].filter(Boolean).join(' · '),
)
// 받을 금액 초과: 저장은 가능, 차액은 환불로(OP-17)
const overpaid = computed(() => amount.value > amountDue.value)
const amountMessage = computed(() => amountError(amount.value))
const canSave = computed(
  () => method.value !== null && amount.value !== null && !amountMessage.value,
)

watch(
  visible,
  (open) => {
    if (!open) {
      return
    }
    clear()
    method.value = null
    amount.value = amountDue.value > 0 ? amountDue.value : null
    description.value = ''
  },
  { immediate: true },
)

async function save() {
  if (!canSave.value || saving.value) {
    return
  }
  clear()
  saving.value = true
  const paid = amount.value
  const label = methodLabel(method.value)
  try {
    await recordPayment(props.folio.folioId, {
      method: method.value,
      amount: paid,
      description: description.value.trim() || null,
    })
    notifySuccess(`결제 ${formatMoney(paid)}(${label})을 기록했습니다`)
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
    title="결제 입력"
    :subtitle="subtitle"
    :saving="saving"
    :submit-disabled="!canSave"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField label="수단" required :error="fieldErrors.method">
      <div class="folio-methods">
        <label v-for="option in PAYMENT_METHODS" :key="option.value" class="folio-method">
          <RadioButton v-model="method" name="folio-payment-method" :value="option.value" />
          <span>{{ option.label }}</span>
        </label>
      </div>
    </FormField>
    <FormField
      label="금액"
      for-id="folio-payment-amount"
      required
      :error="fieldErrors.amount || amountMessage"
    >
      <InputNumber
        v-model="amount"
        input-id="folio-payment-amount"
        locale="ko-KR"
        suffix=" 원"
        :max-fraction-digits="2"
        :invalid="!!(fieldErrors.amount || amountMessage)"
        fluid
      />
    </FormField>
    <Message v-if="overpaid" severity="warn" size="small">
      받을 금액보다 많습니다. 차액은 환불로 처리해야 합니다.
    </Message>
    <FormField label="내용" for-id="folio-payment-description" :error="fieldErrors.description">
      <InputText
        id="folio-payment-description"
        v-model="description"
        maxlength="200"
        :invalid="!!fieldErrors.description"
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
