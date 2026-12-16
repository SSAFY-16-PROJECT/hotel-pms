<!-- SAL-P04 객실 타입 등록·수정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Checkbox from 'primevue/checkbox'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { notifySuccess } from '@/common/notify'
import { createRoomType, updateRoomType } from '@/api/roomTypes'
import { nonRefundableAmount, percentToRate, rateToPercent } from './productFormat'

const CODE_PATTERN = /^[A-Z0-9]{1,10}$/
const DEFAULT_OVERBOOK_PERCENT = 5

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  roomType: { type: Object, default: null },
  ratePlans: { type: Array, required: true },
})

const emit = defineEmits(['saved', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const form = ref(emptyForm())
const saving = ref(false)
const editedPlanIds = new Set()

const isEdit = computed(() => props.roomType !== null)
const sourcePlanId = computed(
  () => props.ratePlans.find((plan) => plan.cancelPolicy === 'FREE_CANCEL')?.id ?? null,
)

function emptyForm() {
  return {
    code: '',
    nameKo: '',
    nameEn: '',
    rank: null,
    baseOccupancy: null,
    maxOccupancy: null,
    overbookPercent: DEFAULT_OVERBOOK_PERCENT,
    description: '',
    onSale: true,
    baseRates: Object.fromEntries(props.ratePlans.map((plan) => [plan.id, null])),
  }
}

function fillForm(type) {
  form.value = type
    ? {
        code: type.code,
        nameKo: type.nameKo,
        nameEn: type.nameEn,
        rank: type.rank,
        baseOccupancy: type.baseOccupancy,
        maxOccupancy: type.maxOccupancy,
        overbookPercent: rateToPercent(type.overbookRate),
        description: type.description ?? '',
        onSale: type.onSale,
        baseRates: {},
      }
    : emptyForm()
}

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  editedPlanIds.clear()
  fillForm(props.roomType)
})

watch(
  () => props.roomType,
  (type) => {
    if (visible.value && type) {
      fillForm(type)
    }
  },
)

function setBaseRate(plan, amount) {
  form.value.baseRates[plan.id] = amount
  if (plan.id !== sourcePlanId.value) {
    editedPlanIds.add(plan.id)
    return
  }
  for (const other of props.ratePlans) {
    if (other.cancelPolicy === 'NON_REFUNDABLE' && !editedPlanIds.has(other.id)) {
      form.value.baseRates[other.id] = nonRefundableAmount(amount)
    }
  }
}

