<!-- FRT-01 (2) 오늘 도착 자동 배정 N: 제안을 만들어 승인함에 넣는다(UC-21) -->
<script setup>
import { onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import ProgressBar from 'primevue/progressbar'
import Toast from 'primevue/toast'
import { useToast } from 'primevue/usetoast'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { createRoomAssignProposals } from '@/api/roomAssignments'

const TOAST_GROUP = 'auto-assign'

// 둘 다 OP-01 요약 값: unassignedArrivals, pendingRoomAssignProposals
const props = defineProps({
  unassignedCount: { type: Number, default: 0 },
  pendingCount: { type: Number, default: 0 },
})
const emit = defineEmits(['done'])

const router = useRouter()
const toast = useToast()
const { confirmAction } = useConfirmAction()
const running = ref(false)
let mounted = false

onMounted(() => {
  mounted = true
})
onBeforeUnmount(() => {
  mounted = false
})

async function run() {
  const pending = props.pendingCount
  if (pending > 0) {
    const isConfirmed = await confirmAction({
      header: '오늘 도착 자동 배정',
      message: `기존 제안 ${pending}건은 만료되고 새로 만듭니다.`,
      acceptLabel: '새로 만들기',
      severity: 'primary',
    })
    if (!isConfirmed) {
      return
    }
  }
  running.value = true
  try {
    showResult(await createRoomAssignProposals())
    emit('done')
  } catch (error) {
    if (!error.handled && error.response?.data?.message) {
      notifyWarn(error.response.data.message)
    }
  } finally {
    running.value = false
  }
}

// 화면을 떠났으면 버튼 없는 공통 알림으로
function showResult(result) {
  const summary = `${result.createdCount}건 제안이 승인함에 있습니다`
  const details = []
  if (result.unassignable.length > 0) {
    details.push(`후보 호실이 없는 예약 ${result.unassignable.length}건은 직접 배정하십시오.`)
  }
  if (!result.preferenceParsed) {
    details.push('일부 요청은 해석하지 못해 조건만 반영했습니다.')
  }
  if (!mounted) {
    notifySuccess(summary)
    return
  }
  toast.add({
    group: TOAST_GROUP,
    severity: 'info',
    summary,
    detail: details.join(' '),
    batchId: result.batchId,
  })
}

function openInbox(message, close) {
  close()
  router.push({ path: '/proposals', query: { kind: 'ROOM_ASSIGN', batchId: message.batchId } })
}
</script>

<template>
  <span
    v-tooltip.bottom="props.unassignedCount ? null : '미배정 도착 예약이 없습니다'"
    class="auto-assign"
  >
    <Button
      :label="`오늘 도착 자동 배정 ${props.unassignedCount}`"
      severity="secondary"
      outlined
      :loading="running"
      :disabled="!props.unassignedCount || running"
      @click="run"
    />
  </span>

  <Teleport to="body">
    <div v-if="running" class="auto-assign-progress" role="status">
      <span>제안을 만들고 있습니다</span>
      <ProgressBar mode="indeterminate" class="auto-assign-bar" />
    </div>
  </Teleport>

  <Toast :group="TOAST_GROUP" position="top-right">
    <template #container="{ message, closeCallback }">
      <div class="auto-assign-toast">
        <strong>{{ message.summary }}</strong>
        <p v-if="message.detail">{{ message.detail }}</p>
        <div class="auto-assign-actions">
          <Button label="닫기" text size="small" @click="closeCallback" />
          <Button label="승인함 열기" size="small" @click="openInbox(message, closeCallback)" />
        </div>
      </div>
    </template>
  </Toast>
</template>

<style scoped>
.auto-assign-progress {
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

.auto-assign-bar {
  height: 4px;
}

.auto-assign-toast {
  display: flex;
  flex-direction: column;
  gap: 8px;
  padding: 12px 16px;
}

.auto-assign-toast p {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.auto-assign-actions {
  display: flex;
  justify-content: flex-end;
  gap: 4px;
}
</style>
