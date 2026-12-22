<!-- ROM-02 청소 배정 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave, onBeforeRouteUpdate, useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import DatePicker from 'primevue/datepicker'
import Message from 'primevue/message'
import Select from 'primevue/select'
import PageHeader from '@/common/components/PageHeader.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { EMPTY, formatBusinessDate } from '@/common/format'
import { findStatus } from '@/common/status'
import { notifySuccess } from '@/common/notify'
import { fetchHousekeepingTasks, saveHousekeepingAssignments } from '@/api/housekeeping'
import RoomTabs from '@/views/rooms/RoomTabs.vue'
import {
  STATUS_TABS,
  floorsText,
  isEditableTask,
  priorityText,
  skipText,
  toDate,
  toIso,
} from './housekeepingFormat'

const route = useRoute()
const router = useRouter()
const { banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const result = ref(null)
const loading = ref(true)
const saving = ref(false)
// 화면 안에서만 바꾼 담당·순서. 저장 전까지 서버에 보내지 않음
const drafts = ref({})
const selected = ref([])
const bulkAssignee = ref(null)
const datePickerKey = ref(0)

const statusKey = computed(() => route.query.status ?? '')
const assigneeKey = computed(() => route.query.assignee ?? '')
const dateQuery = computed(() => route.query.date ?? '')

const editable = computed(() => result.value?.editable === true)
const staff = computed(() => result.value?.staff ?? [])
const staffOptions = computed(() =>
  staff.value.map((member) => ({ label: member.name, value: member.userId })),
)
const assigneeFilterOptions = computed(() => [
  { label: '담당: 전체', value: '' },
  { label: '미배정', value: 'none' },
  ...staff.value.map((member) => ({ label: member.name, value: String(member.userId) })),
])

const tasks = computed(() => (result.value?.tasks ?? []).map(withDraft))
const visibleTasks = computed(() => {
  const tab = STATUS_TABS.find((item) => item.key === statusKey.value) ?? STATUS_TABS[0]
  return tasks.value.filter((task) => tab.match(task) && matchesAssignee(task))
})
const changedTasks = computed(() => tasks.value.filter((task) => isChanged(task)))
const selectableIds = computed(() =>
  visibleTasks.value
    .filter((task) => editable.value && isEditableTask(task))
    .map((task) => task.id),
)
const allSelected = computed(
  () =>
    selectableIds.value.length > 0 &&
    selectableIds.value.every((id) => selected.value.includes(id)),
)
const headerText = computed(() => {
  if (!result.value) {
    return ''
  }
  const date = formatBusinessDate(result.value.date)
  return `${date} · 작업 ${result.value.counts.all}, 직원 ${staff.value.length}명`
})
const readOnlyText = computed(() =>
  result.value?.date > result.value?.businessDate
    ? '아직 오지 않은 영업일 작업은 볼 수만 있습니다'
    : '지난 영업일 작업은 볼 수만 있습니다',
)
const datePicked = computed(() => (result.value ? toDate(result.value.date) : null))
const maxDate = computed(() => (result.value ? toDate(result.value.businessDate) : null))

function withDraft(task) {
  const draft = drafts.value[task.id]
  return draft ? { ...task, ...draft, original: task } : { ...task, original: task }
}

function isChanged(task, field) {
  const draft = drafts.value[task.id]
  if (!draft) {
    return false
  }
  if (field) {
    return draft[field] !== task.original[field]
  }
  return draft.assigneeId !== task.original.assigneeId || draft.seq !== task.original.seq
}

function matchesAssignee(task) {
  if (!assigneeKey.value) {
    return true
  }
  if (assigneeKey.value === 'none') {
    return task.assigneeId === null
  }
  return String(task.assigneeId) === assigneeKey.value
}

function setDraft(task, assigneeId, seq) {
  const original = task.original
  const next = { ...drafts.value }
  if (original.assigneeId === assigneeId && original.seq === seq) {
    delete next[task.id]
  } else {
    next[task.id] = { assigneeId, seq }
  }
  drafts.value = next
}

// 새 담당의 맨 뒤 순서
function nextSeq(assigneeId, exceptId) {
  const seqs = tasks.value
    .filter((task) => task.id !== exceptId && task.assigneeId === assigneeId && task.seq !== null)
    .map((task) => task.seq)
  return seqs.length === 0 ? 1 : Math.max(...seqs) + 1
}

function changeAssignee(task, assigneeId) {
  const id = assigneeId ?? null
  if (id === task.assigneeId) {
    return
  }
  setDraft(task, id, id === null ? null : nextSeq(id, task.id))
}

function assignSelected() {
  if (bulkAssignee.value === null) {
    return
  }
  for (const id of selected.value) {
    const task = tasks.value.find((item) => item.id === id)
    if (task) {
      changeAssignee(task, bulkAssignee.value)
    }
  }
  selected.value = []
}

function queueOf(task) {
  return tasks.value
    .filter((item) => item.assigneeId === task.assigneeId && isEditableTask(item))
    .sort((a, b) => (a.seq ?? Infinity) - (b.seq ?? Infinity) || a.id - b.id)
}

function canMove(task, step) {
  if (!editable.value || !isEditableTask(task) || task.assigneeId === null) {
    return false
  }
  const queue = queueOf(task)
  const index = queue.findIndex((item) => item.id === task.id)
  return index + step >= 0 && index + step < queue.length
}

function move(task, step) {
  const queue = queueOf(task)
  const index = queue.findIndex((item) => item.id === task.id)
  ;[queue[index], queue[index + step]] = [queue[index + step], queue[index]]
  const startedSeqs = tasks.value
    .filter((item) => item.assigneeId === task.assigneeId && !isEditableTask(item))
    .map((item) => item.seq ?? 0)
  const start = Math.max(0, ...startedSeqs) + 1
  queue.forEach((item, order) => setDraft(item, item.assigneeId, start + order))
}

function toggleAll(checked) {
  selected.value = checked ? [...selectableIds.value] : []
}

function toggle(id, checked) {
  selected.value = checked
    ? [...selected.value, id]
    : selected.value.filter((value) => value !== id)
}

function setQuery(changes) {
  return router.replace({ query: { ...route.query, ...changes } })
}

async function pickDate(value) {
  const iso = value ? toIso(value) : ''
  const failure = await setQuery({
    date: iso && iso !== result.value?.businessDate ? iso : undefined,
  })
  if (failure) {
    datePickerKey.value += 1
  }
}

function statusText(task) {
  const skip = skipText(task)
  return skip ? `· ${skip}` : ''
}

function openRoom(task) {
  router.push({ path: '/rooms/status', query: { room: task.roomNo } })
}

async function load() {
  loading.value = true
  try {
    result.value = await fetchHousekeepingTasks(dateQuery.value ? { date: dateQuery.value } : {})
    drafts.value = {}
    selected.value = []
  } catch (error) {
    if (error.response?.status !== 400) {
      throw error
    }
    result.value = null
    banner.value = { severity: 'warn', text: '날짜가 올바르지 않습니다. 날짜를 다시 고르십시오' }
  } finally {
    loading.value = false
  }
}

async function save() {
  clear()
  saving.value = true
  try {
    const body = changedTasks.value.map((task) => ({
      taskId: task.id,
      assigneeId: task.assigneeId,
      seq: task.seq,
      version: task.version,
    }))
    const saved = await saveHousekeepingAssignments(body)
    notifySuccess(`청소 배정 ${saved.savedCount}건을 저장했습니다`)
    await load()
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
      await load()
    }
  } finally {
    saving.value = false
  }
}

