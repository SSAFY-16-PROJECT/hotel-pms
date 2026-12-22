<!-- HKM-01 내 청소 목록(하우스키핑 휴대폰) -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Menu from 'primevue/menu'
import { formatMonthDay, formatTime } from '@/common/format'
import { findStatus } from '@/common/status'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { notifySuccess, notifyWarn } from '@/common/notify'
import { useAuthStore } from '@/stores/auth'
import { fetchMyTasks, finishTask, skipTask, startTask } from '@/api/housekeeping'
import HkIssueSheet from './HkIssueSheet.vue'
import HkTaskSheet from './HkTaskSheet.vue'
import { arrivalText, isFinished, isNetworkError, isWaiting } from './hkFormat'

const REFRESH_MS = 60_000
const TAP_LOCK_MS = 1_000

const router = useRouter()
const auth = useAuthStore()
const { confirmAction } = useConfirmAction()

const result = ref(null)
const now = ref(new Date())
const busyId = ref(null)
const locked = ref(false)
const showFinished = ref(false)
const sheetTask = ref(null)
const sheetVisible = ref(false)
const issueVisible = ref(false)
const userMenu = ref(null)
let refreshTimer = null
let lockTimer = null

const tasks = computed(() => result.value?.tasks ?? [])
const current = computed(() => tasks.value.find((task) => task.status === 'IN_PROGRESS') ?? null)
const waiting = computed(() => tasks.value.filter(isWaiting))
const finished = computed(() => tasks.value.filter(isFinished))
const subtitle = computed(() => {
  if (!result.value) {
    return ''
  }
  const { businessDate, userName, totalCount, remainingCount } = result.value
  return `${formatMonthDay(businessDate)} ${formatTime(now.value.toISOString())}, ${userName} · 남은 작업 ${remainingCount}/${totalCount}`
})
const waitingGuide = computed(() => {
  if (waiting.value.length === 0) {
    return ''
  }
  const after = current.value ? ` · ${current.value.roomNo} 완료 후 순서대로` : ''
  return `대기 ${waiting.value.length}${after}`
})
const menuItems = [{ label: '로그아웃', command: logout }]

function taskTypeLabel(task) {
  return findStatus('housekeepingTaskType', task.taskType).label
}

function finishedText(task) {
  if (task.status === 'SKIPPED') {
    const reason = task.skipReason
      ? findStatus('housekeepingSkipReason', task.skipReason).label
      : ''
    return `건너뜀 · ${reason}`
  }
  return `${formatTime(task.doneAt)} 완료`
}

async function load() {
  result.value = await fetchMyTasks()
  now.value = new Date()
}

async function refresh() {
  try {
    await load()
  } catch (error) {
    if (isNetworkError(error)) {
      notifyWarn('연결이 끊겼습니다')
    }
  }
}

async function run(task, action, doneText) {
  if (locked.value) {
    return
  }
  locked.value = true
  busyId.value = task.id
  try {
    await action()
    if (doneText) {
      notifySuccess(doneText)
    }
    await load()
  } catch (error) {
    if (isNetworkError(error)) {
      notifyWarn('연결이 끊겼습니다. 다시 누르십시오.')
      return
    }
    if (!error.handled && error.response?.data?.message) {
      notifyWarn(error.response.data.message)
    }
    await load()
  } finally {
    busyId.value = null
    lockTimer = setTimeout(() => {
      locked.value = false
    }, TAP_LOCK_MS)
  }
}

function start(task) {
  run(task, () => startTask(task.id))
}

function finish(task) {
  run(task, () => finishTask(task.id), `${task.roomNo}호 청소를 완료했습니다`)
}

async function skip({ task, reason }) {
  const ok = await confirmAction({
    header: `${task.roomNo}호 건너뛰기`,
    message: `${task.roomNo}호를 건너뜁니다. 호실은 청소 필요로 남습니다.`,
    acceptLabel: '건너뛰기',
    severity: 'warn',
  })
  if (ok) {
    run(task, () => skipTask(task.id, reason), `${task.roomNo}호를 건너뛰었습니다`)
  }
}

function openSheet(task) {
  sheetTask.value = task
  sheetVisible.value = true
}

function openIssue(task) {
  sheetTask.value = task
  issueVisible.value = true
}

async function logout() {
  await auth.logout()
  router.replace('/login')
}

function reloadWhenVisible() {
  if (document.visibilityState === 'visible') {
    refresh()
  }
}

onMounted(() => {
  refresh()
  refreshTimer = setInterval(refresh, REFRESH_MS)
  document.addEventListener('visibilitychange', reloadWhenVisible)
})

onBeforeUnmount(() => {
  clearInterval(refreshTimer)
  clearTimeout(lockTimer)
  document.removeEventListener('visibilitychange', reloadWhenVisible)
})
</script>

