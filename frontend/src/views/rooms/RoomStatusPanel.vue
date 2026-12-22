<!-- ROM-01 (12)~(14) 상세 패널 -->
<script setup>
import { computed } from 'vue'
import Button from 'primevue/button'
import { EMPTY, formatShortDate, formatTime } from '@/common/format'
import { findStatus } from '@/common/status'
import { featureLabels } from './roomFeatures'
import { arrivalRiskText, lateDepartureText, tileLabel } from './roomStatusFormat'

const props = defineProps({
  room: { type: Object, default: null },
  asOf: { type: String, default: null },
})

const emit = defineEmits(['outOfOrder', 'hkStatus'])

const isOutOfOrderToday = computed(() => props.room?.statusCode === 'OOO')
const outOfOrderText = computed(() => {
  const outOfOrder = props.room?.outOfOrder
  if (!outOfOrder) {
    return ''
  }
  const period = `${formatShortDate(outOfOrder.startDate)}–${formatShortDate(outOfOrder.endDate)}`
  return `${period} · ${outOfOrder.reason}`
})
const taskText = computed(() => {
  const task = props.room?.task
  if (!task) {
    return EMPTY
  }
  const type = findStatus('housekeepingTaskType', task.taskType).label
  const status = findStatus('housekeepingTask', task.status).label
  const started = task.startedAt ? ` · ${formatTime(task.startedAt)}~` : ''
  return `${type} · ${status}${started}`
})
const risk = computed(() => (props.room ? arrivalRiskText(props.room, props.asOf) : ''))
const late = computed(() => (props.room ? lateDepartureText(props.room, props.asOf) : ''))
</script>

<template>
  <aside class="status-panel">
    <p v-if="!room" class="panel-empty">호실을 고르십시오</p>
    <template v-else>
      <header class="panel-header">
        <h2 class="panel-title">{{ room.roomNo }}호</h2>
        <span class="panel-sub">{{ room.roomTypeCode }} · {{ room.floor }}층</span>
      </header>

      <dl class="panel-rows">
        <dt>상태</dt>
        <dd>
          {{ tileLabel(room) }}
          <span class="is-muted">{{ room.statusCode }}</span>
        </dd>
        <template v-if="room.outOfOrder">
          <dt>고장</dt>
          <dd :class="{ 'is-warn': isOutOfOrderToday }">{{ outOfOrderText }}</dd>
        </template>
        <dt>오늘 도착</dt>
        <dd>
          <template v-if="room.arrival">
            <RouterLink :to="`/reservations/${room.arrival.reservationNo}`" class="panel-link">{{
              room.arrival.guestName ?? EMPTY
            }}</RouterLink>
            · {{ formatTime(room.arrival.arrivalAt) }}
            <span v-if="!room.arrival.eta" class="is-muted">(도착 시각 미정)</span>
          </template>
          <template v-else>{{ EMPTY }}</template>
        </dd>
        <template v-if="room.inHouse">
          <dt>투숙 중</dt>
          <dd>
            <RouterLink :to="`/reservations/${room.inHouse.reservationNo}`" class="panel-link">{{
              room.inHouse.guestName ?? EMPTY
            }}</RouterLink>
            · {{ formatShortDate(room.inHouse.checkOutDate) }}
            퇴실
          </dd>
        </template>
        <dt>청소</dt>
        <dd>{{ taskText }}</dd>
        <dt>담당</dt>
        <dd>{{ room.task?.assigneeName ?? (room.task ? '미배정' : EMPTY) }}</dd>
        <dt>특징</dt>
        <dd>{{ room.features.length > 0 ? featureLabels(room.features) : EMPTY }}</dd>
        <dt>메모</dt>
        <dd class="panel-memo">{{ room.memo || EMPTY }}</dd>
      </dl>

      <p v-if="risk" class="panel-risk">{{ risk }}</p>
      <p v-if="late" class="panel-risk">{{ late }}</p>

      <footer class="panel-actions">
        <Button
          :label="room.outOfOrder ? '고장 해제' : '고장 등록'"
          severity="danger"
          outlined
          size="small"
          @click="emit('outOfOrder', room)"
        />
        <span v-tooltip.top="isOutOfOrderToday ? '고장 기간에는 청소 상태를 바꾸지 않습니다' : ''">
          <Button
            label="청소 상태 변경"
            severity="secondary"
            size="small"
            :disabled="isOutOfOrderToday"
            @click="emit('hkStatus', room)"
          />
        </span>
      </footer>
    </template>
  </aside>
</template>

<style scoped>
.status-panel {
  display: flex;
  flex-direction: column;
  gap: 16px;
  width: 320px;
  flex-shrink: 0;
  padding: 16px;
  border-left: 1px solid var(--p-pms-line-section);
  background: var(--p-surface-0);
}

.panel-empty {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.panel-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.panel-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.panel-sub {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.panel-rows {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 8px;
  margin: 0;
  font-size: 13px;
}

.panel-rows dt {
  color: var(--p-pms-muted);
}

.panel-rows dd {
  margin: 0;
  color: var(--p-pms-text);
}

.panel-link {
  color: var(--p-primary-color);
}

.panel-memo {
  white-space: pre-wrap;
  word-break: break-all;
}

.panel-risk {
  margin: 0;
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-warn);
}

.is-warn {
  color: var(--p-pms-warn);
}

.is-muted {
  color: var(--p-pms-muted);
}

.panel-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
}
</style>
