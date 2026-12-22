<!-- ROM-01 (12)~(14) 상세 패널 -->
<script setup>
import { computed } from 'vue'
import Button from 'primevue/button'
import { EMPTY, formatShortDate, formatTime } from '@/common/format'
import { findStatus } from '@/common/status'
import { featureLabels } from './roomFeatures'
import { arrivalRiskText, lateDepartureText, tileLabel, tileTone } from './roomStatusFormat'

const props = defineProps({
  room: { type: Object, default: null },
  asOf: { type: String, default: null },
})

const emit = defineEmits(['outOfOrder', 'hkStatus'])

const isOutOfOrderToday = computed(() => props.room?.statusCode === 'OOO')
const outOfOrderPeriod = computed(() => {
  const outOfOrder = props.room?.outOfOrder
  if (!outOfOrder) {
    return ''
  }
  return `${formatShortDate(outOfOrder.startDate)}–${formatShortDate(outOfOrder.endDate)}`
})
const features = computed(() =>
  props.room?.features.length > 0 ? featureLabels(props.room.features).split(', ') : [],
)
const alerts = computed(() => [risk.value, late.value].filter(Boolean))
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
      <header class="panel-section">
        <div class="panel-header">
          <h2 class="panel-title">{{ room.roomNo }}호</h2>
          <span class="panel-sub">{{ room.roomTypeCode }} · {{ room.floor }}층</span>
        </div>
        <span :class="['panel-pill', tileTone(room) && `is-${tileTone(room)}`]">
          {{ tileLabel(room) }}
          <span class="panel-pill-code">{{ room.statusCode }}</span>
        </span>
        <p v-for="alert in alerts" :key="alert" class="panel-alert">{{ alert }}</p>
        <div v-if="room.outOfOrder" :class="['panel-ooo', { 'is-today': isOutOfOrderToday }]">
          <strong>고장 {{ outOfOrderPeriod }}</strong>
          <span>{{ room.outOfOrder.reason }}</span>
        </div>
      </header>

      <section class="panel-section">
        <h3 class="panel-label">투숙</h3>
        <dl class="panel-rows">
          <dt>투숙 중</dt>
          <dd>
            <template v-if="room.inHouse">
              <RouterLink :to="`/reservations/${room.inHouse.reservationNo}`" class="panel-link">{{
                room.inHouse.guestName ?? EMPTY
              }}</RouterLink>
              · {{ formatShortDate(room.inHouse.checkOutDate) }}
              퇴실
            </template>
            <span v-else class="is-muted">{{ EMPTY }}</span>
          </dd>
          <dt>오늘 도착</dt>
          <dd>
            <template v-if="room.arrival">
              <RouterLink :to="`/reservations/${room.arrival.reservationNo}`" class="panel-link">{{
                room.arrival.guestName ?? EMPTY
              }}</RouterLink>
              · {{ formatTime(room.arrival.arrivalAt) }}
              <span v-if="!room.arrival.eta" class="is-muted">(도착 시각 미정)</span>
            </template>
            <span v-else class="is-muted">{{ EMPTY }}</span>
          </dd>
        </dl>
      </section>

      <section class="panel-section">
        <h3 class="panel-label">청소</h3>
        <dl class="panel-rows">
          <dt>작업</dt>
          <dd :class="{ 'is-muted': !room.task }">{{ taskText }}</dd>
          <dt>담당</dt>
          <dd v-if="room.task?.assigneeName">{{ room.task.assigneeName }}</dd>
          <dd v-else-if="room.task" class="is-warn">미배정</dd>
          <dd v-else class="is-muted">{{ EMPTY }}</dd>
        </dl>
      </section>

      <section class="panel-section">
        <h3 class="panel-label">호실</h3>
        <dl class="panel-rows">
          <dt>특징</dt>
          <dd v-if="features.length > 0" class="panel-chips">
            <span v-for="feature in features" :key="feature" class="panel-chip">{{ feature }}</span>
          </dd>
          <dd v-else class="is-muted">{{ EMPTY }}</dd>
        </dl>
        <p v-if="room.memo" class="panel-memo">{{ room.memo }}</p>
        <p v-else class="panel-memo-empty">메모 없음</p>
      </section>

      <footer class="panel-actions">
        <span
          v-tooltip.top="isOutOfOrderToday ? '고장 기간에는 청소 상태를 바꾸지 않습니다' : ''"
          class="panel-action-main"
        >
          <Button
            label="청소 상태 변경"
            severity="secondary"
            outlined
            size="small"
            fluid
            :disabled="isOutOfOrderToday"
            @click="emit('hkStatus', room)"
          />
        </span>
        <Button
          :label="room.outOfOrder ? '고장 해제' : '고장 등록'"
          severity="danger"
          outlined
          size="small"
          @click="emit('outOfOrder', room)"
        />
      </footer>
    </template>
  </aside>
