<!-- RSV-01 예약 목록 -->
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DatePicker from 'primevue/datepicker'
import IconField from 'primevue/iconfield'
import InputIcon from 'primevue/inputicon'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import Tag from 'primevue/tag'
import EmptyState from '@/common/components/EmptyState.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatDate, formatMonthDay, formatShortDate } from '@/common/format'
import { fetchReservations } from '@/api/reservations'
import { useHotelStore } from '@/stores/hotel'
import { formatCount } from '@/views/guests/guestFormat'
import { addDays, toDate, toIso } from './reservationForm'

const PAGE_SIZE = 20
const SEARCH_DELAY_MS = 300
const ALL = 'ALL'
const STATUS_OPTIONS = [
  { label: '상태: 전체', value: ALL },
  { label: '확정', value: 'CONFIRMED' },
  { label: '투숙 중', value: 'IN_HOUSE' },
  { label: '체크아웃', value: 'CHECKED_OUT' },
  { label: '취소', value: 'CANCELLED' },
  { label: '노쇼', value: 'NO_SHOW' },
]
const SOURCE_OPTIONS = [
  { label: '출처: 전체', value: ALL },
  { label: '프론트', value: 'FRONT' },
  { label: 'OTA', value: 'MOCK_OTA' },
]

const route = useRoute()
const router = useRouter()
const hotel = useHotelStore()

const keyword = ref(route.query.q ?? '')
const result = ref({ content: [], totalElements: 0, arrivalCounts: [] })
const loading = ref(true)
const picker = ref(null)
const draftRange = ref(null)
let searchTimer = null
let requestNo = 0

const page = computed(() => {
  const value = Number(route.query.page)
  return Number.isInteger(value) && value > 0 ? value : 0
})
const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)
const range = computed(() => {
  if (route.query.from && route.query.to) {
    return [toDate(route.query.from), toDate(route.query.to)]
  }
  if (route.query.q || !businessDate.value) {
    return null
  }
  return [toDate(businessDate.value), toDate(addDays(businessDate.value, 6))]
})
const status = computed(() => route.query.status ?? ALL)
const source = computed(() => route.query.source ?? ALL)
const unassigned = computed(() => route.query.unassigned === 'true')
const filtered = computed(() =>
  ['q', 'from', 'to', 'status', 'source', 'unassigned'].some((key) => route.query[key]),
)
const arrivalCount = computed(() =>
  Object.fromEntries(result.value.arrivalCounts.map((item) => [item.date, item.count])),
)

