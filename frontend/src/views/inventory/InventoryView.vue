<!-- SAL-01 요금·재고 달력 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatMonthDay, formatTime } from '@/common/format'
import { fetchInventoryCalendar } from '@/api/inventory'
import { fetchRoomTypes } from '@/api/roomTypes'
import { useHotelStore } from '@/stores/hotel'
import { addDays, formatSelection, isWeekend } from './inventoryDates'
import MinStayDialog from './MinStayDialog.vue'
import RateBulkDialog from './RateBulkDialog.vue'
import StopSellDialog from './StopSellDialog.vue'

const PERIOD_DAYS = 14
const OPEN_DAYS = 365
const SYNC_REFRESH_MS = 2000
const SYNCING = ['PENDING', 'SENDING', 'RETRY_WAIT']
const AMOUNT = new Intl.NumberFormat('ko-KR')

const route = useRoute()
const router = useRouter()
const hotel = useHotelStore()

const roomTypes = ref([])
const calendar = ref(null)
const loading = ref(false)
const selection = ref(null)
const selectedPlanId = ref(null)
const rateDialogVisible = ref(false)
const stopSellDialogVisible = ref(false)
const minStayDialogVisible = ref(false)
let anchor = null
let dragging = false
let clearOnRelease = false
let syncTimer = null
let requestNo = 0
let mounted = true

const typeCode = computed(() => route.query.type ?? roomTypes.value[0]?.code ?? null)
const businessDate = computed(
  () => calendar.value?.businessDate ?? hotel.setting?.currentBusinessDate ?? null,
)
const from = computed(() => route.query.from ?? businessDate.value)
const to = computed(() => (from.value ? addDays(from.value, PERIOD_DAYS - 1) : null))
const days = computed(() => calendar.value?.days ?? [])
const ratePlans = computed(() => calendar.value?.ratePlans ?? [])
const summary = computed(() => calendar.value?.roomType ?? null)
const lastDate = computed(() =>
  businessDate.value ? addDays(businessDate.value, OPEN_DAYS) : null,
)
const canPrev = computed(() => !!from.value && from.value > businessDate.value)
const canNext = computed(() => !!to.value && to.value < lastDate.value)
const selectedDays = computed(() =>
  selection.value
    ? days.value.filter((day) => day.date >= selection.value.from && day.date <= selection.value.to)
    : [],
)
const allStopped = computed(
  () => selectedDays.value.length > 0 && selectedDays.value.every((day) => day.stopSell),
)
const firstMinStay = computed(() => selectedDays.value[0]?.minStay ?? 1)
const lastSentText = computed(() =>
  calendar.value?.lastAriSentAt
    ? `OTA 전송 빈 칸 = ${formatTime(calendar.value.lastAriSentAt)} 완료`
    : 'OTA 전송 빈 칸 = 보낼 것 없음',
)

async function load({ quiet = false } = {}) {
  clearTimeout(syncTimer)
  if (!typeCode.value || !from.value) {
    return
  }
  const no = ++requestNo
  loading.value = !quiet
  try {
    const result = await fetchInventoryCalendar({
      type: typeCode.value,
      from: from.value,
      to: to.value,
    })
    if (no === requestNo) {
      calendar.value = result
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
      scheduleSync()
    }
  }
}

function scheduleSync() {
  if (mounted && days.value.some((day) => SYNCING.includes(day.ari?.status))) {
    syncTimer = setTimeout(() => load({ quiet: true }).catch(() => {}), SYNC_REFRESH_MS)
  }
}

async function init() {
  if (!hotel.setting) {
    await hotel.load()
  }
  roomTypes.value = await fetchRoomTypes()
  await load()
}

function changeQuery(query) {
  clearSelection()
  router.replace({ query: { ...route.query, ...query } })
}

function changeType(code) {
  if (code) {
    changeQuery({ type: code })
  }
}

function move(step) {
  let next = addDays(from.value, step * PERIOD_DAYS)
  if (next < businessDate.value) {
    next = businessDate.value
  }
  changeQuery({ from: next })
}

function isPast(date) {
  return date < businessDate.value
}

