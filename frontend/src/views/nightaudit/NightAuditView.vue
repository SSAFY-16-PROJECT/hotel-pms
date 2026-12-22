<script setup>
import { computed, nextTick, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Message from 'primevue/message'
import MoneyText from '@/common/components/MoneyText.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import {
  formatBusinessDate,
  formatMoney,
  formatMonthDay,
  formatShortDate,
  formatTime,
} from '@/common/format'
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
  blockedText,
  notYetDue,
  occupancyText,
  planRows,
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
  <PageHeader
    title="일 마감"
    :description="status ? `${formatBusinessDate(status.businessDate)} · ${nowText} 기준` : ''"
  >
    <template #actions>
      <Button
        label="새로고침"
        icon="pi pi-refresh"
        severity="secondary"
        text
        :loading="loading"
        @click="load"
      />
    </template>
  </PageHeader>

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
          오버부킹 {{ expired.roomTypeCode }} {{ expired.overCount }}실을 풀지 못하고 마감했습니다
        </li>
        <li
          v-for="warning in lastResult.result.reconcileWarnings"
          :key="`${warning.kind}${warning.roomTypeCode}${warning.stayDate}`"
          class="is-warn"
        >
          {{ reconcileText(warning) }}
        </li>
        <li v-if="lastResult.result.reconcileWarnings.length === 0">판매 수, 고장 수 이상 없음</li>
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
        <span v-if="status.departures.length > 0" class="section-note"
          >남아 있으면 마감할 수 없음</span
        >
      </h2>
      <div v-for="departure in status.departures" :key="departure.reservationId" class="audit-row">
        <span class="row-room tabular-nums">{{ departure.roomNo ?? '미배정' }}</span>
        <span class="row-guest">{{ departure.guestName }}</span>
        <span class="row-no tabular-nums">{{ departure.reservationNo }}</span>
        <span :class="['row-info', { 'is-danger': departure.balance !== 0 }]">
          잔액 <MoneyText :value="departure.balance" />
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
        <span v-if="status.arrivals.length > 0" class="section-note">확인하면 노쇼로 처리</span>
      </h2>
      <div v-for="arrival in status.arrivals" :key="arrival.reservationId" class="audit-row">
        <span class="row-room tabular-nums">{{ arrival.roomNo ?? '미배정' }}</span>
        <span class="row-guest">{{ arrival.guestName }}</span>
        <span class="row-no tabular-nums">{{ arrival.reservationNo }}</span>
        <span class="row-info tabular-nums">
          {{ arrival.roomTypeCode }} ·
          <span :class="{ 'is-warn': notYetDueIds.includes(arrival.reservationId) }">
            {{ arrivalText(arrival, status.businessDate) }}
          </span>
          · 위약금
          {{ formatMoney(arrival.noShowPenalty) }} · 환불
          {{ formatMoney(arrival.noShowRefund) }}
        </span>
        <span class="row-actions">
          <Button
            label="체크인"
            size="small"
            severity="secondary"
            outlined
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
        <span v-if="status.cleanings.length > 0" class="section-note"
          >끝내거나 건너뛰어야 마감할 수 있음</span
        >
      </h2>
      <div v-for="cleaning in status.cleanings" :key="cleaning.taskId" class="audit-row">
        <span class="row-room tabular-nums">{{ cleaning.roomNo }}</span>
        <span class="row-guest">{{ cleaning.assigneeName }}</span>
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
      <h2 class="section-title">그 밖의 점검</h2>
      <p class="passed-line tabular-nums">
        미배정 도착 {{ status.passed.unassignedArrivals }} ·
        <span :class="{ 'is-danger': status.missingRates.length > 0 }">
          객실료 요금 누락 {{ status.missingRates.length }}
        </span>
        <span v-if="status.missingRates.length > 0" class="section-note">
          남아 있으면 마감할 수 없음
        </span>
      </p>
      <div v-for="missing in status.missingRates" :key="missing.reservationId" class="audit-row">
        <span class="row-room tabular-nums">{{ missing.roomNo ?? '미배정' }}</span>
        <span class="row-guest">{{ missing.guestName }}</span>
        <span class="row-no tabular-nums">{{ missing.reservationNo }}</span>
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

    <section class="audit-section">
      <h2 class="section-title">마감 때 하는 일</h2>
      <dl class="plan">
        <div v-for="row in planRows(status.plan)" :key="row.label" class="plan-row">
          <dt>{{ row.label }}</dt>
          <dd class="tabular-nums">{{ row.value }}</dd>
        </div>
        <div class="plan-row">
          <dt>영업일 넘김</dt>
          <dd class="tabular-nums">
            {{ formatShortDate(status.businessDate) }} →
            {{ formatShortDate(status.nextBusinessDate) }} · 예상 점유율
            {{ occupancyText(status.plan) }}
          </dd>
        </div>
      </dl>
    </section>

    <div class="run-bar">
      <span v-if="blockedReason" class="run-reason">{{ blockedReason }}</span>
      <Button
        :label="isFailed ? '다시 실행' : '일 마감 실행'"
        severity="danger"
        :disabled="Boolean(blockedReason)"
        @click="runVisible = true"
      />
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
.audit-message {
  margin-bottom: 16px;
}

.audit-section {
  margin-bottom: 24px;
}

.section-title {
  display: flex;
  align-items: center;
  gap: 8px;
  margin: 0 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.section-note {
  font-size: 12px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.audit-row {
  display: flex;
  align-items: center;
  gap: 16px;
  min-height: 48px;
  padding: 4px 12px;
  border-top: 1px solid var(--p-pms-line-row);
  font-size: 14px;
  color: var(--p-pms-text);
}

.audit-row:last-child {
  border-bottom: 1px solid var(--p-pms-line-row);
}

.row-room {
  flex-shrink: 0;
  width: 56px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.row-guest {
  flex-shrink: 0;
  width: 112px;
  color: var(--p-pms-strong);
}

.row-no {
  flex-shrink: 0;
  width: 112px;
  color: var(--p-pms-muted);
}

.row-actions {
  display: flex;
  flex-shrink: 0;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.row-check {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: 8px;
  cursor: pointer;
}

.passed-line {
  margin: 0 0 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.plan {
  max-width: 560px;
  margin: 0;
}

.plan-row {
  display: flex;
  justify-content: space-between;
  gap: 16px;
  padding: 8px 12px;
  border-top: 1px solid var(--p-pms-line-row);
  font-size: 14px;
}

.plan-row dt {
  color: var(--p-pms-muted);
}

.plan-row dd {
  margin: 0;
  color: var(--p-pms-strong);
}

.result-list {
  margin: 0;
  padding-left: 24px;
  font-size: 14px;
  line-height: 1.8;
  color: var(--p-pms-text);
}

.run-bar {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 12px;
  padding-top: 16px;
  border-top: 1px solid var(--p-pms-line-section);
}

.run-reason {
  font-size: 12px;
  color: var(--p-pms-muted);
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