async function load() {
  const no = ++requestNo
  loading.value = true
  try {
    const response = await fetchReservations({
      q: route.query.q || undefined,
      from: route.query.from || undefined,
      to: route.query.to || undefined,
      status: route.query.status || undefined,
      source: route.query.source || undefined,
      unassigned: unassigned.value || undefined,
      page: page.value,
      size: PAGE_SIZE,
    })
    if (no === requestNo) {
      result.value = response
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

function update(changes) {
  const query = { ...route.query, ...changes, page: undefined }
  Object.keys(query).forEach((key) => {
    if (query[key] === undefined || query[key] === '' || query[key] === ALL) {
      delete query[key]
    }
  })
  router.replace({ query })
}

function search(value) {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => update({ q: value.trim() || undefined }), SEARCH_DELAY_MS)
}

function changeRange(value) {
  draftRange.value = value
  if (value?.[0] && value[1]) {
    update({ from: toIso(value[0]), to: toIso(value[1]) })
  }
}

function clearRange() {
  update({ from: undefined, to: undefined })
}

function pickToday() {
  update({ from: businessDate.value, to: businessDate.value })
  picker.value.overlayVisible = false
}

function changePage(event) {
  router.replace({ query: { ...route.query, page: event.page || undefined } })
}

function resetFilters() {
  keyword.value = ''
  router.replace({ query: {} })
}

function openReservation(reservation) {
  router.push(`/reservations/${reservation.reservationNo}`)
}

function rowClass(data) {
  return data.status === 'CANCELLED' ? 'is-cancelled' : ''
}

watch(
  () => route.query,
  () => {
    const q = route.query.q ?? ''
    if (q !== keyword.value.trim()) {
      keyword.value = q
    }
    load()
  },
  { immediate: true },
)

watch(businessDate, (date, previous) => {
  if (previous && !route.query.from) {
    load()
  }
})

onBeforeUnmount(() => clearTimeout(searchTimer))
</script>

<template>
  <header class="rsv-header">
    <h1 class="rsv-title">예약</h1>
    <div class="rsv-summary">
      <span class="summary-label">조회</span>
      <span class="summary-value tabular-nums">{{ formatCount(result.totalElements, '건') }}</span>
    </div>
    <Button
      label="새 예약"
      icon="pi pi-plus"
      class="rsv-create"
      @click="router.push('/reservations/new')"
    />
  </header>

  <div class="rsv-toolbar">
    <IconField class="rsv-search">
      <InputIcon class="pi pi-search" />
      <InputText
        v-model="keyword"
        placeholder="예약번호, 이름, 연락처 뒤 4자리"
        aria-label="예약 검색"
        size="small"
        fluid
        @update:model-value="search"
      />
    </IconField>
    <DatePicker
      ref="picker"
      :model-value="draftRange ?? range"
      selection-mode="range"
      date-format="yy.mm.dd"
      :manual-input="false"
      hide-on-range-selection
      show-icon
      show-button-bar
      placeholder="도착 기간"
      aria-label="도착 기간"
      size="small"
      class="rsv-range"
      @update:model-value="changeRange"
      @clear-click="clearRange"
      @today-click="pickToday"
      @hide="draftRange = null"
    />
    <Select
      :model-value="status"
      :options="STATUS_OPTIONS"
      option-label="label"
      option-value="value"
      aria-label="상태"
      size="small"
      class="rsv-select"
      @update:model-value="update({ status: $event })"
    />
    <Select
      :model-value="source"
      :options="SOURCE_OPTIONS"
      option-label="label"
      option-value="value"
      aria-label="출처"
      size="small"
      class="rsv-select"
      @update:model-value="update({ source: $event })"
    />
    <label class="rsv-check">
      <Checkbox
        :model-value="unassigned"
        binary
        input-id="rsv-unassigned"
        @update:model-value="update({ unassigned: $event ? 'true' : undefined })"
      />
      미배정만
    </label>
  </div>

  <DataTable
    :value="result.content"
    :loading="loading"
    data-key="id"
    size="small"
    lazy
    :paginator="result.totalElements > PAGE_SIZE"
    :rows="PAGE_SIZE"
    :first="page * PAGE_SIZE"
    :total-records="result.totalElements"
    row-group-mode="subheader"
    group-rows-by="checkInDate"
    :row-class="rowClass"
    row-hover
    class="rsv-table"
    @page="changePage"
    @row-click="openReservation($event.data)"
  >
    <template #empty>
      <EmptyState v-if="!loading" text="조건에 맞는 예약이 없습니다">
        <Button
          v-if="filtered"
          label="필터 초기화"
          severity="secondary"
          size="small"
          @click="resetFilters"
        />
      </EmptyState>
    </template>
    <template #groupheader="{ data }">
      <span class="rsv-group tabular-nums">
        {{ formatMonthDay(data.checkInDate) }} 도착
        <span v-if="arrivalCount[data.checkInDate] !== undefined" class="rsv-group-count">
          {{ formatCount(arrivalCount[data.checkInDate], '건') }}
        </span>
      </span>
    </template>
    <Column header="예약번호" class="col-no">
      <template #body="{ data }">
        <div class="rsv-no tabular-nums">{{ data.reservationNo }}</div>
        <div v-if="data.otaReservationNo" class="rsv-sub">{{ data.otaReservationNo }}</div>
      </template>
    </Column>
    <Column header="게스트">
      <template #body="{ data }">
        <div class="rsv-guest">{{ data.guestName }}</div>
        <div v-if="data.nameCheckNeeded" class="rsv-name-check">이름 확인 필요</div>
      </template>
    </Column>
    <Column header="출발" class="col-out">
      <template #body="{ data }">
        <span class="tabular-nums">{{ formatShortDate(data.checkOutDate) }}</span>
      </template>
    </Column>
    <Column header="박" class="rsv-number col-nights">
      <template #body="{ data }">{{ data.nights }}</template>
    </Column>
    <Column header="타입" class="col-type">
      <template #body="{ data }">{{ data.roomTypeCode }}</template>
    </Column>
    <Column header="호실" class="col-room">
      <template #body="{ data }">
        <span :class="['rsv-room', { 'is-empty': !data.roomNo }]">
          {{ data.roomNo ?? (data.overbookingAffected ? '' : EMPTY) }}
          <Tag v-if="data.overbookingAffected" value="오버부킹" class="rsv-overbooking" />
        </span>
      </template>
    </Column>
    <Column header="인원" class="rsv-number col-people">
      <template #body="{ data }">{{ data.adults + data.children }}</template>
    </Column>
    <Column header="출처" class="col-source">
      <template #body="{ data }"
        ><StatusBadge type="reservationSource" :code="data.source"
      /></template>
    </Column>
    <Column header="상태" class="col-status">
      <template #body="{ data }">
        <StatusBadge type="reservation" :code="data.status" />
        <div v-if="data.cancelledAt" class="rsv-sub">{{ formatDate(data.cancelledAt) }}</div>
      </template>
    </Column>
    <Column header="총액" class="rsv-number col-amount">
      <template #body="{ data }"><MoneyText :value="data.totalAmount" /></template>
    </Column>
  </DataTable>
</template>

<style scoped>
.rsv-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.rsv-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.rsv-summary {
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

.rsv-create {
  margin-left: auto;
}

.rsv-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.rsv-search {
  width: 260px;
}

.rsv-range {
  width: 230px;
}

.rsv-select {
  width: 130px;
}

.rsv-check {
  display: flex;
  align-items: center;
  gap: 6px;
  margin-left: 6px;
  font-size: 13px;
}

.rsv-table :deep(table) {
  table-layout: fixed;
}

.rsv-table :deep(tbody tr) {
  cursor: pointer;
}

.rsv-table :deep(tbody tr td) {
  height: 44px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.rsv-table :deep(thead th) {
  border-bottom-color: transparent;
}

.rsv-table :deep(.col-no) {
  width: 150px;
}

.rsv-table :deep(.col-out) {
  width: 100px;
}

.rsv-table :deep(.col-nights) {
  width: 50px;
}

.rsv-table :deep(.col-type) {
  width: 70px;
}

.rsv-table :deep(.col-room) {
  width: 110px;
}

.rsv-table :deep(.col-people) {
  width: 60px;
}

.rsv-table :deep(.col-source) {
  width: 80px;
}

.rsv-table :deep(.col-status) {
  width: 100px;
}

.rsv-table :deep(.col-amount) {
  width: 120px;
}

.rsv-table :deep(td.col-amount) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.rsv-table :deep(.rsv-number) {
  text-align: right;
}

.rsv-table :deep(.rsv-number .p-datatable-column-header-content) {
  justify-content: flex-end;
}

.rsv-table :deep(tr.p-datatable-row-group-header) {
  background: none;
  box-shadow: inset 0 -1px 0 var(--p-pms-line-head);
  cursor: default;
}

.rsv-table :deep(tr.p-datatable-row-group-header td) {
  height: 48px;
  padding-top: 18px;
  padding-left: 0;
  border-bottom: 0;
  vertical-align: bottom;
  padding-bottom: 8px;
}

.rsv-table :deep(tbody tr.p-datatable-row-group-header:first-child td) {
  height: 30px;
  padding-top: 0;
}

.rsv-table :deep(tr.is-cancelled td),
.rsv-table :deep(tr.is-cancelled .rsv-no),
.rsv-table :deep(tr.is-cancelled .rsv-guest),
.rsv-table :deep(tr.is-cancelled .rsv-room) {
  color: var(--p-pms-muted);
}

.rsv-group {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.rsv-group-count {
  margin-left: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-muted);
}

.rsv-no {
  font-weight: 600;
  line-height: 17px;
  color: var(--p-pms-strong);
}

.rsv-guest {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 14px;
  font-weight: 500;
  line-height: 17px;
  color: var(--p-pms-strong);
}

.rsv-sub {
  font-size: 12px;
  line-height: 15px;
  color: var(--p-pms-muted);
}

.rsv-name-check {
  font-size: 12px;
  line-height: 15px;
  color: var(--p-pms-warn);
}

.rsv-room {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.rsv-room.is-empty {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.rsv-overbooking {
  background: var(--p-pms-danger);
  color: var(--p-surface-0);
  font-size: 11px;
  padding: 0 6px;
  border-radius: 3px;
}
</style>