function confirmDiscard() {
  if (changedTasks.value.length === 0 || saving.value) {
    return true
  }
  return confirmAction({
    header: '이동 확인',
    message: '저장하지 않은 변경 내용이 사라집니다. 나가시겠습니까?',
    acceptLabel: '나가기',
  })
}

function warnUnload(event) {
  if (changedTasks.value.length > 0) {
    event.preventDefault()
  }
}

onBeforeRouteLeave(confirmDiscard)
onBeforeRouteUpdate((to, from) => to.query.date === from.query.date || confirmDiscard())

watch(dateQuery, () => {
  clear()
  load()
})
watch([statusKey, assigneeKey], () => {
  selected.value = []
})
onMounted(() => {
  window.addEventListener('beforeunload', warnUnload)
  load()
})
onBeforeUnmount(() => window.removeEventListener('beforeunload', warnUnload))
</script>

<template>
  <PageHeader title="청소 배정" :description="headerText">
    <template #actions>
      <Button
        label="변경 저장"
        :loading="saving"
        :disabled="!editable || changedTasks.length === 0"
        @click="save"
      />
    </template>
  </PageHeader>
  <RoomTabs />

  <Message v-if="banner" :severity="banner.severity" class="task-banner">
    {{ banner.text }}
  </Message>
  <Message v-if="result && !editable" severity="secondary" class="task-banner">
    {{ readOnlyText }}
  </Message>

  <div class="task-toolbar">
    <nav class="task-tabs">
      <button
        v-for="tab in STATUS_TABS"
        :key="tab.key"
        type="button"
        :class="['task-tab', { 'is-active': statusKey === tab.key }]"
        @click="setQuery({ status: tab.key || undefined })"
      >
        {{ tab.label }}
        <span class="tabular-nums">{{ result?.counts[tab.count] ?? 0 }}</span>
      </button>
    </nav>
    <Select
      :model-value="assigneeKey"
      :options="assigneeFilterOptions"
      option-label="label"
      option-value="value"
      size="small"
      placeholder="담당: 전체"
      aria-label="담당 필터"
      class="task-filter"
      @update:model-value="setQuery({ assignee: $event || undefined })"
    />
    <DatePicker
      :key="datePickerKey"
      :model-value="datePicked"
      :max-date="maxDate"
      date-format="yy.mm.dd"
      size="small"
      aria-label="작업 날짜"
      class="task-date"
      @update:model-value="pickDate"
    />
    <span class="task-bulk">
      <Select
        v-model="bulkAssignee"
        :options="staffOptions"
        option-label="label"
        option-value="value"
        placeholder="담당 선택"
        size="small"
        :disabled="!editable"
        aria-label="선택 담당"
      />
      <Button
        label="선택 담당 지정"
        severity="secondary"
        size="small"
        :disabled="selected.length === 0 || bulkAssignee === null"
        @click="assignSelected"
      />
    </span>
  </div>

  <div class="task-body">
    <DataTable
      :value="visibleTasks"
      :loading="loading"
      data-key="id"
      size="small"
      row-hover
      class="task-table"
      @row-click="openRoom($event.data)"
    >
      <template #empty>
        <span class="task-empty">청소 작업이 없습니다</span>
      </template>
      <Column class="col-check">
        <template #header>
          <Checkbox
            :model-value="allSelected"
            binary
            :disabled="selectableIds.length === 0"
            aria-label="전체 선택"
            @update:model-value="toggleAll"
          />
        </template>
        <template #body="{ data }">
          <Checkbox
            v-if="selectableIds.includes(data.id)"
            :model-value="selected.includes(data.id)"
            binary
            :aria-label="`${data.roomNo} 선택`"
            @click.stop
            @update:model-value="toggle(data.id, $event)"
          />
        </template>
      </Column>
      <Column header="호실">
        <template #body="{ data }">
          <span class="cell-room">{{ data.roomNo }}</span>
          <span class="cell-sub">{{ data.roomTypeCode }}</span>
        </template>
      </Column>
      <Column header="작업">
        <template #body="{ data }">
          {{ findStatus('housekeepingTaskType', data.taskType).label }}
        </template>
      </Column>
      <Column header="우선">
        <template #body="{ data }">
          <span :class="{ 'is-warn': data.priority.kind === 'ARRIVAL' }">
            {{ priorityText(data.priority) }}
          </span>
          <span v-if="data.priority.earlyCheckInRequested" class="cell-sub">얼리</span>
        </template>
      </Column>
      <Column header="상태">
        <template #body="{ data }">
          <StatusBadge type="housekeepingTask" :code="data.status" />
          <span class="cell-sub">{{ statusText(data) }}</span>
        </template>
      </Column>
      <Column header="담당" class="col-assignee">
        <template #body="{ data }">
          <Select
            v-if="editable && isEditableTask(data)"
            :model-value="data.assigneeId"
            :options="staffOptions"
            option-label="label"
            option-value="value"
            placeholder="지정"
            show-clear
            size="small"
            :aria-label="`${data.roomNo} 담당`"
            :class="{ 'is-changed': isChanged(data, 'assigneeId') }"
            @click.stop
            @update:model-value="changeAssignee(data, $event)"
          />
          <span v-else>{{ data.assigneeName ?? EMPTY }}</span>
        </template>
      </Column>
      <Column header="순서" class="col-seq">
        <template #body="{ data }">
          <span :class="['tabular-nums', { 'is-changed': isChanged(data, 'seq') }]">
            {{ data.seq ?? EMPTY }}
          </span>
          <span
            v-if="editable && isEditableTask(data) && data.assigneeId !== null"
            class="seq-moves"
          >
            <Button
              icon="pi pi-arrow-up"
              text
              size="small"
              :disabled="!canMove(data, -1)"
              :aria-label="`${data.roomNo} 순서 올리기`"
              @click.stop="move(data, -1)"
            />
            <Button
              icon="pi pi-arrow-down"
              text
              size="small"
              :disabled="!canMove(data, 1)"
              :aria-label="`${data.roomNo} 순서 내리기`"
              @click.stop="move(data, 1)"
            />
          </span>
        </template>
      </Column>
    </DataTable>

    <aside class="task-staff">
      <h2 class="staff-title">직원별 작업</h2>
      <button
        v-for="member in staff"
        :key="member.userId"
        type="button"
        :class="['staff-row', { 'is-active': assigneeKey === String(member.userId) }]"
        @click="setQuery({ assignee: String(member.userId) })"
      >
        <span class="staff-name">{{ member.name }}</span>
        <span class="tabular-nums">{{ member.taskCount }}건</span>
        <span class="staff-floors">{{ floorsText(member.floors) }}</span>
      </button>
      <p v-if="result && staff.length === 0" class="staff-empty">하우스키핑 계정이 없습니다</p>
    </aside>
  </div>
