<!-- RSV-03 예약 상세 -->
<script setup>
import { computed, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import Message from 'primevue/message'
import EmptyState from '@/common/components/EmptyState.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import {
  EMPTY,
  formatDateRange,
  formatGuests,
  formatMoney,
  formatMonthDay,
  formatTime,
} from '@/common/format'
import { fetchReservation } from '@/api/reservations'
import FolioPanel from '@/views/folio/FolioPanel.vue'
import { formatCountry, formatCount } from '@/views/guests/guestFormat'
import ReservationCancelDialog from './ReservationCancelDialog.vue'
import ReservationChangeDialog from './ReservationChangeDialog.vue'
import ReservationHistory from './ReservationHistory.vue'
import { methodText } from './reservationLabels'

const TABS = [
  { key: 'info', label: '정보' },
  { key: 'folio', label: '폴리오' },
  { key: 'history', label: '변경 이력' },
]
const OTA_LOCKED = 'OTA 예약은 StayLink에서 변경해야 합니다'
const IN_HOUSE_CANCEL =
  '투숙 중인 예약은 취소할 수 없습니다. 체크아웃 또는 조기 퇴실로 처리하십시오.'

const route = useRoute()
const router = useRouter()
const { confirmAction } = useConfirmAction()
const listPath = /^\/reservations(\?|$)/.test(window.history.state?.back ?? '')
  ? window.history.state.back
  : '/reservations'

const reservation = ref(null)
const missing = ref(false)
const changeOpen = ref(false)
const cancelOpen = ref(false)
const history = ref(null)

const tab = computed(() =>
  TABS.some((item) => item.key === route.query.tab) ? route.query.tab : 'info',
)
const isOta = computed(() => reservation.value?.source === 'MOCK_OTA')
const isConfirmed = computed(() => reservation.value?.status === 'CONFIRMED')
const lockedReason = computed(() => {
  if (!reservation.value) {
    return ''
  }
  if (isOta.value && ['CONFIRMED', 'IN_HOUSE'].includes(reservation.value.status)) {
    return OTA_LOCKED
  }
  if (reservation.value.status === 'IN_HOUSE') {
    return IN_HOUSE_CANCEL
  }
  return ''
})
const editBlocked = computed(() => !isConfirmed.value || isOta.value)
const guestName = computed(() => {
  const value = reservation.value
  return value.guest?.nameKo || value.guest?.nameEn || value.bookedGuestName
})
const source = computed(() => {
  const value = reservation.value
  return value.source === 'MOCK_OTA' ? `OTA ${value.otaReservationNo ?? ''}`.trim() : '프론트'
})
const roomText = computed(() => {
  const value = reservation.value
  const room = value.assignment ? ` ${value.assignment.roomNo}` : ' 미배정'
  const upgrade = value.upgraded ? ` (${value.bookedRoomType.code}에서 업그레이드)` : ''
  return `${value.roomType.code}${room}${upgrade}`
})
const policyText = computed(() => {
  const value = reservation.value
  if (value.cancelPolicy === 'NON_REFUNDABLE') {
    return `${value.ratePlan.nameKo} · 환불 불가`
  }
  const deadline = value.freeCancelDeadline
  const passed = value.freeCancelDeadlinePassed ? ' · 지남' : ''
  return `${value.ratePlan.nameKo} · 무료 취소 기한 ${formatMonthDay(deadline)} ${formatTime(deadline)}${passed}`
})
const paidText = computed(() => {
  const folio = reservation.value.folio
  const total = formatMoney(reservation.value.totalAmount)
  if (!folio || folio.prepaidAmount <= 0) {
    return total
  }
  return `${total} (선결제 ${formatMoney(folio.prepaidAmount)} · ${methodText(folio.prepaidMethod)})`
})
const folioContext = computed(() =>
  reservation.value
    ? [guestName.value, reservation.value.assignment?.roomNo].filter(Boolean).join(' · ')
    : '',
)

async function load() {
  try {
    const result = await fetchReservation(route.params.key)
    reservation.value = result
    missing.value = false
    if (route.params.key !== result.reservationNo) {
      router.replace({ path: `/reservations/${result.reservationNo}`, query: route.query })
    }
  } catch (error) {
    if (error.response?.status === 404) {
      missing.value = true
      return
    }
    throw error
  }
}

async function reload() {
  await load()
  history.value?.load()
}

async function onStale() {
  await confirmAction({
    header: '다시 불러오기',
    message: '다른 사용자가 이 예약을 바꿨습니다.',
    acceptLabel: '다시 불러오기',
    severity: 'primary',
  })
  await reload()
}

