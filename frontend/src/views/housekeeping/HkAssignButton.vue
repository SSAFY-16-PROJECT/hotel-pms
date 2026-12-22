<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import ProgressBar from 'primevue/progressbar'
import Toast from 'primevue/toast'
import { useToast } from 'primevue/usetoast'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { createHkAssignProposals } from '@/api/hkAssignments'

const TOAST_GROUP = 'hk-assign'
const DONE_TEXT = '청소 배정 제안이 승인함에 있습니다'

const props = defineProps({
  unassignedCount: { type: Number, default: 0 },
  housekeeperCount: { type: Number, default: 0 },
})

const router = useRouter()
const toast = useToast()
const running = ref(false)
let mounted = false

const blockedText = computed(() => {
  if (props.unassignedCount === 0) {
    return '오늘 미배정 청소 작업이 없습니다'
  }
  return props.housekeeperCount === 0 ? '사용 중인 하우스키핑 계정이 없습니다' : null
})

onMounted(() => {
  mounted = true
})
onBeforeUnmount(() => {
  mounted = false
})

async function run() {
  running.value = true
  try {
    showResult(await createHkAssignProposals())
  } catch (error) {
    if (!error.handled && error.response?.data?.message) {
      notifyWarn(error.response.data.message)
    }
  } finally {
    running.value = false
  }
}

function showResult(result) {
  if (!mounted) {
    notifySuccess(DONE_TEXT)
    return
  }
  toast.add({
    group: TOAST_GROUP,
    severity: 'info',
    summary: DONE_TEXT,
    detail: result.memoSummarized ? '' : '일부 객실 메모는 요약하지 못했습니다.',
    batchId: result.batchId,
  })
}

function openInbox(message, close) {
  close()
  router.push({ path: '/proposals', query: { kind: 'HK_ASSIGN', batchId: message.batchId } })
}
</script>

<template>
  <span v-tooltip.bottom="blockedText" class="hk-assign">
    <Button
      label="청소 배정 제안"
      severity="secondary"
      outlined
      :loading="running"
      :disabled="blockedText !== null || running"
      @click="run"
    />
  </span>

  <Teleport to="body">
    <div v-if="running" class="hk-assign-progress" role="status">
      <span>제안을 만들고 있습니다</span>
      <ProgressBar mode="indeterminate" class="hk-assign-bar" />
    </div>
  </Teleport>

  <Toast :group="TOAST_GROUP" position="top-right">
    <template #container="{ message, closeCallback }">
      <div class="hk-assign-toast">
        <strong>{{ message.summary }}</strong>
        <p v-if="message.detail">{{ message.detail }}</p>
        <div class="hk-assign-actions">
          <Button label="닫기" text size="small" @click="closeCallback" />
          <Button label="승인함 열기" size="small" @click="openInbox(message, closeCallback)" />
        </div>
      </div>
    </template>
  </Toast>
</template>

<style scoped>
.hk-assign-progress {
  position: fixed;
  right: 24px;
  bottom: 24px;
  z-index: 1100;
  display: flex;
  flex-direction: column;
  gap: 8px;
  width: 280px;
  padding: 12px 16px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: var(--p-border-radius-md);
  background: var(--p-surface-0);
  font-size: 13px;
  color: var(--p-pms-text);
}

.hk-assign-bar {
  height: 4px;
}

.hk-assign-toast {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 16px;
}

.hk-assign-toast p {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.hk-assign-actions {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
}
</style>
