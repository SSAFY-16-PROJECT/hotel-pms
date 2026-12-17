<!-- SAL-P05 요금제 등록·수정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Checkbox from 'primevue/checkbox'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { notifySuccess } from '@/common/notify'
import { createRatePlan, updateRatePlan } from '@/api/ratePlans'

const CODE_PATTERN = /^[A-Z0-9]{1,20}$/
const DEFAULT_FREE_CANCEL_DAYS = 3
const CANCEL_POLICIES = [
  { value: 'FREE_CANCEL', label: '무료 취소' },
  { value: 'NON_REFUNDABLE', label: '환불 불가' },
]

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  ratePlan: { type: Object, default: null },
  roomTypes: { type: Array, required: true },
})

const emit = defineEmits(['saved'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const form = ref(emptyForm())
const saving = ref(false)

const isEdit = computed(() => props.ratePlan !== null)
const isFreeCancel = computed(() => form.value.cancelPolicy === 'FREE_CANCEL')

function emptyForm() {
  return {
    code: '',
    nameKo: '',
    nameEn: '',
    cancelPolicy: 'FREE_CANCEL',
    freeCancelDays: DEFAULT_FREE_CANCEL_DAYS,
    onSale: true,
    baseRates: Object.fromEntries(props.roomTypes.map((type) => [type.id, null])),
  }
}

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  const plan = props.ratePlan
  form.value = plan
    ? {
        code: plan.code,
        nameKo: plan.nameKo,
        nameEn: plan.nameEn,
        cancelPolicy: plan.cancelPolicy,
        freeCancelDays: plan.freeCancelDays ?? DEFAULT_FREE_CANCEL_DAYS,
        onSale: plan.onSale,
        baseRates: {},
      }
    : emptyForm()
})

