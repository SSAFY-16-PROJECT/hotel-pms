<!-- SAL-P03 최소 숙박 설정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import InputNumber from 'primevue/inputnumber'
import Message from 'primevue/message'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { notifySuccess } from '@/common/notify'
import { updateMinStay } from '@/api/inventory'
import { formatSelection, weekdaysInRange } from './inventoryDates'
import WeekdayChecks from './WeekdayChecks.vue'

const MIN_STAY_MESSAGE = '1박에서 14박 사이로 입력하십시오'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  roomType: { type: Object, default: null },
  range: { type: Object, default: null },
  minStay: { type: Number, default: 1 },
})

const emit = defineEmits(['saved'])

const { fieldErrors, banner, handle, clear } = useApiError()

const form = ref({ minStay: 1, weekdays: [] })
const saving = ref(false)

const weekdayOptions = computed(() =>
  props.range ? weekdaysInRange(props.range.from, props.range.to) : [],
)

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  form.value = {
    minStay: props.minStay,
    weekdays: weekdayOptions.value.map((weekday) => weekday.code),
  }
})

function validate() {
  const errors = {}
  const minStay = form.value.minStay
  if (minStay === null || minStay < 1 || minStay > 14) {
    errors.minStay = MIN_STAY_MESSAGE
  }
  if (form.value.weekdays.length === 0) {
    errors.weekdays = '요일을 하나 이상 고르십시오'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function save() {
  clear()
  if (saving.value || !validate()) {
    return
  }
  saving.value = true
  try {
    await updateMinStay({
      roomTypeId: props.roomType.id,
      from: props.range.from,
      to: props.range.to,
      weekdays: form.value.weekdays,
      minStay: form.value.minStay,
    })
    notifySuccess(`최소 숙박을 ${form.value.minStay}박으로 설정했습니다`)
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
    :title="`${roomType?.code ?? ''} 최소 숙박`"
    :subtitle="range ? formatSelection(range.from, range.to) : ''"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField
      label="최소 숙박"
      for-id="min-stay-value"
      required
      help="그 날짜에 도착(체크인)하는 예약에만 적용됩니다"
      :error="fieldErrors.minStay"
    >
      <div class="min-stay-input">
        <InputNumber
          v-model="form.minStay"
          input-id="min-stay-value"
          :use-grouping="false"
          :invalid="!!fieldErrors.minStay"
          class="min-stay-number"
        />
        <span>박</span>
      </div>
    </FormField>

    <FormField label="요일" :error="fieldErrors.weekdays">
      <WeekdayChecks
        v-model="form.weekdays"
        :options="weekdayOptions"
        :invalid="!!fieldErrors.weekdays"
      />
    </FormField>
  </FormDialog>
</template>

<style scoped>
.min-stay-input {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.min-stay-number :deep(input) {
  width: 72px;
}
</style>