function validate() {
  const errors = {}
  const value = form.value
  if (!isEdit.value && !CODE_PATTERN.test(value.code)) {
    errors.code = value.code
      ? '코드는 영문 대문자와 숫자 10자 이내로 입력하십시오'
      : '코드를 입력하십시오'
  }
  if (!value.nameKo.trim()) {
    errors.nameKo = '한글 이름을 입력하십시오'
  }
  if (!value.nameEn.trim()) {
    errors.nameEn = '영문 이름을 입력하십시오'
  }
  if (value.rank === null || value.rank < 1) {
    errors.rank = '순위는 1 이상이어야 합니다'
  }
  if (value.baseOccupancy === null || value.baseOccupancy < 1) {
    errors.baseOccupancy = '기준 인원은 1 이상이어야 합니다'
  }
  if (value.maxOccupancy === null || value.maxOccupancy < 1) {
    errors.maxOccupancy = '최대 인원은 1 이상이어야 합니다'
  } else if (value.baseOccupancy !== null && value.maxOccupancy < value.baseOccupancy) {
    errors.maxOccupancy = '최대 인원은 기준 인원보다 작을 수 없습니다'
  }
  if (value.overbookPercent === null || value.overbookPercent >= 100) {
    errors.overbookRate = '오버부킹 허용률은 0 이상 100 미만이어야 합니다'
  }
  if (!isEdit.value && props.ratePlans.some((plan) => !(value.baseRates[plan.id] > 0))) {
    errors.baseRates = '요금제마다 0보다 큰 기본 요금을 입력하십시오'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function confirmCloseSale() {
  if (!isEdit.value || !props.roomType.onSale || form.value.onSale) {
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
    rank: value.rank,
    baseOccupancy: value.baseOccupancy,
    maxOccupancy: value.maxOccupancy,
    description: value.description.trim() || null,
    overbookRate: percentToRate(value.overbookPercent),
    onSale: value.onSale,
  }
  saving.value = true
  try {
    if (isEdit.value) {
      await updateRoomType(props.roomType.id, { ...body, version: props.roomType.version })
    } else {
      await createRoomType({
        ...body,
        code: value.code,
        baseRates: props.ratePlans.map((plan) => ({
          ratePlanId: plan.id,
          amount: value.baseRates[plan.id],
        })),
      })
    }
    notifySuccess('객실 타입을 저장했습니다')
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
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
    :title="isEdit ? '객실 타입 수정' : '객실 타입 등록'"
    :subtitle="isEdit ? roomType.code : ''"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField
      label="코드"
      for-id="room-type-code"
      required
      :help="isEdit ? '코드는 등록 후 바꿀 수 없습니다' : '영문 대문자와 숫자 10자 이내'"
      :error="fieldErrors.code"
    >
      <InputText
        id="room-type-code"
        :model-value="form.code"
        maxlength="10"
        :disabled="isEdit"
        :invalid="!!fieldErrors.code"
        fluid
        @update:model-value="form.code = $event.toUpperCase()"
      />
    </FormField>

    <div class="room-type-form-row">
      <FormField label="한글 이름" for-id="room-type-name-ko" required :error="fieldErrors.nameKo">
        <InputText
          id="room-type-name-ko"
          v-model="form.nameKo"
          maxlength="50"
          :invalid="!!fieldErrors.nameKo"
          fluid
        />
      </FormField>
      <FormField label="영문 이름" for-id="room-type-name-en" required :error="fieldErrors.nameEn">
        <InputText
          id="room-type-name-en"
          v-model="form.nameEn"
          maxlength="50"
          :invalid="!!fieldErrors.nameEn"
          fluid
        />
      </FormField>
    </div>

    <div class="room-type-form-row">
      <FormField
        label="기준 인원"
        for-id="room-type-base"
        required
        help="표시용"
        :error="fieldErrors.baseOccupancy"
      >
        <InputNumber
          v-model="form.baseOccupancy"
          input-id="room-type-base"
          :min="1"
          :use-grouping="false"
          :invalid="!!fieldErrors.baseOccupancy"
          fluid
        />
      </FormField>
      <FormField
        label="최대 인원"
        for-id="room-type-max"
        required
        help="성인 + 아동"
        :error="fieldErrors.maxOccupancy"
      >
        <InputNumber
          v-model="form.maxOccupancy"
          input-id="room-type-max"
          :min="1"
          :use-grouping="false"
          :invalid="!!fieldErrors.maxOccupancy"
          fluid
        />
      </FormField>
    </div>

    <div class="room-type-form-row">
      <FormField
        label="오버부킹 허용률"
        for-id="room-type-overbook"
        required
        help="OTA 재고에만 적용"
        :error="fieldErrors.overbookRate"
      >
        <InputNumber
          v-model="form.overbookPercent"
          input-id="room-type-overbook"
          suffix="%"
          :min="0"
          :max="99.9"
          :max-fraction-digits="1"
          :invalid="!!fieldErrors.overbookRate"
          fluid
        />
      </FormField>
      <FormField
        label="순위"
        for-id="room-type-rank"
        required
        help="클수록 상위 타입"
        :error="fieldErrors.rank"
      >
        <InputNumber
          v-model="form.rank"
          input-id="room-type-rank"
          :min="1"
          :use-grouping="false"
          :invalid="!!fieldErrors.rank"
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
      <div class="room-type-form-rates">
        <div v-for="plan in ratePlans" :key="plan.id" class="room-type-form-rate">
          <label :for="`room-type-rate-${plan.id}`" class="room-type-form-rate-label">{{
            plan.nameKo
          }}</label>
          <InputNumber
            :model-value="form.baseRates[plan.id]"
            :input-id="`room-type-rate-${plan.id}`"
            :min="1"
            suffix="원"
            :invalid="!!fieldErrors.baseRates"
            fluid
            @update:model-value="setBaseRate(plan, $event)"
          />
        </div>
      </div>
    </FormField>

    <FormField label="설명" for-id="room-type-description" :error="fieldErrors.description">
      <Textarea id="room-type-description" v-model="form.description" rows="2" auto-resize fluid />
    </FormField>

    <FormField
      label="판매"
      help="끄면 판매 중단입니다. 삭제 기능은 없습니다."
      :error="fieldErrors.onSale"
    >
      <label class="room-type-form-check">
        <Checkbox v-model="form.onSale" binary />
        <span>판매</span>
      </label>
    </FormField>
  </FormDialog>
</template>

<style scoped>
.room-type-form-row {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.room-type-form-rates {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 16px;
}

.room-type-form-rate {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.room-type-form-rate-label {
  font-size: 13px;
  color: var(--p-pms-text);
}

.room-type-form-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}
</style>
