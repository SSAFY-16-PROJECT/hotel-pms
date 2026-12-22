<!-- SAL-P02 판매 중지 설정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { updateStopSell } from '@/api/inventory'
import { formatSelection, weekdaysInRange } from './inventoryDates'
import WeekdayChecks from './WeekdayChecks.vue'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  roomType: { type: Object, default: null },
  range: { type: Object, default: null },
  stopped: { type: Boolean, default: false },
})

const emit = defineEmits(['saved'])

const { fieldErrors, banner, handle, clear } = useApiError()

const form = ref({ stopSell: true, weekdays: [] })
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
    stopSell: !props.stopped,
    weekdays: weekdayOptions.value.map((weekday) => weekday.code),
  }
})

async function save() {
  clear()
  if (form.value.weekdays.length === 0) {
    fieldErrors.value = { weekdays: '요일을 하나 이상 고르십시오' }
    return
  }
  if (saving.value) {
    return
  }
  saving.value = true
  try {
    const result = await updateStopSell({
      roomTypeId: props.roomType.id,
      from: props.range.from,
      to: props.range.to,
      weekdays: form.value.weekdays,
      stopSell: form.value.stopSell,
    })
    const action = form.value.stopSell ? '설정' : '해제'
    if (result.updatedDates > 0) {
      notifySuccess(`판매 중지 ${result.updatedDates}일을 ${action}했습니다`)
    } else {
      notifyWarn(`이미 판매 중지가 ${action}되어 있어 바뀐 날짜가 없습니다`)
    }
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
    :title="`${roomType?.code ?? ''} 판매 중지`"
    :subtitle="range ? formatSelection(range.from, range.to) : ''"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <FormField label="설정" required>
      <div class="stop-sell-radios">
        <label class="stop-sell-check">
          <RadioButton v-model="form.stopSell" :value="true" />
          <span>판매 중지 켜기</span>
        </label>
        <label class="stop-sell-check">
          <RadioButton v-model="form.stopSell" :value="false" />
          <span>판매 중지 끄기</span>
        </label>
      </div>
    </FormField>

    <FormField label="요일" :error="fieldErrors.weekdays">
      <WeekdayChecks
        v-model="form.weekdays"
        :options="weekdayOptions"
        :invalid="!!fieldErrors.weekdays"
      />
    </FormField>

    <p class="stop-sell-note">StayLink에도 판매 중지를 보냅니다. 이미 받은 예약은 그대로입니다.</p>
  </FormDialog>
</template>

<style scoped>
.stop-sell-radios {
  display: flex;
  gap: 24px;
}

.stop-sell-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.stop-sell-note {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}
</style>
