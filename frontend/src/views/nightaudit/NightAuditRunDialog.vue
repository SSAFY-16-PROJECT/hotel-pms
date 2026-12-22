<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Dialog from 'primevue/dialog'
import Message from 'primevue/message'
import { formatMonthDay } from '@/common/format'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { runNightAudit } from '@/api/nightAudit'
import { arrivalText, notYetDue, occupancyText, planRows } from './nightAuditFormat'

const visible = defineModel('visible', { type: Boolean, default: false })
const props = defineProps({
  status: { type: Object, required: true },
})
const emit = defineEmits(['done', 'stopped'])

const running = ref(false)
const earlyConfirmed = ref(false)
const waiting = computed(() => notYetDue(props.status))
const needsConfirm = computed(() => props.status.closingEarly || waiting.value.length > 0)

watch(visible, () => {
  earlyConfirmed.value = false
})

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
    <Message v-if="needsConfirm" severity="warn" :closable="false" class="run-early">
      <p v-if="status.closingEarly">
        실제 날짜는 아직 {{ formatMonthDay(status.now) }}입니다. 지금 마감하면 영업일
        {{ formatMonthDay(status.businessDate) }}에 도착하는 손님과 당일 예약을 더 받을 수 없습니다.
      </p>
      <template v-if="waiting.length > 0">
        <p>도착 예정 시각이 지나지 않은 예약이 노쇼로 처리됩니다.</p>
        <ul>
          <li v-for="arrival in waiting" :key="arrival.reservationId" class="tabular-nums">
            {{ arrival.guestName }} · {{ arrivalText(arrival, status.businessDate) }}
          </li>
        </ul>
      </template>
      <label class="run-check">
        <Checkbox v-model="earlyConfirmed" binary :disabled="running" />
        확인했고 지금 마감합니다
      </label>
    </Message>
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
      <Button
        label="일 마감 실행"
        severity="danger"
        :loading="running"
        :disabled="needsConfirm && !earlyConfirmed"
        @click="run"
      />
    </template>
  </Dialog>
</template>

<style scoped>
.run-warning {
  margin: 0 0 12px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.run-early {
  margin-bottom: 12px;
  font-size: 14px;
}

.run-early p {
  margin: 0 0 8px;
}

.run-early ul {
  margin: 0 0 8px;
  padding-left: 20px;
}

.run-check {
  display: flex;
  align-items: center;
  gap: 8px;
  cursor: pointer;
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
