<!-- HKM-P02 고장 알리기 -->
<script setup>
import { ref, watch } from 'vue'
import Button from 'primevue/button'
import Drawer from 'primevue/drawer'
import Message from 'primevue/message'
import Textarea from 'primevue/textarea'
import { useApiError } from '@/common/composables/useApiError'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { reportIssue } from '@/api/housekeeping'
import { isNetworkError } from './hkFormat'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  task: { type: Object, default: null },
})

const emit = defineEmits(['saved'])

const { fieldErrors, banner, handle, clear } = useApiError()
const memo = ref('')
const saving = ref(false)
const emptyError = ref('')

watch(visible, (open) => {
  if (open) {
    clear()
    memo.value = ''
    emptyError.value = ''
  }
})

async function send() {
  if (!memo.value.trim()) {
    emptyError.value = '내용을 입력하십시오'
    return
  }
  emptyError.value = ''
  saving.value = true
  try {
    await reportIssue(props.task.roomId, memo.value.trim())
    notifySuccess('호실 메모에 남겼습니다')
    visible.value = false
    emit('saved')
  } catch (error) {
    if (isNetworkError(error)) {
      notifyWarn('연결이 끊겼습니다. 다시 누르십시오.')
    } else {
      handle(error)
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Drawer
    v-model:visible="visible"
    position="bottom"
    :show-close-icon="false"
    :style="{ height: 'auto' }"
  >
    <template #header>
      <span v-if="task" class="sheet-title">{{ task.roomNo }} 고장 알리기</span>
    </template>
    <form class="issue-form" novalidate @submit.prevent="send">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <label for="hk-issue-memo" class="issue-label"
        >내용 <span class="issue-required">*</span></label
      >
      <Textarea
        id="hk-issue-memo"
        v-model="memo"
        rows="3"
        maxlength="200"
        auto-resize
        fluid
        placeholder="예: 욕실 배수가 느림"
      />
      <small v-if="emptyError || fieldErrors.memo" class="issue-error">
        {{ emptyError || fieldErrors.memo }}
      </small>
      <Button type="submit" label="보내기" fluid :loading="saving" />
      <Button type="button" label="취소" text fluid :disabled="saving" @click="visible = false" />
    </form>
  </Drawer>
</template>

<style scoped>
.sheet-title {
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.issue-form {
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.issue-label {
  font-size: 14px;
  color: var(--p-pms-text);
}

.issue-required {
  color: var(--p-pms-danger);
}

.issue-error {
  font-size: 13px;
  color: var(--p-pms-danger);
}

.issue-form :deep(.p-button) {
  min-height: 48px;
}
</style>
