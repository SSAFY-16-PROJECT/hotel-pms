<!-- RSV-P05 폴리오 항목 추가 -->
<script setup>
import { computed, ref, watch } from 'vue'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Select from 'primevue/select'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatBusinessDate } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { addFolioItem } from '@/api/folios'
import { useHotelStore } from '@/stores/hotel'
import { ADD_ITEM_KINDS, COMPENSATION, amountError } from './folioLabels'
import { isStale } from './folioErrors'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  folio: { type: Object, required: true },
  context: { type: String, default: '' },
})

const emit = defineEmits(['saved', 'stale'])

const hotel = useHotelStore()
const { fieldErrors, banner, handle, clear } = useApiError()

const kind = ref(null)
const amount = ref(null)
const description = ref('')
const saving = ref(false)

const isCompensation = computed(() => kind.value === COMPENSATION)
const subtitle = computed(() => {
  const businessDate = hotel.setting?.currentBusinessDate
  return [props.context, businessDate ? formatBusinessDate(businessDate) : '']
    .filter(Boolean)
    .join(' · ')
})
const amountMessage = computed(() => amountError(amount.value))
const canSave = computed(
  () =>
    kind.value !== null &&
    amount.value !== null &&
    !amountMessage.value &&
    (!isCompensation.value || description.value.trim() !== ''),
)

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  kind.value = null
  amount.value = null
  description.value = ''
})

// 보상·할인: 양수로 받아 ADJUSTMENT(음수)로 저장(D-46)
function requestBody() {
  const text = description.value.trim() || null
  if (isCompensation.value) {
    return { itemType: 'ADJUSTMENT', amount: amount.value, description: text }
  }
  return { itemType: 'INCIDENTAL', code: kind.value, amount: amount.value, description: text }
}

async function save() {
  if (!canSave.value || saving.value) {
    return
  }
  clear()
  saving.value = true
  try {
    await addFolioItem(props.folio.folioId, requestBody())
    notifySuccess('항목을 추가했습니다')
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
    title="항목 추가"
    :subtitle="subtitle"
    :saving="saving"
    :submit-disabled="!canSave"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField
      label="종류"
      for-id="folio-item-kind"
      required
      :error="fieldErrors.itemType || fieldErrors.code"
    >
      <Select
        v-model="kind"
        input-id="folio-item-kind"
        :options="ADD_ITEM_KINDS"
        option-label="label"
        option-value="value"
        placeholder="종류 선택"
        :invalid="!!(fieldErrors.itemType || fieldErrors.code)"
        fluid
      />
    </FormField>
    <FormField
      label="금액"
      for-id="folio-item-amount"
      required
      :help="isCompensation ? '양수로 입력하면 잔액에서 뺍니다' : '세금 포함 금액'"
      :error="fieldErrors.amount || amountMessage"
    >
      <InputNumber
        v-model="amount"
        input-id="folio-item-amount"
        locale="ko-KR"
        suffix=" 원"
        :max-fraction-digits="2"
        :invalid="!!(fieldErrors.amount || amountMessage)"
        fluid
      />
    </FormField>
    <FormField
      :label="isCompensation ? '사유' : '내용'"
      for-id="folio-item-description"
      :required="isCompensation"
      :error="fieldErrors.description"
    >
      <InputText
        id="folio-item-description"
        v-model="description"
        maxlength="200"
        :invalid="!!fieldErrors.description"
        fluid
      />
    </FormField>
  </FormDialog>
</template>
