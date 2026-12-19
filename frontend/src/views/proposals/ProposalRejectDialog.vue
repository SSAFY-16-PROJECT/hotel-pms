<!-- AI-P01 거절 사유 -->
<script setup>
import { ref, watch } from 'vue'
import RadioButton from 'primevue/radiobutton'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { rejectProposals } from '@/api/proposals'
import { KIND_LABEL, REJECT_REASONS } from './proposalFormat'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  ids: { type: Array, required: true },
  kind: { type: String, required: true },
})

const emit = defineEmits(['rejected'])

const { fieldErrors, handle, clear } = useApiError()
const reason = ref(null)
const memo = ref('')
const saving = ref(false)

watch(visible, (open) => {
  if (open) {
    clear()
    reason.value = null
    memo.value = ''
  }
})

function validate() {
  const errors = {}
  if (!reason.value) {
    errors.reason = '사유를 고르십시오'
  }
  if (reason.value === 'OTHER' && !memo.value.trim()) {
    errors.memo = '기타 사유를 입력하십시오'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function submit() {
  if (!validate()) {
    return
  }
  saving.value = true
  try {
    const result = await rejectProposals({
      ids: props.ids,
      reason: reason.value,
      memo: memo.value.trim() || null,
    })
    if (result.skipped.length > 0) {
      notifyWarn(`${result.rejectedCount}건을 거절했습니다. ${result.skipped.length}건은 이미 처리되었거나 만료되었습니다.`)
    } else {
      notifySuccess(`${result.rejectedCount}건을 거절했습니다`)
    }
    visible.value = false
    emit('rejected', result)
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
    title="제안 거절"
    :subtitle="`${KIND_LABEL[kind]} ${ids.length}건`"
    submit-label="거절"
    :saving="saving"
    @submit="submit"
  >
    <FormField label="사유" required :error="fieldErrors.reason">
      <div class="reject-reasons">
        <label v-for="item in REJECT_REASONS" :key="item.value" class="reject-reason">
          <RadioButton v-model="reason" :value="item.value" name="reject-reason" />
          {{ item.label }}
        </label>
      </div>
    </FormField>
    <FormField label="메모" :required="reason === 'OTHER'" :error="fieldErrors.memo">
      <Textarea v-model="memo" rows="3" maxlength="500" auto-resize fluid />
    </FormField>
  </FormDialog>
</template>

<style scoped>
.reject-reasons {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.reject-reason {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}
</style>
