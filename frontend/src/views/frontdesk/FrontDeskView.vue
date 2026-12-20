<!-- FRT-01 프론트 (도착·출발·투숙 중) -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import IconField from 'primevue/iconfield'
import InputIcon from 'primevue/inputicon'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import EmptyState from '@/common/components/EmptyState.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import { formatBusinessDate } from '@/common/format'
import { fetchArrivals, fetchDepartures, fetchFrontSummary, fetchInHouse } from '@/api/frontdesk'
import FrontSummaryLine from './FrontSummaryLine.vue'
import ArrivalTable from './ArrivalTable.vue'
import DepartureTable from './DepartureTable.vue'
import FrontWarningBands from './FrontWarningBands.vue'
import InHouseTable from './InHouseTable.vue'
import { FRONT_TABS, PENDING_SCREENS } from './frontDeskLinks'

const REFRESH_MS = 30_000
const SEARCH_DELAY_MS = 300

const FETCHERS = {
  arrivals: fetchArrivals,
  departures: fetchDepartures,
  inhouse: fetchInHouse,
}

const EMPTY_TEXT = {
  arrivals: '오늘 도착 예정 예약이 없습니다',
  departures: '오늘 출발 예정 예약이 없습니다',
  inhouse: '투숙 중인 예약이 없습니다',
}

const ASSIGN_OPTIONS = [
  { label: '배정: 전체', value: 'all' },
  { label: '배정됨', value: 'assigned' },
  { label: '미배정', value: 'unassigned' },
]

const route = useRoute()
const router = useRouter()

const summary = ref(null)
const lists = ref({ arrivals: [], departures: [], inhouse: [] })
const loading = ref(true)
const keyword = ref(route.query.q ?? '')
let refreshTimer = null
let searchTimer = null
let requestNo = 0

const tab = computed(() => (FRONT_TABS.includes(route.query.tab) ? route.query.tab : 'arrivals'))
const filter = computed(() => ({
  q: (route.query.q ?? '').trim().toLowerCase(),
  assign: route.query.assign ?? 'all',
  request: route.query.request === '1',
  late: route.query.late === '1',
}))

const tabs = computed(() => [
  { key: 'arrivals', label: '도착', count: summary.value?.arrivals.total },
  { key: 'departures', label: '출발', count: summary.value?.departures.total },
  { key: 'inhouse', label: '투숙 중', count: summary.value?.inHouse },
])

const rows = computed(() => lists.value[tab.value].filter((row) => matches(row, filter.value)))
const isFiltered = computed(() =>
  Boolean(
    filter.value.q || filter.value.assign !== 'all' || filter.value.request || filter.value.late,
  ),
)

// 검색: 이름, 예약번호(StayLink 번호 포함), 연락처 뒤 4자리. 가린 연락처에도 뒤 4자리는 보임
function matches(row, { q, assign, request, late }) {
  if (q && !matchesKeyword(row, q)) {
    return false
  }
  if (tab.value === 'arrivals') {
    if (assign === 'assigned' && !row.room) {
      return false
    }
    if (assign === 'unassigned' && row.room) {
      return false
    }
    if (request && !row.specialRequest) {
      return false
    }
  }
  if (tab.value === 'departures' && late && !(row.lateMinutes > 0)) {
    return false
  }
  return true
}

function matchesKeyword(row, q) {
  if (row.guestName?.toLowerCase().includes(q)) {
    return true
  }
  if (
    row.reservationNo?.toLowerCase().includes(q) ||
    row.otaReservationNo?.toLowerCase().includes(q)
  ) {
    return true
  }
  return /^\d{4}$/.test(q) && (row.guestPhone ?? '').replace(/\D/g, '').endsWith(q)
}