<template>
  <main class="hk-page">
    <header class="hk-header">
      <h1 class="hk-title">내 청소</h1>
      <button type="button" class="hk-user" @click="userMenu.toggle($event)">
        {{ subtitle }}
      </button>
      <Menu ref="userMenu" :model="menuItems" popup />
    </header>

    <p v-if="result && tasks.length === 0" class="hk-empty">오늘 배정된 청소가 없습니다</p>

    <section v-if="current" class="hk-card is-current">
      <div class="card-head">
        <span class="card-room">{{ current.roomNo }}</span>
        <span class="card-sub">{{ current.roomTypeCode }} · {{ taskTypeLabel(current) }}</span>
        <Button
          icon="pi pi-ellipsis-h"
          text
          rounded
          class="card-more"
          aria-label="더보기"
          @click="openSheet(current)"
        />
      </div>
      <p class="card-info">청소 중 {{ formatTime(current.startedAt) }}~</p>
      <p v-if="current.arrival" class="card-warn">{{ arrivalText(current.arrival, now) }}</p>
      <p v-if="current.roomMemo" class="card-memo">{{ current.roomMemo }}</p>
      <Button
        label="완료"
        fluid
        class="card-action"
        :loading="busyId === current.id"
        :disabled="locked"
        @click="finish(current)"
      />
    </section>

    <p v-if="waitingGuide" class="hk-guide">{{ waitingGuide }}</p>

    <section v-for="(task, index) in waiting" :key="task.id" class="hk-card">
      <div class="card-head">
        <span class="card-room">{{ task.roomNo }}</span>
        <span class="card-sub">{{ task.roomTypeCode }} · {{ taskTypeLabel(task) }}</span>
        <Button
          icon="pi pi-ellipsis-h"
          text
          rounded
          class="card-more"
          aria-label="더보기"
          @click="openSheet(task)"
        />
      </div>
      <p v-if="task.arrival" class="card-warn">{{ arrivalText(task.arrival, now) }}</p>
      <p v-if="task.roomMemo" class="card-memo">{{ task.roomMemo }}</p>
      <Button
        v-if="!current"
        label="시작"
        fluid
        :severity="index === 0 ? undefined : 'secondary'"
        class="card-action"
        :loading="busyId === task.id"
        :disabled="locked"
        @click="start(task)"
      />
    </section>

    <section v-if="finished.length > 0" class="hk-finished">
      <button type="button" class="finished-toggle" @click="showFinished = !showFinished">
        완료 {{ finished.length }}
        <i :class="['pi', showFinished ? 'pi-chevron-up' : 'pi-chevron-down']" />
      </button>
      <ul v-if="showFinished" class="finished-list">
        <li v-for="task in finished" :key="task.id" class="finished-row">
          <span class="finished-room">{{ task.roomNo }}</span>
          <span>{{ taskTypeLabel(task) }}</span>
          <span class="finished-text">{{ finishedText(task) }}</span>
        </li>
      </ul>
    </section>

    <HkTaskSheet
      v-model:visible="sheetVisible"
      :task="sheetTask"
      @skip="skip"
      @report="openIssue"
    />
    <HkIssueSheet v-model:visible="issueVisible" :task="sheetTask" @saved="refresh" />
  </main>
</template>

<style scoped>
.hk-page {
  display: flex;
  flex-direction: column;
  gap: 12px;
  max-width: 430px;
  margin: 0 auto;
  padding: 16px;
}

.hk-header {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.hk-title {
  margin: 0;
  font-size: 20px;
  font-weight: 700;
  color: var(--p-pms-strong);
}

.hk-user {
  min-height: 44px;
  padding: 0;
  border: none;
  background: none;
  font-size: 14px;
  color: var(--p-pms-muted);
  text-align: left;
  cursor: pointer;
}

.hk-empty {
  margin: 32px 0;
  font-size: 15px;
  color: var(--p-pms-muted);
  text-align: center;
}

.hk-card {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 14px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
}

.hk-card.is-current {
  border-color: var(--p-primary-color);
}

.card-head {
  display: flex;
  align-items: center;
  gap: 8px;
}

.card-room {
  font-size: 24px;
  font-weight: 700;
  color: var(--p-pms-strong);
}

.card-sub {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.card-more {
  width: 44px;
  height: 44px;
  margin-left: auto;
}

.card-info,
.card-warn,
.card-memo {
  margin: 0;
  font-size: 14px;
}

.card-info {
  color: var(--p-primary-color);
}

.card-warn {
  font-weight: 500;
  color: var(--p-pms-warn);
}

.card-memo {
  color: var(--p-pms-text);
}

.card-action {
  min-height: 48px;
  margin-top: 4px;
}

.hk-guide {
  margin: 4px 0 0;
  font-size: 14px;
  color: var(--p-pms-muted);
}

.finished-toggle {
  display: flex;
  align-items: center;
  gap: 6px;
  min-height: 44px;
  padding: 0;
  border: none;
  background: none;
  font-size: 14px;
  color: var(--p-pms-muted);
  cursor: pointer;
}

.finished-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.finished-row {
  display: flex;
  gap: 8px;
  padding: 10px 0;
  border-top: 1px solid var(--p-pms-line-row);
  font-size: 14px;
  color: var(--p-pms-muted);
}

.finished-room {
  font-weight: 600;
  color: var(--p-pms-text);
}

.finished-text {
  margin-left: auto;
}
</style>