function isSelected(date) {
  return !!selection.value && date >= selection.value.from && date <= selection.value.to
}

function clearSelection() {
  selection.value = null
  selectedPlanId.value = null
  anchor = null
}

function selectRange(start, end) {
  const [low, high] = start <= end ? [start, end] : [end, start]
  selection.value = { from: low < businessDate.value ? businessDate.value : low, to: high }
}

function pressDate(event, date) {
  if (isPast(date)) {
    return
  }
  selectedPlanId.value = null
  if (event.shiftKey && anchor) {
    selectRange(anchor, date)
    return
  }
  clearOnRelease = selection.value?.from === date && selection.value.to === date
  anchor = date
  dragging = true
  selectRange(date, date)
}

function enterDate(date) {
  if (dragging && !isPast(date)) {
    clearOnRelease = false
    selectRange(anchor, date)
  }
}

function stopDragging() {
  if (clearOnRelease) {
    clearSelection()
  }
  clearOnRelease = false
  dragging = false
}

function pressRate(date, ratePlanId) {
  if (isPast(date)) {
    return
  }
  anchor = date
  selectRange(date, date)
  selectedPlanId.value = ratePlanId
}

function rateOf(day, ratePlanId) {
  return day.rates.find((rate) => rate.ratePlanId === ratePlanId)?.amount ?? null
}

function formatAmount(amount) {
  return amount === null ? '요금 없음' : AMOUNT.format(amount)
}

function columnClass(day) {
  return {
    'is-weekend': isWeekend(day.date),
    'is-past': isPast(day.date),
    'is-selected': isSelected(day.date),
  }
}

watch(
  () => [route.query.type, route.query.from],
  () => load(),
)

onMounted(() => {
  window.addEventListener('mouseup', stopDragging)
  init()
})

onBeforeUnmount(() => {
  mounted = false
  clearTimeout(syncTimer)
  window.removeEventListener('mouseup', stopDragging)
})
</script>