function selectTab(key) {
  router.replace({ query: { ...route.query, tab: key === 'info' ? undefined : key } })
}

function openGuest() {
  router.push(`/guests/${reservation.value.guest.id}`)
}

watch(
  () => route.params.key,
  (key, previous) => {
    if (key && key !== reservation.value?.reservationNo && key !== previous) {
      load()
    }
  },
  { immediate: true },
)
</script>

<template>
  <RouterLink :to="listPath" class="detail-back"><i class="pi pi-angle-left" /> 예약</RouterLink>

  <EmptyState v-if="missing" text="예약을 찾을 수 없습니다">
    <Button
      label="예약 목록"
      severity="secondary"
      size="small"
      @click="router.push('/reservations')"
    />
  </EmptyState>

  <template v-else-if="reservation">
    <header class="detail-header">
      <h1 class="detail-title">
        <a v-if="reservation.guest" href="#" @click.prevent="openGuest">{{ guestName }}</a>
        <span v-else>{{ guestName }}</span>
      </h1>
      <StatusBadge type="reservation" :code="reservation.status" />
      <span class="detail-sub tabular-nums">{{ reservation.reservationNo }} · {{ source }}</span>
      <span v-if="reservation.nameCheckNeeded" class="detail-name-check">
        이름 확인 필요 · 예약 이름 {{ reservation.bookedGuestName }}
      </span>
      <div class="detail-actions">
        <Button
          label="게스트 프로필"
          severity="secondary"
          outlined
          size="small"
          :disabled="!reservation.guest"
          @click="openGuest"
        />
        <Button
          label="변경"
          severity="secondary"
          outlined
          size="small"
          class="detail-button"
          :disabled="editBlocked"
          @click="changeOpen = true"
        />
        <Button
          label="예약 취소"
          severity="danger"
          outlined
          size="small"
          class="detail-button"
          :disabled="editBlocked"
          @click="cancelOpen = true"
        />
      </div>
    </header>
    <p v-if="lockedReason" class="detail-locked">{{ lockedReason }}</p>

    <Message v-if="reservation.overbookingAffected" severity="secondary" class="detail-band">
      오버부킹 영향 예약입니다. 객실을 배정하거나 다른 방법으로 처리하십시오.
    </Message>

    <dl class="detail-summary">
      <div>
        <dt>기간</dt>
        <dd class="tabular-nums">
          {{ formatDateRange(reservation.checkInDate, reservation.checkOutDate) }}
        </dd>
      </div>
      <div>
        <dt>객실</dt>
        <dd>{{ roomText }}</dd>
      </div>
      <div>
        <dt>요금제</dt>
        <dd class="tabular-nums">{{ policyText }}</dd>
      </div>
      <div>
        <dt>인원</dt>
        <dd>{{ formatGuests(reservation.adults, reservation.children) }}</dd>
      </div>
      <div>
        <dt>총액</dt>
        <dd class="tabular-nums">{{ paidText }}</dd>
      </div>
      <div>
        <dt>카드 가승인</dt>
        <dd class="tabular-nums">
          {{
            reservation.folio?.preauthAmount ? formatMoney(reservation.folio.preauthAmount) : EMPTY
          }}
        </dd>
      </div>
      <div>
        <dt>연락처</dt>
        <dd class="tabular-nums">{{ reservation.guest?.phone ?? EMPTY }}</dd>
      </div>
      <div>
        <dt>특별 요청</dt>
        <dd>{{ reservation.specialRequest || EMPTY }}</dd>
      </div>
    </dl>

    <nav class="detail-tabs">
      <button
        v-for="item in TABS"
        :key="item.key"
        type="button"
        :class="['detail-tab', { 'is-active': tab === item.key }]"
        @click="selectTab(item.key)"
      >
        {{ item.label }}
      </button>
    </nav>

    <section v-if="tab === 'info'" class="detail-info">
      <div class="detail-columns">
        <dl class="detail-list">
          <dt>게스트</dt>
          <dd>{{ reservation.guest?.nameKo ?? EMPTY }} {{ reservation.guest?.nameEn ?? '' }}</dd>
          <dt>국적</dt>
          <dd>{{ formatCountry(reservation.guest?.nationality) }}</dd>
          <dt>이메일</dt>
          <dd>{{ reservation.guest?.email ?? EMPTY }}</dd>
          <dt>재방문</dt>
          <dd>{{ formatCount(reservation.guest?.visitCount, '회') }}</dd>
          <dt>도착 예정</dt>
          <dd class="tabular-nums">{{ reservation.eta ? formatTime(reservation.eta) : EMPTY }}</dd>
          <template v-if="reservation.source === 'MOCK_OTA'">
            <dt>OTA 예약번호</dt>
            <dd class="tabular-nums">
              {{ reservation.otaReservationNo }} · 버전 {{ reservation.otaRevision ?? EMPTY }}
            </dd>
            <dt>수수료</dt>
            <dd class="tabular-nums">{{ formatMoney(reservation.commissionAmount) }}</dd>
          </template>
          <template v-if="reservation.cancelledAt">
            <dt>취소 사유</dt>
            <dd>{{ reservation.cancelReason }}</dd>
          </template>
        </dl>
        <DataTable :value="reservation.nightlyRates" size="small" class="detail-nights">
          <Column header="숙박일">
            <template #body="{ data }">
              <span class="tabular-nums">{{ formatMonthDay(data.stayDate) }}</span>
            </template>
          </Column>
          <Column header="요금" class="detail-amount">
            <template #body="{ data }">
              <span class="tabular-nums">{{ formatMoney(data.roomAmount) }}</span>
            </template>
          </Column>
        </DataTable>
      </div>
    </section>

    <FolioPanel
      v-else-if="tab === 'folio'"
      :reservation-id="reservation.id"
      :context="folioContext"
      @changed="load"
    />

    <ReservationHistory v-else ref="history" :reservation-id="reservation.id" />

    <ReservationChangeDialog
      v-model:visible="changeOpen"
      :reservation="reservation"
      @done="reload"
      @stale="onStale"
    />
    <ReservationCancelDialog
      v-model:visible="cancelOpen"
      :reservation="reservation"
      @done="reload"
      @stale="onStale"
    />
  </template>
