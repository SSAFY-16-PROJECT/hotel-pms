<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Message from 'primevue/message'
import MoneyText from '@/common/components/MoneyText.vue'
import { formatMoney, formatMonthDay, formatShortDate, formatTime } from '@/common/format'
import { notifyWarn } from '@/common/notify'
import { fetchNightAuditStatus } from '@/api/nightAudit'
import { fetchReservation } from '@/api/reservations'
import { useHotelStore } from '@/stores/hotel'
import CheckInDialog from '@/views/frontdesk/CheckInDialog.vue'
import RoomAssignDialog from '@/views/frontdesk/RoomAssignDialog.vue'
import ReservationCancelDialog from '@/views/reservations/ReservationCancelDialog.vue'
import NightAuditRunDialog from './NightAuditRunDialog.vue'
import {
  arrivalText,
  blockedSeverity,
  blockedText,
  notYetDue,
  planSteps,
  reconcileText,
} from './nightAuditFormat'

const router = useRouter()
const hotel = useHotelStore()

const status = ref(null)
const loading = ref(false)
const confirmedIds = ref([])
const lastResult = ref(null)
const runVisible = ref(false)
const checkInVisible = ref(false)
const assignVisible = ref(false)
const cancelVisible = ref(false)
const targetId = ref(null)
const cancelTarget = ref(null)

const everyConfirmed = computed(() =>
  status.value.arrivals.every((arrival) => confirmedIds.value.includes(arrival.reservationId)),
)
const blockedReason = computed(() => blockedText(status.value, everyConfirmed.value))
const notYetDueIds = computed(() => notYetDue(status.value).map((arrival) => arrival.reservationId))
const isFailed = computed(() => status.value.run?.status === 'FAILED')
const summary = computed(() => {
  if (!status.value) {
    return []
  }
  return [
    { label: '미체크아웃', value: status.value.departures.length, tone: 'danger' },
    { label: '미도착', value: status.value.arrivals.length, tone: 'warn' },
    { label: '진행 중인 청소', value: status.value.cleanings.length, tone: 'danger' },
    { label: '미배정 도착', value: status.value.passed.unassignedArrivals, tone: 'warn' },
    { label: '요금 누락', value: status.value.missingRates.length, tone: 'danger' },
  ]
})
const nowText = computed(
  () => `${formatShortDate(seoulDate(status.value.now))} ${formatTime(status.value.now)}`,
)

function seoulDate(value) {
  return new Intl.DateTimeFormat('en-CA', { timeZone: 'Asia/Seoul' }).format(new Date(value))
}

async function load() {
  loading.value = true
  try {
    status.value = await fetchNightAuditStatus()
    const arrivalIds = status.value.arrivals.map((arrival) => arrival.reservationId)
    confirmedIds.value = confirmedIds.value.filter((id) => arrivalIds.includes(id))
  } finally {
    loading.value = false
  }
}

function openFolio(departure) {
  router.push(`/reservations/${departure.reservationNo}?tab=folio`)
}

function openCheckIn(arrival) {
  targetId.value = arrival.reservationId
  if (arrival.roomNo) {
    checkInVisible.value = true
  } else {
    assignVisible.value = true
  }
}

async function openCancel(arrival) {
  try {
    cancelTarget.value = await fetchReservation(arrival.reservationId)
    await nextTick()
    cancelVisible.value = true
  } catch (error) {
    if (!error.handled) {
      notifyWarn(error.response?.data?.message ?? '예약을 불러오지 못했습니다')
    }
  }
}

async function onAssigned() {
  await load()
  checkInVisible.value = true
}

async function onDone(result) {
  lastResult.value = result
  confirmedIds.value = []
  await Promise.all([load(), hotel.load()])
}

onMounted(load)
</script>

