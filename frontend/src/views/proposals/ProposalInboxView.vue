<!-- AI-01 승인함 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Message from 'primevue/message'
import EmptyState from '@/common/components/EmptyState.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { approveProposals, fetchProposals } from '@/api/proposals'
import { useHotelStore } from '@/stores/hotel'
import { useProposalStore } from '@/stores/proposals'
import ProposalDoneTable from './ProposalDoneTable.vue'
import ProposalPanel from './ProposalPanel.vue'
import ProposalRejectDialog from './ProposalRejectDialog.vue'
import ProposalTable from './ProposalTable.vue'
import {
  DONE_STATUSES,
  DONE_TAB,
  OPEN_STATUSES,
  PROPOSAL_KINDS,
  contextText,
  emptyText,
  isStaleBatch,
} from './proposalFormat'

const REFRESH_MS = 30_000
const PAGE_SIZE = 50

const route = useRoute()
const router = useRouter()
const hotel = useHotelStore()
const proposals = useProposalStore()

const rows = ref([])
const doneResult = ref({ content: [], totalElements: 0 })
const loading = ref(true)
const selected = ref([])
const activeId = ref(null)
const now = ref(Date.now())
const approving = ref(false)
const rejectVisible = ref(false)
const rejectIds = ref([])
let refreshTimer = null
let requestNo = 0

// URL: ?kind=ROOM_ASSIGN(종류 탭, 기본), ?tab=DONE(처리 완료), ?batchId=(한 묶음만), ?id=(그 제안 상세를 엶)
const tab = computed(() => {
  if (route.query.tab === DONE_TAB) {
    return DONE_TAB
  }
  return PROPOSAL_KINDS.some((item) => item.kind === route.query.kind) ? route.query.kind : 'ROOM_ASSIGN'
})
const batchId = computed(() => route.query.batchId || undefined)
const donePage = computed(() => {
  const value = Number(route.query.page)
  return Number.isInteger(value) && value > 0 ? value : 0
})
const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)

const tabs = computed(() => [
  ...PROPOSAL_KINDS.map((item) => ({
    key: item.kind,
    label: item.label,
    count: proposals.kindSummary(item.kind)?.proposedCount ?? 0,
  })),
  { key: DONE_TAB, label: '처리 완료' },
])

const latestBatch = computed(() =>
  tab.value === DONE_TAB ? null : (proposals.kindSummary(tab.value)?.latestBatch ?? null),
)
const context = computed(() => contextText(tab.value, latestBatch.value))
const contextStale = computed(() => isStaleBatch(latestBatch.value, now.value))

