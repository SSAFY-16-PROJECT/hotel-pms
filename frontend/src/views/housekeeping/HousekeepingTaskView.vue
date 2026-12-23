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
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { EMPTY } from '@/common/format'
import { findStatus } from '@/common/status'
import { notifySuccess } from '@/common/notify'
import { fetchHousekeepingTasks, saveHousekeepingAssignments } from '@/api/housekeeping'
import HkAssignButton from './HkAssignButton.vue'
import {
  STATUS_TABS,
  floorsText,
  isDoneTask,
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
const expanded = ref([])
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
const activeTab = computed(
  () => STATUS_TABS.find((item) => item.key === statusKey.value) ?? STATUS_TABS[0],
)
const collapsible = computed(() => statusKey.value === '')
const groups = computed(() => {
  const members = [
    { key: null, name: '미배정', floors: '' },
    ...staff.value.map((member) => ({
      key: member.userId,
      name: member.name,
      floors: floorsText(member.floors),
    })),
  ]
  const known = new Set(members.map((member) => member.key))
  for (const task of tasks.value) {
    if (!known.has(task.assigneeId)) {
      known.add(task.assigneeId)
      members.push({ key: task.assigneeId, name: task.assigneeName ?? EMPTY, floors: '' })
    }
  }
  return members.map(toGroup)
})
const shownGroups = computed(() => groups.value.filter((group) => group.matched > 0))
const visibleTasks = computed(() =>
  shownGroups.value.flatMap((group) => group.parts.flatMap((part) => part.rows)),
)
const doneRate = computed(() => {
  const counts = result.value?.counts
  return counts ? `완료 ${counts.done} / ${counts.all}` : ''
})
const summary = computed(() => {
  const counts = result.value?.counts
  if (!counts) {
    return []
  }
  return [
    { label: '남은 작업', value: counts.all - counts.done, note: `/ ${counts.all}` },
    { label: '미배정', value: counts.unassigned, tone: 'warn' },
    { label: '진행 중', value: counts.inProgress },
    { label: '완료', value: counts.done },
    { label: '직원', value: staff.value.length, note: '명' },
  ]
})
const selectedText = computed(() => {
  const rooms = tasks.value
    .filter((task) => selected.value.includes(task.id))
    .map((task) => task.roomNo)
  const shown = rooms.slice(0, 6).join(', ')
  return rooms.length > 6 ? `${shown} 외 ${rooms.length - 6}` : shown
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

function matchesAssignee(key) {
  if (!assigneeKey.value) {
    return true
  }
  if (assigneeKey.value === 'none') {
    return key === null
  }
  return String(key) === assigneeKey.value
}

function seqOrder(task) {
  return task.seq ?? Number.MAX_SAFE_INTEGER
}

function toGroup(member) {
  const id = String(member.key)
  const own = tasks.value
    .filter((task) => task.assigneeId === member.key)
    .sort((a, b) => seqOrder(a) - seqOrder(b))
  const doneCount = own.filter(isDoneTask).length
  const matched = matchesAssignee(member.key) ? own.filter(activeTab.value.match) : []
  const open = matched.filter((task) => !isDoneTask(task))
  const closed = matched.filter(isDoneTask)
  const isExpanded = expanded.value.includes(id)
  const parts = []
  if (!collapsible.value) {
    parts.push({ id, rows: matched, done: false })
  } else {
    if (open.length > 0) {
      parts.push({ id, rows: open, done: false })
    }
    if (isExpanded && closed.length > 0) {
      parts.push({ id: `${id}-done`, rows: closed, done: true })
    }
  }
  return {
    ...member,
    id,
    total: own.length,
    doneCount,
    left: own.length - doneCount,
    percent: own.length === 0 ? 0 : Math.round((doneCount / own.length) * 100),
    matched: matched.length,
    hiddenDone: collapsible.value ? closed.length : 0,
    isExpanded,
    parts,
  }
}

function toggleExpanded(id) {
  expanded.value = expanded.value.includes(id)
    ? expanded.value.filter((value) => value !== id)
    : [...expanded.value, id]
}

function toggleAssignee(group) {
  const value = group.key === null ? 'none' : group.id
  setQuery({ assignee: assigneeKey.value === value ? undefined : value })
}

function isActiveGroup(group) {
  return assigneeKey.value === (group.key === null ? 'none' : group.id)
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
  <header class="task-header">
    <h1 class="task-title">청소 배정</h1>
    <div v-for="item in summary" :key="item.label" class="task-summary">
      <span class="summary-label">{{ item.label }}</span>
      <span
        :class="['summary-value', 'tabular-nums', item.value > 0 && item.tone && `is-${item.tone}`]"
        >{{ item.value }}</span
      >
      <span v-if="item.note" class="summary-note tabular-nums">{{ item.note }}</span>
    </div>
    <div class="task-actions">
      <span v-if="changedTasks.length > 0" class="task-unsaved tabular-nums">
        저장 안 한 변경 {{ changedTasks.length }}건
      </span>
      <HkAssignButton
        v-if="editable"
        :unassigned-count="result.counts.unassigned"
        :housekeeper-count="staff.length"
      />
      <Button
        label="변경 저장"
        :loading="saving"
        :disabled="!editable || changedTasks.length === 0"
        @click="save"
      />
    </div>
  </header>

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
    <div class="task-bulk">
      <template v-if="selected.length > 0">
        <span class="bulk-count tabular-nums">{{ selected.length }}건 선택</span>
        <span class="bulk-rooms tabular-nums">{{ selectedText }}</span>
      </template>
      <Select
        v-model="bulkAssignee"
        :options="staffOptions"
        option-label="label"
        option-value="value"
        placeholder="담당 선택"
        size="small"
        :disabled="!editable"
        aria-label="선택 담당"
        class="bulk-select"
      />
      <Button
        label="선택 담당 지정"
        outlined
        size="small"
        :disabled="selected.length === 0 || bulkAssignee === null"
        @click="assignSelected"
      />
    </div>
  </div>

  <div class="task-body">
    <div class="task-list">
      <DataTable :value="[]" size="small" class="task-table task-head">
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
        </Column>
        <Column header="순서" class="col-seq" />
        <Column header="호실" class="col-room" />
        <Column header="작업" class="col-type" />
        <Column header="우선" class="col-priority" />
        <Column header="상태" class="col-status" />
        <Column header="담당" class="col-assignee" />
      </DataTable>
      <p v-if="!loading && shownGroups.length === 0" class="task-empty">청소 작업이 없습니다</p>

      <template v-for="group in shownGroups" :key="group.id">
        <h2 :class="['task-group', { 'is-warn': group.key === null }]">
          <span>{{ group.name }}</span>
          <span class="tabular-nums">남은 {{ group.left }}</span>
          <span v-if="group.key !== null" class="group-done tabular-nums">
            완료 {{ group.doneCount }}
          </span>
          <span class="group-note">
            {{ group.key === null ? '담당을 정하면 그 직원 묶음 맨 뒤로 갑니다' : group.floors }}
          </span>
        </h2>
        <template v-for="part in group.parts" :key="part.id">
          <button
            v-if="part.done"
            type="button"
            class="task-more"
            :aria-expanded="true"
            @click="toggleExpanded(group.id)"
          >
            <i class="pi pi-chevron-down" />
            완료한 작업 {{ group.hiddenDone }}건 접기
          </button>
          <DataTable
            :value="part.rows"
            :show-headers="false"
            data-key="id"
            size="small"
            row-hover
            :class="['task-table', { 'is-done': part.done }]"
            @row-click="openRoom($event.data)"
          >
            <Column class="col-check">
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
            <Column header="순서" class="col-seq">
              <template #body="{ data }">
                <div class="seq-cell">
                  <span
                    :class="['seq-no', 'tabular-nums', { 'is-changed': isChanged(data, 'seq') }]"
                  >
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
                      severity="secondary"
                      class="seq-button"
                      :disabled="!canMove(data, -1)"
                      :aria-label="`${data.roomNo} 순서 올리기`"
                      @click.stop="move(data, -1)"
                    />
                    <Button
                      icon="pi pi-arrow-down"
                      text
                      size="small"
                      severity="secondary"
                      class="seq-button"
                      :disabled="!canMove(data, 1)"
                      :aria-label="`${data.roomNo} 순서 내리기`"
                      @click.stop="move(data, 1)"
                    />
                  </span>
                </div>
              </template>
            </Column>
            <Column header="호실" class="col-room">
              <template #body="{ data }">
                <span class="cell-room tabular-nums">{{ data.roomNo }}</span>
                <span class="cell-sub">{{ data.roomTypeCode }}</span>
              </template>
            </Column>
            <Column header="작업" class="col-type">
              <template #body="{ data }">
                {{ findStatus('housekeepingTaskType', data.taskType).label }}
              </template>
            </Column>
            <Column header="우선" class="col-priority">
              <template #body="{ data }">
                <span :class="['tabular-nums', { 'is-warn': data.priority.kind === 'ARRIVAL' }]">
                  {{ priorityText(data.priority) }}
                </span>
                <span v-if="data.priority.earlyCheckInRequested" class="cell-sub">얼리</span>
              </template>
            </Column>
            <Column header="상태" class="col-status">
              <template #body="{ data }">
                <StatusBadge type="housekeepingTask" :code="data.status" />
                <span v-if="statusText(data)" class="cell-sub">{{ statusText(data) }}</span>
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
                  placeholder="담당 선택"
                  show-clear
                  size="small"
                  fluid
                  :aria-label="`${data.roomNo} 담당`"
                  :class="{ 'is-changed': isChanged(data, 'assigneeId') }"
                  @click.stop
                  @update:model-value="changeAssignee(data, $event)"
                />
                <span v-else>{{ data.assigneeName ?? EMPTY }}</span>
              </template>
            </Column>
          </DataTable>
        </template>
        <button
          v-if="group.hiddenDone > 0 && !group.isExpanded"
          type="button"
          class="task-more"
          :aria-expanded="false"
          @click="toggleExpanded(group.id)"
        >
          <i class="pi pi-chevron-right" />
          완료한 작업 {{ group.hiddenDone }}건 보기
        </button>
      </template>
    </div>

    <aside class="task-staff">
      <h2 class="staff-title">
        직원별 진행
        <span class="staff-rate tabular-nums">{{ doneRate }}</span>
      </h2>
      <button
        v-for="group in groups"
        :key="group.id"
        type="button"
        :class="[
          'staff-row',
          { 'is-active': isActiveGroup(group), 'is-warn': group.key === null && group.left > 0 },
        ]"
        :aria-pressed="isActiveGroup(group)"
        @click="toggleAssignee(group)"
      >
        <span class="staff-line">
          <span class="staff-name">{{ group.name }}</span>
          <span class="staff-count tabular-nums">
            <b :class="{ 'is-zero': group.left === 0 }">남은 {{ group.left }}</b>
            <template v-if="group.key !== null"> / {{ group.total }}</template>
          </span>
        </span>
        <span v-if="group.key !== null && group.total > 0" class="staff-bar">
          <i :style="{ width: `${group.percent}%` }" />
        </span>
      </button>
      <p v-if="result && staff.length === 0" class="staff-empty">하우스키핑 계정이 없습니다</p>
      <p class="staff-hint">이름을 누르면 그 묶음만 봅니다</p>
    </aside>
  </div>
</template>

<style scoped>
.task-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.task-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.task-summary {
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

.summary-value.is-warn {
  color: var(--p-pms-warn);
}

.summary-note {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.task-actions {
  display: flex;
  align-items: center;
  gap: 12px;
  margin-left: auto;
}

.task-unsaved {
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-warn);
}

.task-banner {
  margin-bottom: 12px;
}

.task-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 14px;
}

.task-tabs {
  display: flex;
  gap: 4px;
  margin-right: 4px;
}

.task-tab {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  height: 34px;
  padding: 0 12px;
  border: 1px solid var(--p-form-field-border-color);
  border-radius: 6px;
  background: var(--p-surface-0);
  font-size: 13px;
  color: var(--p-pms-text);
  cursor: pointer;
}

.task-tab span {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.task-tab.is-active {
  border-color: var(--p-primary-color);
  background: var(--p-primary-color);
  color: var(--p-primary-contrast-color);
  font-weight: 600;
}

.task-tab.is-active span {
  color: inherit;
}

.task-filter {
  width: 140px;
}

.task-date {
  width: 140px;
}

.task-body {
  display: flex;
  align-items: flex-start;
  gap: 16px;
}

.task-list {
  flex: 1;
  min-width: 0;
}

.task-bulk {
  display: flex;
  align-items: center;
  gap: 8px;
  min-width: 0;
  margin-left: auto;
  font-size: 13px;
}

.bulk-count {
  flex-shrink: 0;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.bulk-rooms {
  max-width: 180px;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  color: var(--p-pms-muted);
}

.bulk-select {
  width: 140px;
}

.task-group {
  display: flex;
  align-items: baseline;
  gap: 10px;
  margin: 22px 0 0;
  padding: 0 12px 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.task-group span + span {
  font-size: 13px;
}

.task-group.is-warn {
  color: var(--p-pms-warn);
}

.group-done {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.group-note {
  margin-left: auto;
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 12px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.task-more {
  display: flex;
  align-items: center;
  gap: 6px;
  width: 100%;
  height: 34px;
  padding: 0 12px 0 52px;
  border: 0;
  border-bottom: 1px solid var(--p-pms-line-row);
  background: none;
  font: inherit;
  font-size: 12px;
  color: var(--p-pms-muted);
  text-align: left;
  cursor: pointer;
}

.task-more:hover {
  color: var(--p-pms-strong);
}

.task-more .pi {
  font-size: 10px;
}

.task-table :deep(table) {
  table-layout: fixed;
}

.task-table :deep(tbody tr) {
  height: 44px;
  cursor: pointer;
}

.task-table.is-done :deep(tbody tr),
.task-table.is-done .cell-room {
  color: var(--p-pms-muted);
}

.task-table :deep(.col-check) {
  width: 40px;
}

.task-table :deep(.col-seq) {
  width: 96px;
}

.task-table :deep(.col-room) {
  width: 100px;
}

.task-table :deep(.col-type) {
  width: 92px;
}

.task-table :deep(.col-priority) {
  width: 112px;
}

.task-table :deep(.col-status) {
  width: 124px;
}

.task-table :deep(.col-assignee) {
  width: 160px;
}

.task-head :deep(tbody) {
  display: none;
}

.task-empty {
  margin: 0;
  padding: 14px 12px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.seq-cell {
  display: flex;
  align-items: center;
}

.seq-no {
  min-width: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.is-done .seq-no {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.seq-moves {
  display: inline-flex;
}

.seq-button {
  width: 26px;
  height: 26px;
  padding: 0;
}

.cell-room {
  font-size: 15px;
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

.task-staff {
  position: sticky;
  top: 16px;
  width: 240px;
  flex-shrink: 0;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
}

.staff-title {
  display: flex;
  align-items: baseline;
  gap: 6px;
  margin: 0;
  padding: 12px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.staff-rate {
  font-size: 12px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.staff-row {
  display: block;
  width: 100%;
  padding: 9px 16px;
  border: 0;
  border-bottom: 1px solid var(--p-pms-line-row);
  background: none;
  font: inherit;
  text-align: left;
  cursor: pointer;
}

.staff-row:hover,
.staff-row.is-active {
  background: var(--p-pms-subtle);
}

.staff-line {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
}

.staff-name {
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.staff-row.is-active .staff-name {
  color: var(--p-primary-color);
}

.staff-count {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.staff-count b {
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.staff-count b.is-zero {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.staff-row.is-warn .staff-name,
.staff-row.is-warn .staff-count b {
  color: var(--p-pms-warn);
}

.staff-bar {
  display: block;
  height: 4px;
  margin-top: 6px;
  border-radius: 2px;
  background: var(--p-pms-line-row);
}

.staff-bar i {
  display: block;
  height: 4px;
  border-radius: 2px;
  background: var(--p-primary-color);
}

.staff-empty,
.staff-hint {
  margin: 0;
  padding: 10px 16px;
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