<template>
  <header class="audit-header">
    <h1 class="audit-title">일 마감</h1>
    <div v-for="item in summary" :key="item.label" class="audit-summary">
      <span class="summary-label">{{ item.label }}</span>
      <span :class="['summary-value', 'tabular-nums', item.value > 0 && `is-${item.tone}`]">{{
        item.value
      }}</span>
    </div>
    <div class="audit-actions">
      <span v-if="status" class="audit-as-of tabular-nums">{{ nowText }} 기준</span>
      <Button
        label="새로고침"
        icon="pi pi-refresh"
        severity="secondary"
        outlined
        size="small"
        :loading="loading"
        @click="load"
      />
    </div>
  </header>

  <template v-if="status">
    <Message v-if="isFailed" severity="error" :closable="false" class="audit-message">
      일 마감이 멈췄습니다{{ status.run.lastError ? `: ${status.run.lastError}` : '' }}. 처리한
      내용은 모두 되돌렸습니다. 원인을 고친 뒤 다시 실행하십시오. (시도
      {{ status.run.attemptCount }}회)
    </Message>
    <Message
      v-else-if="status.businessDateBehind"
      severity="warn"
      :closable="false"
      class="audit-message"
    >
      영업일이 밀렸습니다. 일 마감을 실행하십시오
    </Message>

    <div class="audit-body">
      <div class="audit-main">
        <section v-if="lastResult" class="audit-section">
          <h2 class="section-title">
            <i class="pi pi-check-circle is-ok" aria-hidden="true" />
            {{ formatMonthDay(lastResult.businessDate) }} 마감 결과
          </h2>
          <ul class="result-list">
            <li v-for="noShow in lastResult.result.noShows" :key="noShow.reservationId">
              노쇼 {{ noShow.guestName }} ({{ noShow.reservationNo }}) · 위약금
              {{ formatMoney(noShow.penaltyAmount) }} · 환불 {{ formatMoney(noShow.refundAmount) }}
            </li>
            <li v-for="error in lastResult.result.postingErrors" :key="error.reservationId">
              객실료 {{ error.reservationNo }}: {{ error.message }}
            </li>
            <li
              v-for="expired in lastResult.result.expiredOverbookings"
              :key="`overbooking-${expired.caseId}`"
              class="is-warn"
            >
              오버부킹 {{ expired.roomTypeCode }} {{ expired.overCount }}실을 풀지 못하고
              마감했습니다
            </li>
            <li
              v-for="warning in lastResult.result.reconcileWarnings"
              :key="`${warning.kind}${warning.roomTypeCode}${warning.stayDate}`"
              class="is-warn"
            >
              {{ reconcileText(warning) }}
            </li>
            <li v-if="lastResult.result.reconcileWarnings.length === 0">
              판매 수, 고장 수 이상 없음
            </li>
          </ul>
        </section>

        <section class="audit-section">
          <h2 class="section-title">
            <i
              :class="
                status.departures.length > 0
                  ? 'pi pi-times-circle is-danger'
                  : 'pi pi-check-circle is-ok'
              "
              aria-hidden="true"
            />
            체크아웃하지 않은 오늘 출발
            <span class="tabular-nums">{{ status.departures.length }}</span>
            <span v-if="status.departures.length > 0" class="section-tag is-danger">마감 불가</span>
            <span v-if="status.departures.length > 0" class="section-note"
              >남아 있으면 마감할 수 없음</span
            >
          </h2>
          <div
            v-for="departure in status.departures"
            :key="departure.reservationId"
            class="audit-row"
          >
            <span :class="['row-room', 'tabular-nums', { 'is-warn': !departure.roomNo }]">{{
              departure.roomNo ?? '미배정'
            }}</span>
            <span class="row-guest">
              <span class="guest-name">{{ departure.guestName }}</span>
              <span class="guest-no tabular-nums">{{ departure.reservationNo }}</span>
            </span>
            <span :class="['row-money', { 'is-danger': departure.balance !== 0 }]">
              <span class="money-label">잔액</span>
              <MoneyText :value="departure.balance" />
            </span>
            <span class="row-actions">
              <Button
                label="폴리오 열기"
                size="small"
                severity="secondary"
                outlined
                @click="openFolio(departure)"
              />
            </span>
          </div>
        </section>

        <section class="audit-section">
          <h2 class="section-title">
            <i
              :class="
                status.arrivals.length > 0
                  ? 'pi pi-exclamation-circle is-warn'
                  : 'pi pi-check-circle is-ok'
              "
              aria-hidden="true"
            />
            체크인하지 않은 오늘 도착
            <span class="tabular-nums">{{ status.arrivals.length }}</span>
            <span v-if="status.arrivals.length > 0" class="section-tag is-warn">확인 필요</span>
            <span v-if="status.arrivals.length > 0" class="section-note">확인하면 노쇼로 처리</span>
          </h2>
          <div v-for="arrival in status.arrivals" :key="arrival.reservationId" class="audit-row">
            <span :class="['row-room', 'tabular-nums', { 'is-warn': !arrival.roomNo }]">{{
              arrival.roomNo ?? '미배정'
            }}</span>
            <span class="row-guest">
              <span class="guest-name">{{ arrival.guestName }}</span>
              <span class="guest-no tabular-nums">
                {{ arrival.roomTypeCode }} ·
                <span :class="{ 'is-warn': notYetDueIds.includes(arrival.reservationId) }">{{
                  arrivalText(arrival, status.businessDate)
                }}</span>
                · {{ arrival.reservationNo }}
              </span>
            </span>
            <span class="row-money tabular-nums">
              <span>
                <span class="money-label">위약금</span>
                <b>{{ formatMoney(arrival.noShowPenalty) }}</b>
              </span>
              <span class="money-sub">환불 {{ formatMoney(arrival.noShowRefund) }}</span>
            </span>
            <span class="row-actions">
              <Button
                label="체크인"
                size="small"
                outlined
                class="row-button"
                :disabled="status.running"
                @click="openCheckIn(arrival)"
              />
              <span
                v-tooltip.top="
                  arrival.source === 'MOCK_OTA' ? 'OTA 예약은 StayLink에서 변경해야 합니다' : null
                "
              >
                <Button
                  label="예약 취소"
                  size="small"
                  severity="secondary"
                  outlined
                  class="row-button"
                  :disabled="arrival.source === 'MOCK_OTA'"
                  @click="openCancel(arrival)"
                />
              </span>
              <label class="row-check">
                <Checkbox v-model="confirmedIds" :value="arrival.reservationId" />
                노쇼 처리
              </label>
            </span>
          </div>
        </section>

        <section class="audit-section">
          <h2 class="section-title">
            <i
              :class="
                status.cleanings.length > 0
                  ? 'pi pi-times-circle is-danger'
                  : 'pi pi-check-circle is-ok'
              "
              aria-hidden="true"
            />
            진행 중인 청소
            <span class="tabular-nums">{{ status.cleanings.length }}</span>
            <span v-if="status.cleanings.length > 0" class="section-tag is-danger">마감 불가</span>
            <span v-if="status.cleanings.length > 0" class="section-note"
              >끝내거나 건너뛰어야 마감할 수 있음</span
            >
          </h2>
          <div v-for="cleaning in status.cleanings" :key="cleaning.taskId" class="audit-row">
            <span class="row-room tabular-nums">{{ cleaning.roomNo }}</span>
            <span class="row-guest">
              <span class="guest-name">{{ cleaning.assigneeName }}</span>
            </span>
            <span class="row-actions">
              <Button
                label="객실 상태 열기"
                size="small"
                severity="secondary"
                outlined
                @click="router.push('/rooms/status')"
              />
            </span>
          </div>
        </section>

        <section class="audit-section">
          <h2 class="section-title">
            그 밖의 점검
            <span v-if="status.missingRates.length > 0" class="section-tag is-danger"
              >마감 불가</span
            >
            <span v-if="status.missingRates.length > 0" class="section-note">
              요금 누락이 남아 있으면 마감할 수 없음
            </span>
          </h2>
          <p class="passed-line tabular-nums">
            미배정 도착 {{ status.passed.unassignedArrivals }} ·
            <span :class="{ 'is-danger': status.missingRates.length > 0 }">
              객실료 요금 누락 {{ status.missingRates.length }}
            </span>
          </p>
          <div
            v-for="missing in status.missingRates"
            :key="missing.reservationId"
            class="audit-row"
          >
            <span :class="['row-room', 'tabular-nums', { 'is-warn': !missing.roomNo }]">{{
              missing.roomNo ?? '미배정'
            }}</span>
            <span class="row-guest">
              <span class="guest-name">{{ missing.guestName }}</span>
              <span class="guest-no tabular-nums">{{ missing.reservationNo }}</span>
            </span>
            <span class="row-actions">
              <Button
                label="예약 열기"
                size="small"
                severity="secondary"
                outlined
                @click="router.push(`/reservations/${missing.reservationNo}`)"
              />
            </span>
          </div>
        </section>
      </div>

      <aside class="audit-plan">
        <h2 class="plan-title">마감 때 하는 일</h2>
        <ol class="plan-list">
          <li v-for="(step, index) in planSteps(status)" :key="step.label" class="plan-step">
            <span class="step-no tabular-nums">{{ index + 1 }}</span>
            <span class="step-body">
              <span class="step-line">
                <span>{{ step.label }}</span>
                <b class="tabular-nums">{{ step.value }}</b>
              </span>
              <span v-if="step.note" class="step-note tabular-nums">{{ step.note }}</span>
            </span>
          </li>
        </ol>
        <div class="plan-run">
          <Message
            v-if="blockedReason"
            :severity="blockedSeverity(status)"
            :closable="false"
            size="small"
          >
            {{ blockedReason }}
          </Message>
          <Button
            :label="isFailed ? '다시 실행' : '일 마감 실행'"
            severity="danger"
            fluid
            :disabled="Boolean(blockedReason)"
            @click="runVisible = true"
          />
        </div>
      </aside>
    </div>

    <NightAuditRunDialog
      v-model:visible="runVisible"
      :status="status"
      @done="onDone"
      @stopped="load"
    />
    <RoomAssignDialog
      v-model:visible="assignVisible"
      :reservation-id="targetId"
      @assigned="onAssigned"
    />
    <CheckInDialog
      v-model:visible="checkInVisible"
      :reservation-id="targetId"
      @checked-in="load"
      @changed="load"
    />
    <ReservationCancelDialog
      v-if="cancelTarget"
      v-model:visible="cancelVisible"
      :reservation="cancelTarget"
      @done="load"
      @stale="load"
    />
  </template>
