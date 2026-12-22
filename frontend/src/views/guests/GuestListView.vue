<!-- GST-01 게스트 목록 -->
<script setup>
import { computed, onBeforeUnmount, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import IconField from 'primevue/iconfield'
import InputIcon from 'primevue/inputicon'
import InputText from 'primevue/inputtext'
import DateText from '@/common/components/DateText.vue'
import EmptyState from '@/common/components/EmptyState.vue'
import { EMPTY } from '@/common/format'
import { formatCount } from './guestFormat'
import { fetchGuests } from '@/api/guests'

const PAGE_SIZE = 20
const SEARCH_DELAY_MS = 300

const route = useRoute()
const router = useRouter()

const keyword = ref(route.query.q ?? '')
const result = ref({ content: [], totalElements: 0 })
const loading = ref(true)
let searchTimer = null
let requestNo = 0

const page = computed(() => {
  const value = Number(route.query.page)
  return Number.isInteger(value) && value > 0 ? value : 0
})

async function load() {
  const no = ++requestNo
  loading.value = true
  try {
    const response = await fetchGuests({
      q: route.query.q || undefined,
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

function search(value) {
  clearTimeout(searchTimer)
  searchTimer = setTimeout(() => {
    router.replace({ query: { q: value.trim() || undefined } })
  }, SEARCH_DELAY_MS)
}

function changePage(event) {
  router.replace({ query: { ...route.query, page: event.page || undefined } })
}

function openGuest(guest) {
  router.push(`/guests/${guest.guestId}`)
}

watch(
  () => [route.query.q, route.query.page],
  () => {
    const q = route.query.q ?? ''
    if (q !== keyword.value.trim()) {
      keyword.value = q
    }
    load()
  },
  { immediate: true },
)

onBeforeUnmount(() => clearTimeout(searchTimer))
</script>

<template>
  <header class="guest-header">
    <h1 class="guest-title">게스트</h1>
    <div class="guest-summary">
      <span class="summary-label">{{ route.query.q ? '검색 결과' : '전체' }}</span>
      <span class="summary-value tabular-nums">{{ formatCount(result.totalElements, '명') }}</span>
    </div>
  </header>

  <div class="guest-toolbar">
    <IconField class="guest-search">
      <InputIcon class="pi pi-search" />
      <InputText
        v-model="keyword"
        placeholder="이름, 이메일, 연락처"
        aria-label="게스트 검색"
        size="small"
        fluid
        @update:model-value="search"
      />
    </IconField>
  </div>

  <DataTable
    :value="result.content"
    :loading="loading"
    data-key="guestId"
    size="small"
    lazy
    :paginator="result.totalElements > PAGE_SIZE"
    :rows="PAGE_SIZE"
    :first="page * PAGE_SIZE"
    :total-records="result.totalElements"
    row-hover
    class="guest-table"
    @page="changePage"
    @row-click="openGuest($event.data)"
  >
    <template #empty>
      <EmptyState v-if="!loading" text="검색 결과가 없습니다" />
    </template>
    <Column header="이름" class="col-name">
      <template #body="{ data }">
        <div class="guest-name">{{ data.guestName }}</div>
        <div v-if="data.nameKo && data.nameEn" class="guest-sub">{{ data.nameEn }}</div>
      </template>
    </Column>
    <Column header="국적" class="col-nation">
      <template #body="{ data }">
        <span :class="{ 'guest-muted': !data.nationality }">{{ data.nationality ?? EMPTY }}</span>
      </template>
    </Column>
    <Column header="연락처" class="col-phone">
      <template #body="{ data }">
        <span class="tabular-nums">{{ data.phone }}</span>
      </template>
    </Column>
    <Column header="이메일">
      <template #body="{ data }">
        <span :class="{ 'guest-muted': !data.email }">{{ data.email ?? EMPTY }}</span>
        <span v-if="data.otaTempEmail" class="guest-sub"> · OTA 임시 이메일</span>
      </template>
    </Column>
    <Column header="방문" class="col-visit">
      <template #body="{ data }">
        <span :class="{ 'guest-muted': !data.visitCount }">{{ formatCount(data.visitCount, '회') }}</span>
      </template>
    </Column>
    <Column header="최근 투숙" class="col-last">
      <template #body="{ data }"><DateText :value="data.lastStayDate" /></template>
    </Column>
  </DataTable>
</template>

<style scoped>
.guest-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.guest-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-summary {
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

.guest-toolbar {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.guest-search {
  width: 320px;
}

.guest-table :deep(table) {
  table-layout: fixed;
}

.guest-table :deep(tbody tr) {
  height: 44px;
  cursor: pointer;
}

.guest-table :deep(th),
.guest-table :deep(td) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.guest-table :deep(.col-name) {
  width: 260px;
}

.guest-table :deep(.col-nation) {
  width: 80px;
}

.guest-table :deep(.col-phone) {
  width: 170px;
}

.guest-table :deep(.col-visit) {
  width: 90px;
  text-align: right;
}

.guest-table :deep(.col-last) {
  width: 160px;
  text-align: right;
}

.guest-name {
  overflow: hidden;
  text-overflow: ellipsis;
  font-size: 14px;
  font-weight: 500;
  line-height: 17px;
  color: var(--p-pms-strong);
}

.guest-sub {
  font-size: 12px;
  line-height: 15px;
  color: var(--p-pms-muted);
}

.guest-muted {
  color: var(--p-pms-muted);
}
</style>