<template>
  <header class="inventory-header">
    <h1 class="inventory-title">요금·재고</h1>
    <template v-if="summary">
      <div class="inventory-stat">
        <span class="stat-label">{{ summary.code }}</span>
        <span class="stat-value tabular-nums">{{ summary.roomCount }}</span>
        <span class="stat-note">실</span>
      </div>
      <div class="inventory-stat">
        <span class="stat-label">OTA 허용치</span>
        <span class="stat-value tabular-nums">{{ summary.overbookAllowance }}</span>
        <span class="stat-note">실</span>
      </div>
    </template>
    <div class="inventory-actions">
      <span class="inventory-selection tabular-nums">
        {{
          selection
            ? `${formatSelection(selection.from, selection.to)} 선택`
            : '날짜 머리를 눌러 고르십시오'
        }}
      </span>
      <Button
        label="판매 중지"
        severity="secondary"
        outlined
        :disabled="!selection"
        @click="stopSellDialogVisible = true"
      />
      <Button
        label="최소 숙박"
        severity="secondary"
        outlined
        :disabled="!selection"
        @click="minStayDialogVisible = true"
      />
      <Button label="요금 변경" :disabled="!selection" @click="rateDialogVisible = true" />
    </div>
  </header>

  <div class="inventory-toolbar">
    <nav class="inventory-types" aria-label="객실 타입">
      <button
        v-for="type in roomTypes"
        :key="type.code"
        type="button"
        :class="['inventory-type', { 'is-active': typeCode === type.code }]"
        @click="changeType(type.code)"
      >
        {{ type.code }}
        <span class="tabular-nums">{{ type.roomCount }}</span>
      </button>
    </nav>
    <div class="inventory-period">
      <Button
        icon="pi pi-chevron-left"
        severity="secondary"
        outlined
        size="small"
        aria-label="이전 2주"
        :disabled="!canPrev || loading"
        @click="move(-1)"
      />
      <span class="inventory-period-text tabular-nums">
        {{ from ? `${formatMonthDay(from)} – ${formatMonthDay(to)}` : '' }}
      </span>
      <Button
        icon="pi pi-chevron-right"
        severity="secondary"
        outlined
        size="small"
        aria-label="다음 2주"
        :disabled="!canNext || loading"
        @click="move(1)"
      />
    </div>
  </div>

  <div class="inventory-grid-wrap" :class="{ 'is-loading': loading }">
    <table class="inventory-grid tabular-nums">
      <thead>
        <tr>
          <th class="inventory-label" scope="col">날짜</th>
          <th
            v-for="day in days"
            :key="day.date"
            v-tooltip.top="isPast(day.date) ? '지난 날짜는 수정할 수 없습니다' : null"
            scope="col"
            :class="['inventory-date', columnClass(day)]"
            @mousedown.prevent="pressDate($event, day.date)"
            @mouseenter="enterDate(day.date)"
          >
            {{ formatMonthDay(day.date) }}
          </th>
        </tr>
      </thead>
      <tbody>
        <tr>
          <th class="inventory-label" scope="row">실제 객실</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">
            <span
              v-if="day.outOfOrderCount > 0"
              v-tooltip.top="`고장 ${day.outOfOrderCount}실 차감`"
              class="inventory-ooo"
              >{{ day.actualRooms }}</span
            >
            <span v-else>{{ day.actualRooms }}</span>
          </td>
        </tr>
        <tr>
          <th class="inventory-label" scope="row">판매</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">{{ day.soldCount }}</td>
        </tr>
        <tr class="inventory-left-row">
          <th class="inventory-label" scope="row">남은 수</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">
            <span :class="{ 'inventory-over': day.frontAvailable < 0 }">{{
              day.frontAvailable < 0 ? `−${-day.frontAvailable}` : day.frontAvailable
            }}</span>
          </td>
        </tr>
        <tr>
          <th class="inventory-label inventory-sub" scope="row">OTA 남은 수</th>
          <td v-for="day in days" :key="day.date" :class="['inventory-sub', columnClass(day)]">
            {{ day.otaAvailable }}
          </td>
        </tr>
        <tr
          v-for="(plan, index) in ratePlans"
          :key="plan.id"
          :class="['inventory-rate-row', { 'is-group-start': index === 0 }]"
        >
          <th class="inventory-label" scope="row">{{ plan.nameKo }}</th>
          <td
            v-for="day in days"
            :key="day.date"
            :class="[
              columnClass(day),
              {
                'is-rate-selected': isSelected(day.date) && selectedPlanId === plan.id,
                'is-empty': rateOf(day, plan.id) === null,
              },
            ]"
            @click="pressRate(day.date, plan.id)"
          >
            {{ formatAmount(rateOf(day, plan.id)) }}
          </td>
        </tr>
        <tr class="is-group-start">
          <th class="inventory-label" scope="row">판매 중지</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">
            <span v-if="day.stopSell" class="inventory-strong">중지</span>
            <span v-else class="inventory-muted">–</span>
          </td>
        </tr>
        <tr>
          <th class="inventory-label" scope="row">최소 숙박</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">
            <span :class="{ 'inventory-strong': day.minStay > 1 }">{{ day.minStay }}박</span>
          </td>
        </tr>
        <tr>
          <th class="inventory-label" scope="row">OTA 전송</th>
          <td v-for="day in days" :key="day.date" :class="columnClass(day)">
            <span v-if="day.ari?.status === 'RETRY_WAIT'" class="inventory-warn"
              >재시도 {{ day.ari.attempts }}/5</span
            >
            <StatusBadge
              v-else-if="['PENDING', 'SENDING', 'FAILED'].includes(day.ari?.status)"
              type="ari"
              :code="day.ari.status"
            />
          </td>
        </tr>
      </tbody>
    </table>
    <p v-if="!loading && calendar && days.length === 0" class="inventory-empty">
      이 기간에 열린 재고가 없습니다
    </p>
  </div>

  <ul class="inventory-legend">
    <li><span class="inventory-over">−1</span> 초과 (OTA는 0부터)</li>
    <li><span class="inventory-ooo">9</span> 고장 차감</li>
    <li>요금 1박(원)</li>
    <li>{{ lastSentText }}</li>
  </ul>

  <RateBulkDialog
    v-model:visible="rateDialogVisible"
    :room-type="summary"
    :rate-plans="ratePlans"
    :range="selection"
    :rate-plan-id="selectedPlanId"
    @saved="load()"
  />
  <StopSellDialog
    v-model:visible="stopSellDialogVisible"
    :room-type="summary"
    :range="selection"
    :stopped="allStopped"
    @saved="load()"
  />
  <MinStayDialog
    v-model:visible="minStayDialogVisible"
    :room-type="summary"
    :range="selection"
    :min-stay="firstMinStay"
    @saved="load()"
  />