async function load({ quiet = false } = {}) {
  const no = ++requestNo
  const current = tab.value
  if (!quiet) {
    loading.value = true
  }
  try {
    const [nextSummary, nextRows] = await Promise.all([fetchFrontSummary(), FETCHERS[current]()])
    if (no === requestNo) {
      summary.value = nextSummary
      lists.value = { ...lists.value, [current]: nextRows }
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

function changeQuery(changes) {
  router.replace({ query: { ...route.query, ...changes } })
}

function selectTab(key) {
  // 탭을 바꾸면 그 탭에만 있는 필터는 지운다
  router.replace({ query: { tab: key === 'arrivals' ? undefined : key, q: route.query.q } })
}

function selectSummary({ tab: key, query = {} }) {
  router.replace({ query: { tab: key === 'arrivals' ? undefined : key, ...query } })
}

function search(value) {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => changeQuery({ q: value.trim() || undefined }), SEARCH_DELAY_MS)
}

function clearFilters() {
  keyword.value = ''
  router.replace({ query: { tab: route.query.tab } })
}

watch(tab, () => load())
watch(
  () => route.query.q,
  (q) => {
    if ((q ?? '') !== keyword.value.trim()) {
      keyword.value = q ?? ''
    }
  },
)

onMounted(() => {
  load()
  // 화면에 있는 동안 30초마다(D-42). 예약 이벤트(계약 ④)는 다음 조회부터 보임
  refreshTimer = setInterval(() => load({ quiet: true }), REFRESH_MS)
})

onBeforeUnmount(() => {
  clearInterval(refreshTimer)
  clearTimeout(searchTimer)
})
</script>

<template>
  <PageHeader title="프론트" :description="summary ? formatBusinessDate(summary.businessDate) : ''">
    <template #actions>
      <span
        v-tooltip.bottom="
          summary?.unassignedArrivals ? PENDING_SCREENS.autoAssign : '미배정 도착 예약이 없습니다'
        "
      >
        <Button
          :label="`오늘 도착 자동 배정 ${summary?.unassignedArrivals ?? 0}`"
          severity="secondary"
          outlined
          disabled
        />
      </span>
      <span v-tooltip.bottom="PENDING_SCREENS.newReservation">
        <Button label="새 예약" icon="pi pi-plus" disabled />
      </span>
    </template>
  </PageHeader>

  <template v-if="summary">
    <FrontSummaryLine :summary="summary" @select="selectSummary" />
    <FrontWarningBands :summary="summary" />
  </template>

  <nav class="front-tabs">
    <button
      v-for="item in tabs"
      :key="item.key"
      type="button"
      :class="['front-tab', { 'is-active': tab === item.key }]"
      @click="selectTab(item.key)"
    >
      {{ item.label }}
      <span v-if="item.count !== undefined" class="tabular-nums">{{ item.count }}</span>
    </button>
  </nav>

  <div class="front-toolbar">
    <IconField class="front-search">
      <InputIcon class="pi pi-search" />
      <InputText
        v-model="keyword"
        placeholder="이름, 예약번호, 연락처 뒤 4자리"
        aria-label="예약 검색"
        fluid
        @update:model-value="search"
      />
    </IconField>
    <template v-if="tab === 'arrivals'">
      <Select
        :model-value="filter.assign"
        :options="ASSIGN_OPTIONS"
        option-label="label"
        option-value="value"
        aria-label="배정 여부"
        class="front-filter"
        @update:model-value="changeQuery({ assign: $event === 'all' ? undefined : $event })"
      />
      <label class="front-check">
        <Checkbox
          :model-value="filter.request"
          binary
          @update:model-value="changeQuery({ request: $event ? '1' : undefined })"
        />
        요청 있음
      </label>
    </template>
    <label v-if="tab === 'departures'" class="front-check">
      <Checkbox
        :model-value="filter.late"
        binary
        @update:model-value="changeQuery({ late: $event ? '1' : undefined })"
      />
      퇴실 지연
    </label>
  </div>

  <EmptyState v-if="!loading && rows.length === 0 && isFiltered" text="검색 결과가 없습니다">
    <Button label="검색어 지우기" text size="small" @click="clearFilters" />
  </EmptyState>
  <EmptyState v-else-if="!loading && rows.length === 0" :text="EMPTY_TEXT[tab]">
    <span v-if="tab === 'arrivals'" v-tooltip.top="PENDING_SCREENS.newReservation">
      <Button label="새 예약" text size="small" disabled />
    </span>
  </EmptyState>
  <ArrivalTable
    v-else-if="tab === 'arrivals' && summary"
    :rows="rows"
    :business-date="summary.businessDate"
    :night-audit-running="summary.nightAuditRunning"
    :loading="loading"
    @changed="load({ quiet: true })"
  />
  <DepartureTable
    v-else-if="tab === 'departures' && summary"
    :rows="rows"
    :night-audit-running="summary.nightAuditRunning"
    :loading="loading"
    @changed="load({ quiet: true })"
  />
  <InHouseTable v-else-if="tab === 'inhouse'" :rows="rows" :loading="loading" />
</template>

<style scoped>
.front-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.front-tab {
  display: flex;
  gap: 6px;
  padding: 8px 12px;
  margin-bottom: -1px;
  border: 0;
  border-bottom: 2px solid transparent;
  background: none;
  font: inherit;
  font-size: 14px;
  color: var(--p-pms-muted);
  cursor: pointer;
}

.front-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.front-toolbar {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 12px;
}

.front-search {
  width: 320px;
}

.front-filter {
  width: 140px;
}

.front-check {
  display: flex;
  align-items: center;
  gap: 6px;
  font-size: 14px;
  color: var(--p-pms-text);
}
</style>
