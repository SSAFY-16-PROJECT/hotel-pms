<!-- SAL-P01 요금 변경 (일괄) -->
<script setup>
import { computed, ref, watch } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import InputNumber from 'primevue/inputnumber'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Select from 'primevue/select'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { formatMonthDay } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { applyBulkRates, previewBulkRates } from '@/api/inventory'
import { formatSelection, weekdaysInRange } from './inventoryDates'
import WeekdayChecks from './WeekdayChecks.vue'

const PREVIEW_DELAY_MS = 300
const ALL_PLANS = 'ALL'
const METHODS = [
  { value: 'SET', label: '금액 지정' },
  { value: 'PERCENT', label: '% 올림·내림' },
  { value: 'AMOUNT', label: '원 올림·내림' },
]

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  roomType: { type: Object, default: null },
  ratePlans: { type: Array, required: true },
  range: { type: Object, default: null },
  ratePlanId: { type: Number, default: null },
})

const emit = defineEmits(['saved'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const form = ref({ weekdays: [], ratePlanId: ALL_PLANS, method: 'SET', value: null })
const preview = ref(null)
const previewing = ref(false)
const saving = ref(false)
let previewTimer = null
let previewSeq = 0

const weekdayOptions = computed(() =>
  props.range ? weekdaysInRange(props.range.from, props.range.to) : [],
)
const planOptions = computed(() => [
  { value: ALL_PLANS, label: `전체 (${props.ratePlans.map((plan) => plan.nameKo).join(', ')})` },
  ...props.ratePlans.map((plan) => ({ value: plan.id, label: plan.nameKo })),
])
const canSave = computed(
  () => !previewing.value && preview.value !== null && preview.value.count > 0,
)
const submitLabel = computed(() => `${preview.value?.count ?? 0}건 저장`)

function emptyForm() {
  return {
    weekdays: weekdayOptions.value.map((weekday) => weekday.code),
    ratePlanId: props.ratePlanId ?? ALL_PLANS,
    method: 'SET',
    value: null,
  }
}

watch(visible, (open) => {
  clearTimeout(previewTimer)
  if (!open) {
    return
  }
  clear()
  preview.value = null
  form.value = emptyForm()
})

watch(
  form,
  () => {
    if (visible.value) {
      schedulePreview()
    }
  },
  { deep: true },
)

watch(
  () => form.value.method,
  () => {
    form.value.value = null
  },
)

function requestBody() {
  const value = form.value
  return {
    roomTypeId: props.roomType.id,
    from: props.range.from,
    to: props.range.to,
    weekdays: value.weekdays,
    ratePlanIds: value.ratePlanId === ALL_PLANS ? [] : [value.ratePlanId],
    method: value.method,
    amount: value.method === 'PERCENT' ? null : value.value,
    rate: value.method === 'PERCENT' ? value.value / 100 : null,
  }
}

function validate() {
  const errors = {}
  if (form.value.weekdays.length === 0) {
    errors.weekdays = '요일을 하나 이상 고르십시오'
  }
  if (form.value.value === null) {
    errors.value = '값을 입력하십시오'
  }
  return errors
}

function schedulePreview() {
  clearTimeout(previewTimer)
  previewSeq += 1
  preview.value = null
  clear()
  const errors = validate()
  if (Object.keys(errors).length > 0) {
    fieldErrors.value = errors.weekdays ? { weekdays: errors.weekdays } : {}
    previewing.value = false
    return
  }
  previewing.value = true
  const seq = previewSeq
  previewTimer = setTimeout(() => loadPreview(seq), PREVIEW_DELAY_MS)
}

async function loadPreview(seq) {
  try {
    const result = await previewBulkRates(requestBody())
    if (seq === previewSeq) {
      preview.value = result
    }
  } catch (error) {
    if (seq === previewSeq) {
      showError(error)
    }
  } finally {
    if (seq === previewSeq) {
      previewing.value = false
    }
  }
}

function showError(error) {
  handle(error)
  const body = error.response?.data
  if (body?.code === 'S011') {
    banner.value = null
    fieldErrors.value = { value: body.message }
  }
  if (fieldErrors.value.amount || fieldErrors.value.rate) {
    fieldErrors.value = { value: fieldErrors.value.amount ?? fieldErrors.value.rate }
  }
}

async function confirmSkipPast() {
  const skipped = preview.value.skippedPastDates.length
  if (skipped === 0) {
    return true
  }
  return confirmAction({
    header: '지난 날짜 제외',
    message: `지난 날짜 ${skipped}일을 빼고 저장하시겠습니까?`,
    acceptLabel: '저장',
    severity: 'primary',
  })
}

async function save() {
  const errors = validate()
  if (Object.keys(errors).length > 0) {
    fieldErrors.value = errors
    return
  }
  if (saving.value || !canSave.value || !(await confirmSkipPast())) {
    return
  }
  saving.value = true
  try {
    const result = await applyBulkRates(requestBody())
    notifySuccess(`요금 ${result.updatedCount}건을 바꿨습니다. StayLink로 전송합니다.`)
    emit('saved')
    visible.value = false
  } catch (error) {
    showError(error)
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <FormDialog
    v-model:visible="visible"
    :title="`${roomType?.code ?? ''} 요금 변경`"
    :subtitle="range ? formatSelection(range.from, range.to) : ''"
    :submit-label="submitLabel"
    :submit-disabled="!canSave"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField label="요일" :error="fieldErrors.weekdays">
      <WeekdayChecks
        v-model="form.weekdays"
        :options="weekdayOptions"
        :invalid="!!fieldErrors.weekdays"
      />
    </FormField>

    <FormField label="요금제" for-id="rate-bulk-plan" required>
      <Select
        v-model="form.ratePlanId"
        input-id="rate-bulk-plan"
        :options="planOptions"
        option-label="label"
        option-value="value"
        fluid
      />
    </FormField>

    <FormField label="방식" required>
      <div class="rate-bulk-radios">
        <label v-for="method in METHODS" :key="method.value" class="rate-bulk-check">
          <RadioButton v-model="form.method" :value="method.value" />
          <span>{{ method.label }}</span>
        </label>
      </div>
    </FormField>

    <FormField
      label="값"
      for-id="rate-bulk-value"
      required
      :help="
        form.method === 'PERCENT'
          ? '결과는 천 원 단위로 반올림합니다. 내리려면 앞에 -를 붙입니다.'
          : form.method === 'AMOUNT'
            ? '내리려면 앞에 -를 붙입니다'
            : ''
      "
      :error="fieldErrors.value"
    >
      <InputNumber
        v-if="form.method === 'PERCENT'"
        v-model="form.value"
        input-id="rate-bulk-value"
        suffix=" %"
        :min="-99"
        :max="1000"
        :max-fraction-digits="1"
        :invalid="!!fieldErrors.value"
        class="rate-bulk-value"
        @input="form.value = $event.value"
      />
      <InputNumber
        v-else
        v-model="form.value"
        input-id="rate-bulk-value"
        suffix="원"
        :min="form.method === 'SET' ? 1 : null"
        :invalid="!!fieldErrors.value"
        class="rate-bulk-value"
        @input="form.value = $event.value"
      />
    </FormField>

    <div class="rate-bulk-preview">
      <div class="rate-bulk-preview-title">
        미리보기
        <span v-if="previewing" class="rate-bulk-muted">불러오는 중</span>
        <span v-else-if="preview" class="rate-bulk-muted tabular-nums">{{ preview.count }}건</span>
      </div>
      <DataTable
        :value="preview?.rows ?? []"
        size="small"
        scrollable
        scroll-height="220px"
        class="rate-bulk-table"
      >
        <template #empty>
          {{ preview ? '바뀌는 요금이 없습니다' : '값을 입력하면 바뀔 요금을 보여 줍니다' }}
        </template>
        <Column header="날짜">
          <template #body="{ data }">{{ formatMonthDay(data.date) }}</template>
        </Column>
        <Column field="ratePlanName" header="요금제" />
        <Column header="현재" class="rate-bulk-number">
          <template #body="{ data }"><MoneyText :value="data.currentAmount" /></template>
        </Column>
        <Column header="변경" class="rate-bulk-number">
          <template #body="{ data }">
            <MoneyText :value="data.newAmount" class="rate-bulk-new" />
          </template>
        </Column>
      </DataTable>
    </div>
  </FormDialog>
</template>

<style scoped>
.rate-bulk-radios {
  display: flex;
  gap: 24px;
}

.rate-bulk-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.rate-bulk-value :deep(input) {
  width: 180px;
}

.rate-bulk-preview-title {
  margin-bottom: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.rate-bulk-muted {
  margin-left: 4px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.rate-bulk-table :deep(.rate-bulk-number) {
  text-align: right;
}

.rate-bulk-new {
  font-weight: 600;
  color: var(--p-pms-strong);
}
</style>