</template>

<style scoped>
.inventory-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.inventory-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.inventory-stat {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.stat-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.stat-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.stat-note {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.inventory-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.inventory-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  min-height: 34px;
  margin-bottom: 12px;
}

.inventory-types {
  display: flex;
  gap: 4px;
  margin-right: auto;
}

.inventory-type {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--p-form-field-border-color);
  border-radius: 6px;
  background: var(--p-surface-0);
  font: inherit;
  font-size: 13px;
  color: var(--p-pms-text);
  cursor: pointer;
}

.inventory-type span {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.inventory-type.is-active {
  border-color: var(--p-primary-color);
  background: var(--p-primary-color);
  color: var(--p-primary-contrast-color);
  font-weight: 600;
}

.inventory-type.is-active span {
  color: inherit;
}

.inventory-period {
  display: flex;
  align-items: center;
  gap: 6px;
}

.inventory-period-text {
  padding: 0 8px;
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.inventory-selection {
  margin-right: 4px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.inventory-grid-wrap {
  overflow-x: auto;
}

.inventory-grid-wrap.is-loading {
  opacity: 0.6;
}

.inventory-grid {
  width: 100%;
  border-collapse: collapse;
  font-size: 13px;
  color: var(--p-pms-text);
}

.inventory-grid th,
.inventory-grid td {
  height: 36px;
  padding: 0 6px;
  border-bottom: 1px solid var(--p-pms-line-row);
  text-align: right;
  white-space: nowrap;
}

.inventory-grid thead th {
  height: 40px;
}

.inventory-grid tbody tr.is-group-start th,
.inventory-grid tbody tr.is-group-start td {
  border-top: 1px solid var(--p-pms-line-head);
}

.inventory-left-row td {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.inventory-grid .inventory-label {
  position: sticky;
  left: 0;
  z-index: 1;
  background: var(--p-surface-0);
  width: 92px;
  text-align: left;
  font-size: 12px;
  font-weight: 500;
  color: var(--p-pms-head);
}

.inventory-grid .inventory-date {
  line-height: 15px;
  white-space: normal;
  font-size: 12px;
  font-weight: 500;
  color: var(--p-pms-head);
  border-bottom-color: var(--p-pms-line-head);
  cursor: pointer;
  user-select: none;
}

.inventory-grid .is-weekend {
  background: var(--p-pms-subtle);
}

.inventory-grid .is-past {
  color: var(--p-pms-muted);
  opacity: 0.6;
}

.inventory-date.is-past {
  cursor: not-allowed;
}

.inventory-grid .is-selected {
  background: var(--p-primary-50);
}

.inventory-rate-row td {
  cursor: pointer;
}

.inventory-rate-row td.is-past {
  cursor: default;
}

.inventory-grid .is-rate-selected {
  box-shadow: inset 0 0 0 1px var(--p-primary-color);
}

.inventory-rate-row td.is-empty {
  color: var(--p-pms-muted);
}

.inventory-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.inventory-grid .inventory-label.inventory-sub {
  font-size: 12px;
  font-weight: 400;
}

.inventory-ooo {
  text-decoration: underline dotted;
  text-underline-offset: 3px;
}

.inventory-over {
  color: var(--p-pms-danger);
  font-weight: 600;
}

.inventory-strong {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.inventory-muted {
  color: var(--p-pms-muted);
}

.inventory-warn {
  color: var(--p-pms-warn);
  font-weight: 500;
}

.inventory-empty {
  margin: 0;
  padding: 24px;
  text-align: center;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.inventory-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 20px;
  margin: 10px 0 0;
  padding: 0;
  list-style: none;
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