</template>

<style scoped>
.audit-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 18px;
}

.audit-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.audit-summary {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.summary-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.summary-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.audit-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
}

.audit-as-of {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.audit-message {
  margin-bottom: 16px;
}

.audit-body {
  display: flex;
  align-items: flex-start;
  gap: 20px;
}

.audit-main {
  flex: 1;
  min-width: 0;
}

.audit-section {
  margin-bottom: 22px;
}

.section-title {
  display: flex;
  align-items: baseline;
  gap: 8px;
  margin: 0;
  padding: 0 12px 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.section-title .pi {
  align-self: center;
  font-size: 14px;
}

.section-tag {
  font-size: 12px;
  font-weight: 600;
}

.section-note {
  margin-left: auto;
  font-size: 12px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.audit-row {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 50px;
  padding: 4px 12px;
  border-bottom: 1px solid var(--p-pms-line-row);
  font-size: 13px;
  color: var(--p-pms-text);
}

.row-room {
  flex-shrink: 0;
  width: 60px;
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.row-room.is-warn {
  font-size: 14px;
  color: var(--p-pms-warn);
}

.row-guest {
  flex: 1;
  min-width: 0;
}

.guest-name {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.guest-no,
.money-sub {
  display: block;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.row-money {
  flex-shrink: 0;
  width: 120px;
  text-align: right;
}

.row-money b {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.money-label {
  margin-right: 4px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.row-actions {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  justify-content: flex-end;
  gap: 6px;
}

.row-button {
  min-width: 68px;
}

.row-check {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: 6px;
  white-space: nowrap;
  cursor: pointer;
}

.passed-line {
  margin: 0;
  padding: 12px;
  border-bottom: 1px solid var(--p-pms-line-row);
  font-size: 13px;
  color: var(--p-pms-text);
}

.result-list {
  margin: 0;
  padding: 10px 12px 10px 32px;
  font-size: 13px;
  line-height: 1.8;
  color: var(--p-pms-text);
}

.audit-plan {
  position: sticky;
  top: 16px;
  width: 264px;
  flex-shrink: 0;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
}

.plan-title {
  margin: 0;
  padding: 12px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.plan-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.plan-step {
  display: flex;
  gap: 10px;
  padding: 9px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.step-no {
  flex-shrink: 0;
  width: 20px;
  height: 20px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 10px;
  background: var(--p-pms-subtle);
  font-size: 11px;
  font-weight: 600;
  line-height: 18px;
  color: var(--p-pms-muted);
  text-align: center;
}

.step-body {
  flex: 1;
  min-width: 0;
}

.step-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
  color: var(--p-pms-text);
}

.step-line b {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.step-note {
  display: block;
  margin-top: 1px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.plan-run {
  display: flex;
  flex-direction: column;
  gap: 10px;
  padding: 14px 16px;
}

.is-ok {
  color: var(--p-pms-muted);
}

.is-warn {
  color: var(--p-pms-warn);
}

.is-danger {
  color: var(--p-pms-danger);
}
</style>