async function load({ quiet = false } = {}) {
  const no = ++requestNo
  const current = tab.value
  if (!quiet) {
    loading.value = true
  }
  try {
    if (!businessDate.value) {
      await hotel.load()
    }
    const [, result] = await Promise.all([proposals.refresh(), fetchTab(current)])
    if (no !== requestNo) {
      return
    }
    now.value = Date.now()
    if (current === DONE_TAB) {
      doneResult.value = result
    } else {
      rows.value = result.content
      // 처리됐거나 사라진 행은 선택에서 뺌
      const selectable = new Set(result.content.filter((row) => row.selectable).map((row) => row.id))
      selected.value = selected.value.filter((id) => selectable.has(id))
    }
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

// 종류 탭은 현재 영업일 대상만(지난 실패 행은 숨김). 묶음으로 열면 날짜를 보지 않음
function fetchTab(current) {
  if (current === DONE_TAB) {
    return fetchProposals({ status: DONE_STATUSES, page: donePage.value, size: PAGE_SIZE })
  }
  return fetchProposals({
    kind: current,
    status: OPEN_STATUSES,
    date: batchId.value ? undefined : businessDate.value,
    batchId: batchId.value,
    size: 200,
  })
}

function selectTab(key) {
  selected.value = []
  activeId.value = null
  router.replace({ query: key === DONE_TAB ? { tab: DONE_TAB } : { kind: key } })
}

function changeDonePage(page) {
  router.replace({ query: { ...route.query, page: page || undefined } })
}

function clearBatch() {
  router.replace({ query: { kind: tab.value } })
}

function open(row) {
  activeId.value = row.id
}

// (5) 선택 N건 승인: 건마다 따로 처리하고 결과를 모아 보여 줌(D-37)
async function approveSelected() {
  approving.value = true
  try {
    const result = await approveProposals(selected.value)
    if (result.appliedCount === 0) {
      notifyWarn('적용하지 못했습니다. 각 행의 사유를 확인하십시오.')
    } else if (result.failedCount > 0) {
      notifyWarn(`${result.appliedCount}건 적용, ${result.failedCount}건 실패`)
    } else {
      notifySuccess(`${result.appliedCount}건 적용`)
    }
    selected.value = []
    await load({ quiet: true })
  } finally {
    approving.value = false
  }
}

function openReject(ids) {
  rejectIds.value = ids
  rejectVisible.value = true
}

async function afterReject() {
  selected.value = selected.value.filter((id) => !rejectIds.value.includes(id))
  if (rejectIds.value.includes(activeId.value)) {
    activeId.value = null
  }
  await load({ quiet: true })
}

// 한 건 승인 뒤 다음 대기 제안을 자동 선택
async function afterApprove(result) {
  activeId.value = result.nextProposalId
  await load({ quiet: true })
}

watch(
  () => [tab.value, batchId.value, donePage.value],
  () => load(),
)

// 비서의 "승인함에서 열기"(AI-02)
watch(
  () => route.query.id,
  (id) => {
    const value = Number(id)
    if (Number.isInteger(value) && value > 0) {
      activeId.value = value
    }
  },
  { immediate: true },
)

onMounted(() => {
  load()
  refreshTimer = setInterval(() => load({ quiet: true }), REFRESH_MS)
})

onBeforeUnmount(() => clearInterval(refreshTimer))
</script>

<template>
  <PageHeader title="승인함" :description="`승인 대기 ${proposals.proposedCount}건`" />

  <nav class="proposal-tabs">
    <button
      v-for="item in tabs"
      :key="item.key"
      type="button"
      :class="['proposal-tab', { 'is-active': tab === item.key }]"
      @click="selectTab(item.key)"
    >
      {{ item.label }}
      <span v-if="item.count !== undefined" class="tabular-nums">{{ item.count }}</span>
    </button>
  </nav>

  <template v-if="tab !== DONE_TAB">
    <div class="proposal-toolbar">
      <span class="proposal-context">{{ context }}</span>
      <Button
        v-if="batchId"
        label="묶음 전체 보기 해제"
        icon="pi pi-times"
        text
        size="small"
        @click="clearBatch"
      />
      <div class="proposal-actions">
        <Button
          label="선택 거절"
          severity="secondary"
          outlined
          :disabled="selected.length === 0 || approving"
          @click="openReject([...selected])"
        />
        <Button
          :label="`선택 ${selected.length}건 승인`"
          :disabled="selected.length === 0"
          :loading="approving"
          @click="approveSelected"
        />
      </div>
    </div>
    <Message v-if="contextStale && rows.length > 0" severity="warn" size="small" class="proposal-stale">
      객실 상태가 바뀌었을 수 있습니다. 승인 시 다시 확인합니다.
    </Message>

    <div :class="['proposal-body', { 'has-panel': activeId }]">
      <div class="proposal-list">
        <EmptyState v-if="!loading && rows.length === 0" :text="emptyText(tab)" />
        <ProposalTable
          v-else
          v-model:selected="selected"
          :kind="tab"
          :rows="rows"
          :loading="loading"
          :active-id="activeId"
          @open="open"
        />
      </div>
      <ProposalPanel
        v-if="activeId"
        :key="activeId"
        :proposal-id="activeId"
        @approved="afterApprove"
        @reject="openReject([$event.id])"
        @changed="load({ quiet: true })"
      />
    </div>
    <ProposalRejectDialog
      v-model:visible="rejectVisible"
      :ids="rejectIds"
      :kind="tab"
      @rejected="afterReject"
    />
  </template>

  <template v-else>
    <EmptyState v-if="!loading && doneResult.totalElements === 0" :text="emptyText(DONE_TAB)" />
    <ProposalDoneTable
      v-else
      :result="doneResult"
      :page-size="PAGE_SIZE"
      :page="donePage"
      :loading="loading"
      @page="changeDonePage"
    />
  </template>
</template>

<style scoped>
.proposal-tabs {
  display: flex;
  gap: 4px;
  margin-bottom: 12px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.proposal-tab {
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

.proposal-tab.is-active {
  border-bottom-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.proposal-toolbar {
  display: flex;
  align-items: center;
  gap: 12px;
  min-height: 32px;
  margin-bottom: 12px;
}

.proposal-actions {
  display: flex;
  gap: 8px;
  margin-left: auto;
}

.proposal-body {
  display: grid;
  grid-template-columns: 1fr;
  align-items: start;
}

.proposal-body.has-panel {
  grid-template-columns: minmax(0, 1fr) 320px;
}

.proposal-list {
  min-width: 0;
}

.proposal-context {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.proposal-stale {
  margin-bottom: 12px;
}
</style>