function validate() {
  const errors = {}
  const value = form.value
  if (!isEdit.value && !CODE_PATTERN.test(value.code)) {
    errors.code = value.code
      ? '코드는 영문 대문자와 숫자 20자 이내로 입력하십시오'
      : '코드를 입력하십시오'
  }
  if (!value.nameKo.trim()) {
    errors.nameKo = '한글 이름을 입력하십시오'
  }
  if (!value.nameEn.trim()) {
    errors.nameEn = '영문 이름을 입력하십시오'
  }
  if (isFreeCancel.value && (value.freeCancelDays === null || value.freeCancelDays < 0)) {
    errors.freeCancelDays = '무료 취소 기한을 입력하십시오'
  }
  if (!isEdit.value && props.roomTypes.some((type) => !(value.baseRates[type.id] > 0))) {
    errors.baseRates = '객실 타입마다 0보다 큰 기본 요금을 입력하십시오'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function confirmCloseSale() {
  if (!isEdit.value || !props.ratePlan.onSale || form.value.onSale) {
    return true
  }
  return confirmAction({
    header: '판매 중단',
    message: '판매를 중단하면 StayLink에 판매 중지를 보냅니다. 데이터와 기존 예약은 그대로입니다.',
    acceptLabel: '판매 중단',
  })
}

async function save() {
  clear()
  if (saving.value || !validate() || !(await confirmCloseSale())) {
    return
  }
  const value = form.value
  const body = {
    nameKo: value.nameKo.trim(),
    nameEn: value.nameEn.trim(),
    cancelPolicy: value.cancelPolicy,
    freeCancelDays: isFreeCancel.value ? value.freeCancelDays : null,
    onSale: value.onSale,
  }
  saving.value = true
  try {
    if (isEdit.value) {
      await updateRatePlan(props.ratePlan.id, body)
    } else {
      await createRatePlan({
        ...body,
        code: value.code,
        baseRates: props.roomTypes.map((type) => ({
          roomTypeId: type.id,
          amount: value.baseRates[type.id],
        })),
      })
    }
    notifySuccess('요금제를 저장했습니다')
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <FormDialog
    v-model:visible="visible"
    :title="isEdit ? '요금제 수정' : '요금제 등록'"
    :subtitle="isEdit ? ratePlan.code : ''"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField
      label="코드"
      for-id="rate-plan-code"
      required
      :help="isEdit ? '코드는 등록 후 바꿀 수 없습니다' : '영문 대문자와 숫자 20자 이내'"
      :error="fieldErrors.code"
    >
      <InputText
        id="rate-plan-code"
        :model-value="form.code"
        maxlength="20"
        :disabled="isEdit"
        :invalid="!!fieldErrors.code"
        fluid
        @update:model-value="form.code = $event.toUpperCase()"
      />
    </FormField>

    <div class="rate-plan-form-row">
      <FormField label="한글 이름" for-id="rate-plan-name-ko" required :error="fieldErrors.nameKo">
        <InputText
          id="rate-plan-name-ko"
          v-model="form.nameKo"
          maxlength="50"
          :invalid="!!fieldErrors.nameKo"
          fluid
        />
      </FormField>
      <FormField label="영문 이름" for-id="rate-plan-name-en" required :error="fieldErrors.nameEn">
        <InputText
          id="rate-plan-name-en"
          v-model="form.nameEn"
          maxlength="50"
          :invalid="!!fieldErrors.nameEn"
          fluid
        />
      </FormField>
    </div>

    <FormField
      v-if="!isEdit"
      label="기본 1박 요금"
      required
      help="등록 때만 입력합니다. 이후 금액은 요금·재고 달력에서 바꿉니다."
      :error="fieldErrors.baseRates"
    >
      <div class="rate-plan-form-rates">
        <div v-for="type in roomTypes" :key="type.id" class="rate-plan-form-rate">
          <label :for="`rate-plan-rate-${type.id}`" class="rate-plan-form-rate-label">{{
            type.code
          }}</label>
          <InputNumber
            v-model="form.baseRates[type.id]"
            :input-id="`rate-plan-rate-${type.id}`"
            :min="1"
            suffix="원"
            :invalid="!!fieldErrors.baseRates"
            fluid
          />
        </div>
      </div>
    </FormField>

    <FormField
      label="취소 정책"
      required
      help="바꿔도 이미 받은 예약에는 적용되지 않습니다"
      :error="fieldErrors.cancelPolicy"
    >
      <div class="rate-plan-form-radios">
        <label v-for="policy in CANCEL_POLICIES" :key="policy.value" class="rate-plan-form-check">
          <RadioButton v-model="form.cancelPolicy" :value="policy.value" />
          <span>{{ policy.label }}</span>
        </label>
      </div>
    </FormField>

    <FormField
      v-if="isFreeCancel"
      label="무료 취소 기한"
      for-id="rate-plan-free-days"
      required
      :error="fieldErrors.freeCancelDays"
    >
      <div class="rate-plan-form-days">
        <span>체크인</span>
        <InputNumber
          v-model="form.freeCancelDays"
          input-id="rate-plan-free-days"
          :min="0"
          :use-grouping="false"
          :invalid="!!fieldErrors.freeCancelDays"
          class="rate-plan-form-days-input"
        />
        <span>일 전 23:59까지</span>
      </div>
    </FormField>

    <FormField
      label="판매"
      help="끄면 판매 중단입니다. 삭제 기능은 없습니다."
      :error="fieldErrors.onSale"
    >
      <label class="rate-plan-form-check">
        <Checkbox v-model="form.onSale" binary />
        <span>판매</span>
      </label>
    </FormField>
  </FormDialog>
</template>

<style scoped>
.rate-plan-form-row {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.rate-plan-form-rates {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 16px;
}

.rate-plan-form-rate {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.rate-plan-form-rate-label {
  font-size: 13px;
  color: var(--p-pms-text);
}

.rate-plan-form-radios {
  display: flex;
  gap: 24px;
}

.rate-plan-form-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.rate-plan-form-days {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.rate-plan-form-days-input :deep(input) {
  width: 72px;
}
</style>