</template>

<style scoped>
.detail-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.detail-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 14px;
  min-height: 36px;
}

.detail-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.detail-title a {
  color: inherit;
  text-decoration: none;
}

.detail-title a:hover {
  text-decoration: underline;
}

.detail-name-check {
  font-size: 13px;
  color: var(--p-pms-warn);
}

.detail-sub {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.detail-actions {
  display: flex;
  gap: 6px;
  margin-left: auto;
}

.detail-button {
  min-width: 76px;
}

.detail-locked {
  margin: 4px 0 0;
  font-size: 12px;
  color: var(--p-pms-muted);
  text-align: right;
}

.detail-band {
  margin-top: 12px;
}

.detail-summary {
  display: grid;
  grid-template-columns: repeat(4, minmax(0, 1fr));
  margin: 12px 0 0;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  overflow: hidden;
}

.detail-summary > div {
  min-width: 0;
  padding: 10px 14px;
  border-right: 1px solid var(--p-pms-line-row);
  border-bottom: 1px solid var(--p-pms-line-row);
}

.detail-summary > div:nth-child(4n) {
  border-right: 0;
}

.detail-summary > div:nth-last-child(-n + 4) {
  border-bottom: 0;
}

.detail-summary dt,
.detail-list dt {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.detail-summary dd {
  margin: 3px 0 0;
  font-size: 14px;
  color: var(--p-pms-strong);
}

.detail-tabs {
  display: flex;
  gap: 4px;
  margin: 20px 0 16px;
  border-bottom: 1px solid var(--p-pms-line-head);
}

.detail-tab {
  height: 36px;
  padding: 0 14px;
  margin-bottom: -1px;
  border: none;
  border-bottom: 2px solid transparent;
  background: none;
  font: inherit;
  font-size: 14px;
  color: var(--p-pms-muted);
  cursor: pointer;
}

.detail-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.detail-columns {
  display: grid;
  grid-template-columns: minmax(0, 1fr) 320px;
  gap: 28px;
}

.detail-list {
  display: grid;
  grid-template-columns: 120px 1fr;
  align-content: start;
  margin: 0;
}

.detail-list dt,
.detail-list dd {
  display: flex;
  align-items: center;
  min-height: 36px;
  margin: 0;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.detail-list dd {
  font-size: 14px;
  color: var(--p-pms-strong);
}

.detail-nights :deep(tbody tr) {
  height: 36px;
}

.detail-nights :deep(.detail-amount) {
  text-align: right;
}

.detail-nights :deep(td.detail-amount) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.detail-nights :deep(.detail-amount .p-datatable-column-header-content) {
  justify-content: flex-end;
}
</style>
