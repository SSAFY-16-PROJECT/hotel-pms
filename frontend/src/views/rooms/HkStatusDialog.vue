<!-- ROM-P02 청소 상태 변경 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { findStatus } from '@/common/status'
import { notifySuccess } from '@/common/notify'
import { changeHkStatus } from '@/api/rooms'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  room: { type: Object, default: null },
})

const emit = defineEmits(['saved'])

// 상태 정의 > 호실 청소. 점검 반려는 CLEAN에서만
const OPTIONS = {
  DIRTY: [{ to: 'CLEANING', label: '청소 시작 (CLEANING)' }],
  CLEANING: [{ to: 'CLEAN', label: '청소 완료 (CLEAN)' }],
  CLEAN: [
    { to: 'INSPECTED', label: '점검 완료 (INSPECTED)' },
    { to: 'DIRTY', label: '점검 반려 → 청소 필요 (DIRTY)', reject: true },
  ],
  INSPECTED: [],
}

const DONE_TEXT = {
  CLEANING: '청소 중으로',
  CLEAN: '청소 완료로',
  INSPECTED: '점검 완료로',
  DIRTY: '청소 필요로',
}

const { fieldErrors, banner, handle, clear } = useApiError()
const to = ref(null)
const reason = ref('')
const saving = ref(false)

const options = computed(() => OPTIONS[props.room?.hkStatus] ?? [])
const isReject = computed(() =>
  options.value.some((option) => option.to === to.value && option.reject),
)
const currentLabel = computed(() =>
  props.room ? findStatus('roomClean', props.room.hkStatus).label : '',
)
const submitDisabled = computed(
  () => !to.value || (isReject.value && !reason.value.trim()) || options.value.length === 0,
)

watch(visible, (open) => {
  if (open) {
    clear()
    to.value = options.value[0]?.to ?? null
    reason.value = ''
  }
})

async function save() {
  saving.value = true
  try {
    const body = { to: to.value, reason: isReject.value ? reason.value.trim() : null }
    const result = await changeHkStatus(props.room.id, body)
    notifySuccess(`${result.roomNo}호를 ${DONE_TEXT[result.hkStatus]} 바꿨습니다`)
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
    :title="room ? `${room.roomNo}호 청소 상태` : ''"
    :subtitle="`현재: ${currentLabel}`"
    :saving="saving"
    :submit-disabled="submitDisabled"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
    <Message v-if="options.length === 0" severity="secondary">
      점검 완료 상태에서는 바꿀 상태가 없습니다
    </Message>

    <FormField v-else label="바꿀 상태" required :error="fieldErrors.to">
      <div class="hk-options">
        <label v-for="option in options" :key="option.to" class="hk-option">
          <RadioButton v-model="to" name="hk-status-to" :value="option.to" />
          <span>{{ option.label }}</span>
        </label>
      </div>
    </FormField>

    <FormField
      v-if="isReject"
      label="반려 사유"
      for-id="hk-status-reason"
      required
      :error="fieldErrors.reason"
    >
      <Textarea id="hk-status-reason" v-model="reason" rows="3" maxlength="500" auto-resize fluid />
    </FormField>
  </FormDialog>
</template>

<style scoped>
.hk-options {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.hk-option {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}
</style>
