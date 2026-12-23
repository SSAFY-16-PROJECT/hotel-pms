<!-- SET-03 설정 — 감사 로그 -->
<script setup>
import { computed, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DatePicker from 'primevue/datepicker'
import Select from 'primevue/select'
import EmptyState from '@/common/components/EmptyState.vue'
import { EMPTY, formatDateTime } from '@/common/format'
import { fetchAuditLogs } from '@/api/auditLogs'
import { fetchRatePlans } from '@/api/ratePlans'
import { fetchRoomTypes } from '@/api/roomTypes'
import { fetchUsers } from '@/api/settings'
import { useHotelStore } from '@/stores/hotel'
import { addDays, toDate, toIso } from '@/views/reservations/reservationForm'
import {
  ACTION_LABELS,
  TARGET_LABELS,
  actionLabel,
  detailRows,
  summaryText,
  targetLink,
} from './auditFormat'

const PAGE_SIZE = 50
const RANGE_DAYS = 6
const ALL = 'ALL'
const SYSTEM_ACTORS = [
  { label: 'SYSTEM', value: 'SYSTEM' },
  { label: 'StayLink', value: 'OTA' },
  { label: 'AI', value: 'AI' },
]
const FILTER_KEYS = ['from', 'to', 'actor', 'action', 'type', 'targetId']

function options(allLabel, labels) {
  return [
    { label: allLabel, value: ALL },
    ...Object.entries(labels).map(([value, label]) => ({ label, value })),
  ]
}

const ACTION_OPTIONS = options('동작: 전체', ACTION_LABELS)
const TARGET_OPTIONS = options('대상: 전체', TARGET_LABELS)

const route = useRoute()
const router = useRouter()
const hotel = useHotelStore()

const result = ref({ content: [], totalElements: 0 })
const loading = ref(true)
const users = ref([])
const names = ref({ users: {}, roomTypes: {}, ratePlans: {} })
const openIds = ref({})
const picker = ref(null)
const draftRange = ref(null)
let requestNo = 0

const page = computed(() => {
  const value = Number(route.query.page)
  return Number.isInteger(value) && value > 0 ? value : 0
})
const today = computed(() => {
  const calendar = new Date().toLocaleDateString('en-CA', { timeZone: 'Asia/Seoul' })
  const business = hotel.setting?.currentBusinessDate
  return business && business > calendar ? business : calendar
})
const range = computed(() => {
  if (route.query.from && route.query.to) {
    return [toDate(route.query.from), toDate(route.query.to)]
  }
  const business = hotel.setting?.currentBusinessDate
  if (route.query.targetId || !business) {
    return null
  }
  return [toDate(addDays(business, -RANGE_DAYS)), toDate(today.value)]
})
const actorOptions = computed(() => [
  { label: '실행자: 전체', value: ALL },
  ...users.value
    .filter((user) => user.role !== 'SYSTEM')
    .map((user) => ({ label: user.name, value: String(user.id) })),
  ...SYSTEM_ACTORS,
])
const actor = computed(() => route.query.actor ?? ALL)
const action = computed(() => route.query.action ?? ALL)
const type = computed(() => route.query.type ?? ALL)
const filtered = computed(() => FILTER_KEYS.some((key) => route.query[key]))
const targetName = computed(() => {
  if (!route.query.targetId) {
    return ''
  }
  return (
    result.value.content[0]?.targetLabel ??
    `${TARGET_LABELS[route.query.type] ?? '대상'} #${route.query.targetId}`
  )
})

function actorParams() {
  const value = route.query.actor
  if (!value) {
    return {}
  }
  return SYSTEM_ACTORS.some((item) => item.value === value)
    ? { actorType: value }
    : { actorId: value }
}

async function load() {
  const no = ++requestNo
  loading.value = true
  try {
    const response = await fetchAuditLogs({
      from: route.query.from || undefined,
      to: route.query.to || undefined,
      ...actorParams(),
      action: route.query.action || undefined,
      targetType: route.query.type || undefined,
      targetId: route.query.targetId || undefined,
      page: page.value,
      size: PAGE_SIZE,
    })
    if (no === requestNo) {
      result.value = response
      openIds.value = {}
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

function toNames(items, key) {
  return Object.fromEntries(items.map((item) => [item.id, item[key]]))
}

async function loadNames() {
  const [userList, roomTypes, ratePlans] = await Promise.all([
    fetchUsers(),
    fetchRoomTypes(),
    fetchRatePlans(),
  ])
  users.value = userList
  names.value = {
    users: toNames(userList, 'name'),
    roomTypes: toNames(roomTypes, 'code'),
    ratePlans: toNames(ratePlans, 'code'),
  }
}

function update(changes) {
  const query = { ...route.query, ...changes, page: undefined }
  Object.keys(query).forEach((key) => {
    if (query[key] === undefined || query[key] === ALL) {
      delete query[key]
    }
  })
  router.replace({ query })
}

function changeRange(value) {
  draftRange.value = value
  if (value?.[0] && value[1]) {
    update({ from: toIso(value[0]), to: toIso(value[1]) })
  }
}

function pickToday() {
  update({ from: today.value, to: today.value })
  picker.value.overlayVisible = false
}

function changePage(event) {
  router.replace({ query: { ...route.query, page: event.page || undefined } })
}

function toggle(log) {
  const next = { ...openIds.value }
  if (next[log.id]) {
    delete next[log.id]
  } else {
    next[log.id] = true
  }
  openIds.value = next
}

function showTarget(log) {
  router.push({ query: { type: log.targetType, targetId: log.targetId } })
}

watch(() => route.query, load, { immediate: true })
onMounted(loadNames)
</script>

<template>
  <div class="audit-toolbar">
    <DatePicker
      ref="picker"
      :model-value="draftRange ?? range"
      selection-mode="range"
      date-format="yy.mm.dd"
      :manual-input="false"
      hide-on-range-selection
      show-icon
      show-button-bar
      placeholder="전체 기간"
      aria-label="기간"
      size="small"
      class="audit-range"
      @update:model-value="changeRange"
      @clear-click="update({ from: undefined, to: undefined })"
      @today-click="pickToday"
      @hide="draftRange = null"
    />
    <Select
      :model-value="actor"
      :options="actorOptions"
      option-label="label"
      option-value="value"
      aria-label="실행자"
      size="small"
      class="audit-select"
      @update:model-value="update({ actor: $event })"
    />
    <Select
      :model-value="action"
      :options="ACTION_OPTIONS"
      option-label="label"
      option-value="value"
      aria-label="동작"
      size="small"
      scroll-height="320px"
      class="audit-select"
      @update:model-value="update({ action: $event })"
    />
    <Select
      :model-value="type"
      :options="TARGET_OPTIONS"
      option-label="label"
      option-value="value"
      aria-label="대상"
      size="small"
      scroll-height="320px"
      class="audit-select"
      @update:model-value="update({ type: $event, targetId: undefined })"
    />
    <span v-if="targetName" class="audit-target">
      {{ targetName }}
      <button
        type="button"
        class="audit-target-clear"
        aria-label="대상 선택 해제"
        @click="update({ type: undefined, targetId: undefined })"
      >
        <i class="pi pi-times" />
      </button>
    </span>
    <span class="audit-count tabular-nums"
      >{{ result.totalElements.toLocaleString('ko-KR') }}건</span
    >
  </div>

  <DataTable
    :value="result.content"
    :loading="loading"
    :expanded-rows="openIds"
    data-key="id"
    size="small"
    lazy
    :paginator="result.totalElements > PAGE_SIZE"
    :rows="PAGE_SIZE"
    :first="page * PAGE_SIZE"
    :total-records="result.totalElements"
    row-hover
    class="audit-table"
    @page="changePage"
    @row-click="toggle($event.data)"
  >
    <template #empty>
      <EmptyState v-if="!loading" text="조건에 맞는 기록이 없습니다">
        <Button
          v-if="filtered"
          label="필터 초기화"
          severity="secondary"
          size="small"
          @click="router.replace({ query: {} })"
        />
      </EmptyState>
    </template>
    <Column class="col-toggle">
      <template #body="{ data }">
        <button
          type="button"
          class="audit-toggle"
          :aria-expanded="Boolean(openIds[data.id])"
          aria-label="변경 내용"
        >
          <i :class="['pi', openIds[data.id] ? 'pi-angle-down' : 'pi-angle-right']" />
        </button>
      </template>
    </Column>
    <Column header="시각" class="col-time">
      <template #body="{ data }">
        <span class="tabular-nums">{{ formatDateTime(data.createdAt) }}</span>
      </template>
    </Column>
    <Column header="실행자" class="col-actor">
      <template #body="{ data }">{{ data.actorName ?? EMPTY }}</template>
    </Column>
    <Column header="동작" class="col-action">
      <template #body="{ data }">{{ actionLabel(data.action) }}</template>
    </Column>
    <Column header="대상" class="col-target">
      <template #body="{ data }">
        <RouterLink v-if="targetLink(data)" :to="targetLink(data)" class="audit-link" @click.stop>
          {{ data.targetLabel }}
        </RouterLink>
        <template v-else>{{ data.targetLabel }}</template>
      </template>
    </Column>
    <Column header="내용">
      <template #body="{ data }">
        {{ summaryText(data, names) }}
        <span v-if="data.reason" class="audit-reason">({{ data.reason }})</span>
      </template>
    </Column>
    <template #expansion="{ data }">
      <div class="audit-detail">
        <div v-if="detailRows(data, names).length" class="audit-values">
          <table>
            <thead>
              <tr>
                <th>항목</th>
                <th>변경 전</th>
                <th>변경 후</th>
              </tr>
            </thead>
            <tbody>
              <tr v-for="row in detailRows(data, names)" :key="row.key">
                <td class="audit-field">{{ row.label }}</td>
                <td>{{ row.before }}</td>
                <td>{{ row.after }}</td>
              </tr>
            </tbody>
          </table>
        </div>
        <p v-else class="audit-none">바뀐 값이 없는 기록입니다</p>
        <p v-if="data.reason" class="audit-full-reason">사유: {{ data.reason }}</p>
        <Button
          v-if="!route.query.targetId"
          label="이 대상 기록만 보기"
          severity="secondary"
          outlined
          size="small"
          @click="showTarget(data)"
        />
      </div>
    </template>
  </DataTable>
</template>

<style scoped>
.audit-toolbar {
  display: flex;
  align-items: center;
  flex-wrap: wrap;
  gap: 8px;
  margin-bottom: 12px;
}

.audit-range {
  width: 230px;
}

.audit-select {
  width: 150px;
}

.audit-target {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.audit-target-clear,
.audit-toggle {
  display: inline-flex;
  align-items: center;
  justify-content: center;
  width: 24px;
  height: 24px;
  padding: 0;
  border: 0;
  background: none;
  color: var(--p-pms-muted);
  cursor: pointer;
}

.audit-target-clear .pi {
  font-size: 11px;
}

.audit-count {
  margin-left: auto;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.audit-table :deep(table) {
  table-layout: fixed;
}

.audit-table :deep(tbody tr) {
  cursor: pointer;
}

.audit-table :deep(tbody > tr > td) {
  height: 36px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.audit-table :deep(tr.p-datatable-row-expansion) {
  cursor: default;
}

.audit-table :deep(.col-toggle) {
  width: 40px;
}

.audit-table :deep(.col-time) {
  width: 150px;
}

.audit-table :deep(.col-actor) {
  width: 100px;
}

.audit-table :deep(.col-action) {
  width: 120px;
}

.audit-table :deep(.col-target) {
  width: 220px;
}

.audit-link {
  color: var(--p-primary-color);
}

.audit-reason {
  color: var(--p-pms-muted);
}

.audit-detail {
  display: flex;
  flex-direction: column;
  align-items: flex-start;
  gap: 10px;
  padding: 8px 0 12px 40px;
  white-space: normal;
}

.audit-values {
  max-height: 320px;
  overflow-y: auto;
}

.audit-values table {
  border-collapse: collapse;
}

.audit-values th,
.audit-values td {
  min-width: 140px;
  max-width: 420px;
  height: 28px;
  padding: 0 24px 0 0;
  font-size: 13px;
  text-align: left;
  overflow-wrap: anywhere;
}

.audit-values th {
  font-weight: 500;
  color: var(--p-pms-muted);
}

.audit-field {
  color: var(--p-pms-muted);
}

.audit-none,
.audit-full-reason {
  margin: 0;
  font-size: 13px;
}

.audit-none {
  color: var(--p-pms-muted);
}
</style>