</template>

<style scoped>
.task-banner {
  margin-bottom: 12px;
}

.task-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.task-tabs {
  display: flex;
  gap: 4px;
}

.task-tab {
  display: inline-flex;
  gap: 6px;
  padding: 6px 10px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 6px;
  background: var(--p-surface-0);
  font-size: 13px;
  color: var(--p-pms-muted);
  cursor: pointer;
}

.task-tab.is-active {
  border-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.task-filter {
  width: 140px;
}

.task-date {
  width: 140px;
}

.task-bulk {
  display: inline-flex;
  gap: 6px;
  margin-left: auto;
}

.task-body {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.task-table {
  flex: 1;
  min-width: 0;
}

.task-empty {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.cell-room {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.cell-sub {
  margin-left: 6px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.is-warn {
  color: var(--p-pms-warn);
  font-weight: 500;
}

.is-changed {
  font-weight: 700;
}

:deep(.col-check) {
  width: 40px;
}

:deep(.col-assignee) {
  width: 160px;
}

:deep(.col-seq) {
  width: 120px;
}

.seq-moves {
  display: inline-flex;
  margin-left: 4px;
}

.task-staff {
  display: flex;
  flex-direction: column;
  gap: 4px;
  width: 240px;
  flex-shrink: 0;
  padding: 12px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 6px;
}

.staff-title {
  margin: 0 0 4px;
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-head);
}

.staff-row {
  display: flex;
  gap: 8px;
  padding: 4px 0;
  border: none;
  background: none;
  font-size: 13px;
  color: var(--p-pms-text);
  text-align: left;
  cursor: pointer;
}

.staff-row.is-active .staff-name {
  color: var(--p-primary-color);
  font-weight: 600;
}

.staff-floors {
  color: var(--p-pms-muted);
}

.staff-empty {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}
</style>
