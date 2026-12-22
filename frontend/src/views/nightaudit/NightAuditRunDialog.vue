<script setup>
import { ref } from 'vue'
import Button from 'primevue/button'
import Dialog from 'primevue/dialog'
import { formatMonthDay } from '@/common/format'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { runNightAudit } from '@/api/nightAudit'
import { occupancyText, planRows } from './nightAuditFormat'

const visible = defineModel('visible', { type: Boolean, default: false })
const props = defineProps({
  status: { type: Object, required: true },
})
const emit = defineEmits(['done', 'stopped'])

const running = ref(false)

async function run() {
  running.value = true
  try {
    const result = await runNightAudit({
      businessDate: props.status.businessDate,
      noShowReservationIds: props.status.arrivals.map((arrival) => arrival.reservationId),
    })
    notifySuccess(`영업일 ${formatMonthDay(result.newBusinessDate)}가 시작되었습니다`)
    emit('done', result)
  } catch (error) {
    if (!error.handled) {
      notifyWarn(error.response?.data?.message ?? '일 마감을 실행하지 못했습니다')
    }
    emit('stopped')
  } finally {
    running.value = false
    visible.value = false
  }
}
</script>

<template>
  <Dialog
    v-model:visible="visible"
    modal
    :header="`영업일 ${formatMonthDay(status.businessDate)}을 마감하시겠습니까?`"
    :closable="!running"
    :close-on-escape="!running"
    :style="{ width: '440px' }"
  >
    <p class="run-warning">마감하면 되돌릴 수 없습니다.</p>
    <dl class="run-summary">
      <div v-for="row in planRows(status.plan)" :key="row.label" class="run-row">
        <dt>{{ row.label }}</dt>
        <dd class="tabular-nums">{{ row.value }}</dd>
      </div>
      <div class="run-row">
        <dt>예상 점유율</dt>
        <dd class="tabular-nums">{{ occupancyText(status.plan) }}</dd>
      </div>
      <div class="run-row">
        <dt>새 영업일</dt>
        <dd class="tabular-nums">{{ formatMonthDay(status.nextBusinessDate) }}</dd>
      </div>
    </dl>
    <template #footer>
      <Button label="취소" text autofocus :disabled="running" @click="visible = false" />
      <Button label="일 마감 실행" severity="danger" :loading="running" @click="run" />
    </template>
  </Dialog>
</template>

<style scoped>
.run-warning {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.run-summary {
  margin: 0;
}

.run-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 8px 0;
  border-bottom: 1px solid var(--p-pms-line-row);
  font-size: 14px;
}

.run-row dt {
  color: var(--p-pms-muted);
}

.run-row dd {
  margin: 0;
  color: var(--p-pms-strong);
}
</style>