</template>

<style scoped>
.status-panel {
  position: sticky;
  top: 16px;
  flex-shrink: 0;
  width: 300px;
  margin-left: 16px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
  font-size: 13px;
}

.panel-empty {
  margin: 0;
  padding: 40px 16px;
  text-align: center;
  color: var(--p-pms-muted);
}

.panel-section {
  padding: 14px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.panel-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin-bottom: 8px;
}

.panel-title {
  margin: 0;
  font-size: 22px;
  font-weight: 700;
  line-height: 26px;
  color: var(--p-pms-strong);
}

.panel-sub {
  color: var(--p-pms-muted);
}

.panel-pill {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 24px;
  padding: 0 9px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 12px;
  background: var(--p-pms-subtle);
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-text);
}

.panel-pill.is-ready {
  background: var(--p-surface-0);
  color: var(--p-green-700);
}

.panel-pill.is-clean {
  background: var(--p-surface-0);
  color: var(--p-blue-600);
}

.panel-pill.is-dirty {
  border-color: var(--p-amber-200);
  background: var(--p-amber-50);
  color: var(--p-pms-warn);
}

.panel-pill.is-ooo {
  border-color: var(--p-red-200);
  background: var(--p-red-50);
  color: var(--p-pms-danger);
}

.panel-pill-code {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.panel-alert {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 12px 0 0;
  padding: 8px 10px;
  border: 1px solid var(--p-amber-200);
  border-radius: 6px;
  background: var(--p-amber-50);
  font-weight: 600;
  color: var(--p-pms-warn);
}

.panel-alert::before {
  content: '';
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: currentcolor;
}

.panel-ooo {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-top: 12px;
  padding: 8px 10px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 6px;
  background: var(--p-pms-subtle);
  color: var(--p-pms-text);
}

.panel-ooo strong {
  font-weight: 600;
}

.panel-ooo.is-today {
  border-color: var(--p-red-200);
  background: var(--p-red-50);
}

.panel-ooo.is-today strong {
  color: var(--p-pms-danger);
}

.panel-label {
  margin: 0 0 8px;
  font-size: 11px;
  font-weight: 700;
  color: var(--p-pms-head);
}

.panel-rows {
  display: grid;
  grid-template-columns: 64px 1fr;
  gap: 4px 12px;
  margin: 0;
  line-height: 22px;
}

.panel-rows dt {
  color: var(--p-pms-head);
}

.panel-rows dd {
  min-width: 0;
  margin: 0;
  color: var(--p-pms-text);
}

.panel-link {
  font-weight: 600;
  color: var(--p-primary-color);
  text-decoration: none;
}

.panel-link:hover {
  text-decoration: underline;
}

.panel-chips {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  padding: 1px 0;
}

.panel-chip {
  height: 20px;
  padding: 0 7px;
  border-radius: 4px;
  background: var(--p-pms-line-row);
  font-size: 12px;
  line-height: 20px;
}

.panel-memo {
  margin: 8px 0 0;
  padding: 8px 10px;
  border: 1px solid var(--p-pms-line-row);
  border-radius: 6px;
  background: var(--p-pms-subtle);
  line-height: 19px;
  white-space: pre-wrap;
  word-break: break-all;
  color: var(--p-pms-text);
}

.panel-memo-empty {
  margin: 8px 0 0;
  color: var(--p-pms-muted);
}

.panel-rows .is-warn {
  font-weight: 600;
  color: var(--p-pms-warn);
}

.is-muted {
  color: var(--p-pms-muted);
}

.panel-actions {
  display: flex;
  gap: 8px;
  padding: 12px 16px;
}

.panel-action-main {
  flex: 1;
}
</style>
