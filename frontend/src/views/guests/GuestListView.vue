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
import PageHeader from '@/common/components/PageHeader.vue'
import { EMPTY } from '@/common/format'
import { formatCount } from './guestFormat'
import { fetchGuests } from '@/api/guests'
import ReservationGuestTabs from './ReservationGuestTabs.vue'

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
  <PageHeader title="게스트" />
  <ReservationGuestTabs />

  <div class="guest-toolbar">
    <IconField class="guest-search">
      <InputIcon class="pi pi-search" />
      <InputText
        v-model="keyword"
        placeholder="이름, 이메일, 연락처"
        aria-label="게스트 검색"
        fluid
        @update:model-value="search"
      />
    </IconField>
    <span class="guest-count tabular-nums">{{ formatCount(result.totalElements, '명') }}</span>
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
    <Column header="이름">
      <template #body="{ data }">
        <div>{{ data.guestName }}</div>
        <div v-if="data.nameKo && data.nameEn" class="guest-sub">{{ data.nameEn }}</div>
      </template>
    </Column>
    <Column header="국적">
      <template #body="{ data }">{{ data.nationality ?? EMPTY }}</template>
    </Column>
    <Column header="연락처">
      <template #body="{ data }">
        <span class="tabular-nums">{{ data.phone }}</span>
      </template>
    </Column>
    <Column header="이메일">
      <template #body="{ data }">
        <div>{{ data.email ?? EMPTY }}</div>
        <div v-if="data.otaTempEmail" class="guest-sub">OTA 임시 이메일</div>
      </template>
    </Column>
    <Column header="방문" class="guest-number">
      <template #body="{ data }">{{ formatCount(data.visitCount, '회') }}</template>
    </Column>
    <Column header="최근 투숙" class="guest-number">
      <template #body="{ data }"><DateText :value="data.lastStayDate" /></template>
    </Column>
  </DataTable>
</template>

<style scoped>
.guest-toolbar {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 12px;
}

.guest-search {
  width: 320px;
}

.guest-count {
  margin-left: auto;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.guest-table :deep(tbody tr) {
  cursor: pointer;
}

.guest-table :deep(.guest-number) {
  text-align: right;
}

.guest-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
