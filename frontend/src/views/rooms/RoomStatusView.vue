<!-- ROM-01 객실 상태 -->
<script setup>
import { computed, nextTick, onBeforeUnmount, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Select from 'primevue/select'
import PageHeader from '@/common/components/PageHeader.vue'
import { formatTime } from '@/common/format'
import { findStatus } from '@/common/status'
import { fetchRoomStatus } from '@/api/rooms'
import HkStatusDialog from './HkStatusDialog.vue'
import RoomOutOfOrderDialog from './RoomOutOfOrderDialog.vue'
import RoomStatusPanel from './RoomStatusPanel.vue'
import RoomTabs from './RoomTabs.vue'
import {
  FILTERS,
  LEGEND,
  arrivalRiskText,
  lastMemoLine,
  lateDepartureText,
  tileLabel,
  tileTone,
} from './roomStatusFormat'

const REFRESH_MS = 30_000

const route = useRoute()
const router = useRouter()

const status = ref(null)
const selectedId = ref(null)
const roomNo = ref('')
const roomNoMissing = ref(false)
const oooVisible = ref(false)
const hkVisible = ref(false)
const dialogRoom = ref(null)
let refreshTimer = null
let requestNo = 0

const filterKey = computed(() => route.query.filter ?? '')
const typeCode = computed(() => route.query.type ?? '')
const activeFilter = computed(
  () => FILTERS.find((filter) => filter.key === filterKey.value) ?? FILTERS[0],
)

const rooms = computed(() => status.value?.rooms ?? [])
const selectedRoom = computed(
  () => rooms.value.find((room) => room.id === selectedId.value) ?? null,
)
const typeOptions = computed(() => {
  const types = new Map()
  for (const room of rooms.value) {
    types.set(room.roomTypeId, room.roomTypeCode)
  }
  return [
    { label: '전체 타입', value: '' },
    ...[...types.entries()]
      .sort(([a], [b]) => a - b)
      .map(([, code]) => ({ label: code, value: code })),
  ]
})

// 서버가 층 내림차순 → 호실 번호 순으로 줌
const floors = computed(() => {
  const byFloor = new Map()
  for (const room of rooms.value) {
    if (typeCode.value && room.roomTypeCode !== typeCode.value) {
      continue
    }
    if (!byFloor.has(room.floor)) {
      byFloor.set(room.floor, [])
    }
    byFloor.get(room.floor).push(room)
  }
  return [...byFloor.entries()].map(([floor, floorRooms]) => ({ floor, rooms: floorRooms }))
})

const headerText = computed(() => {
  if (!status.value) {
    return ''
  }
  const { sellableRooms, totalRooms, asOf } = status.value
  return `판매 가능 ${sellableRooms}/${totalRooms} · ${formatTime(asOf)} 기준`
})

function isDimmed(room) {
  return filterKey.value !== '' && !activeFilter.value.match(room)
}

function tileNote(room) {
  const late = lateDepartureText(room, status.value.asOf)
  if (late) {
    return late
  }
  return arrivalRiskText(room, status.value.asOf)
    ? `${formatTime(room.arrival.arrivalAt)} 도착`
    : ''
}

function codeTooltip(code) {
  return findStatus('roomCode', code).label
}

function setQuery(key, value) {
  router.replace({ query: { ...route.query, [key]: value || undefined } })
}

async function load() {
  const no = ++requestNo
  const next = await fetchRoomStatus()
  if (no === requestNo) {
    status.value = next
  }
}

// 청소 배정 행에서 온 경우(?room=904) 그 호실을 고름
async function selectFromQuery() {
  if (route.query.room) {
    roomNo.value = String(route.query.room)
    await findRoom()
  }
}

async function findRoom() {
  const value = roomNo.value.trim()
  roomNoMissing.value = false
  if (!value) {
    return
  }
  const room = rooms.value.find((item) => item.roomNo === value)
  if (!room) {
    roomNoMissing.value = true
    return
  }
  if (typeCode.value && room.roomTypeCode !== typeCode.value) {
    setQuery('type', '')
  }
  selectedId.value = room.id
  await nextTick()
  document.getElementById(`room-tile-${room.id}`)?.scrollIntoView({ block: 'center' })
}

function openOutOfOrder(room) {
  dialogRoom.value = room
  oooVisible.value = true
}

function openHkStatus(room) {
  dialogRoom.value = room
  hkVisible.value = true
}

async function reloadDialogRoom() {
  await load()
  dialogRoom.value = rooms.value.find((room) => room.id === dialogRoom.value?.id) ?? null
}

function openStaff(userId) {
  router.push({ path: '/housekeeping/tasks', query: { assignee: userId } })
}

onMounted(() => {
  load().then(selectFromQuery)
  // 하우스키핑의 시작·완료가 화면에 있는 동안 반영되게
  refreshTimer = setInterval(load, REFRESH_MS)
})

onBeforeUnmount(() => {
  clearInterval(refreshTimer)
})
</script>

<template>
  <PageHeader title="객실 상태" :description="headerText">
    <template #actions>
      <Button label="청소 배정" @click="router.push('/housekeeping/tasks')" />
    </template>
  </PageHeader>
  <RoomTabs />

  <div class="status-toolbar">
    <nav class="status-filters">
      <button
        v-for="filter in FILTERS"
        :key="filter.key"
        type="button"
        :class="['status-filter', { 'is-active': filterKey === filter.key }]"
        @click="setQuery('filter', filter.key)"
      >
        {{ filter.label }}
        <span class="tabular-nums">{{ status?.counts[filter.count] ?? 0 }}</span>
      </button>
    </nav>
    <Select
      :model-value="typeCode"
      :options="typeOptions"
      option-label="label"
      option-value="value"
      aria-label="객실 타입"
      placeholder="전체 타입"
      size="small"
      class="status-type"
      @update:model-value="setQuery('type', $event)"
    />
    <InputText
      v-model="roomNo"
      placeholder="호실 번호"
      aria-label="호실 번호"
      size="small"
      class="status-room-no"
      @keydown.enter="findRoom"
    />
  </div>
  <Message v-if="roomNoMissing" severity="warn" size="small" class="status-missing">
    없는 호실입니다
  </Message>

  <div class="status-body">
    <div class="status-main">
      <div v-for="row in floors" :key="row.floor" class="status-floor">
        <span class="floor-label">{{ row.floor }}F</span>
        <div class="floor-tiles">
          <button
            v-for="room in row.rooms"
            :id="`room-tile-${room.id}`"
            :key="room.id"
            v-tooltip.top="codeTooltip(room.statusCode)"
            type="button"
            :class="[
              'room-tile',
              tileTone(room) && `is-${tileTone(room)}`,
              { 'is-selected': room.id === selectedId, 'is-dimmed': isDimmed(room) },
            ]"
            @click="selectedId = room.id"
          >
            <span class="tile-head">
              <span class="tile-no">{{ room.roomNo }}</span>
              <span class="tile-type">{{ room.roomTypeCode }}</span>
              <i v-if="room.memo" class="pi pi-comment tile-memo" aria-label="메모 있음" />
            </span>
            <span class="tile-status">
              <span v-if="room.statusCode === 'VI'" class="tile-dot" />
              {{ tileLabel(room) }}
            </span>
            <span v-if="tileNote(room)" class="tile-note">{{ tileNote(room) }}</span>
            <span v-else-if="room.memo" class="tile-memo-line">{{ lastMemoLine(room.memo) }}</span>
          </button>
        </div>
      </div>

      <div v-if="status" class="status-footer">
        <ul class="status-legend">
          <li v-for="item in LEGEND" :key="item.code" v-tooltip.top="codeTooltip(item.code)">
            {{ item.label }} <span class="legend-code">{{ item.code }}</span>
            <span class="tabular-nums">{{ status.counts[item.code] }}</span>
          </li>
        </ul>
        <div class="status-staff">
          <span class="staff-title">남은 청소</span>
          <button
            v-for="member in status.staff"
            :key="member.userId"
            type="button"
            class="staff-link"
            @click="openStaff(member.userId)"
          >
            {{ member.name }} <span class="tabular-nums">{{ member.remainingCount }}</span>
          </button>
          <span v-if="status.staff.length === 0" class="staff-empty"
            >하우스키핑 계정이 없습니다</span
          >
        </div>
      </div>
    </div>

    <RoomStatusPanel
      :room="selectedRoom"
      :as-of="status?.asOf ?? null"
      @out-of-order="openOutOfOrder"
      @hk-status="openHkStatus"
    />
  </div>

  <RoomOutOfOrderDialog
    v-model:visible="oooVisible"
    :room="dialogRoom"
    @saved="load"
    @stale="reloadDialogRoom"
  />
  <HkStatusDialog v-model:visible="hkVisible" :room="dialogRoom" @saved="load" />
</template>

<style scoped>
.status-toolbar {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 12px;
  margin-bottom: 12px;
}

.status-filters {
  display: flex;
  flex-wrap: wrap;
  gap: 4px;
  margin-right: auto;
}

.status-filter {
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

.status-filter.is-active {
  border-color: var(--p-primary-color);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.status-type {
  width: 120px;
}

.status-room-no {
  width: 120px;
}

.status-missing {
  margin-bottom: 12px;
}

.status-body {
  display: flex;
  align-items: flex-start;
  border-top: 1px solid var(--p-pms-line-section);
}

.status-main {
  display: flex;
  flex: 1;
  flex-direction: column;
  gap: 8px;
  min-width: 0;
  padding: 12px 16px 12px 0;
}

.status-floor {
  display: flex;
  align-items: stretch;
  gap: 8px;
}

.floor-label {
  width: 36px;
  padding-top: 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-head);
}

.floor-tiles {
  display: grid;
  flex: 1;
  grid-template-columns: repeat(8, minmax(64px, 1fr));
  gap: 6px;
}

.room-tile {
  display: flex;
  flex-direction: column;
  gap: 2px;
  min-height: 64px;
  padding: 6px 8px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 2px;
  background: var(--p-surface-0);
  text-align: left;
  cursor: pointer;
}

.room-tile.is-dirty {
  background: var(--p-amber-50);
  border-color: var(--p-amber-200);
}

.room-tile.is-ooo {
  background: var(--p-red-50);
  border-color: var(--p-red-200);
}

.room-tile.is-selected {
  border-color: var(--p-primary-color);
  outline: 1px solid var(--p-primary-color);
}

.room-tile.is-dimmed {
  opacity: 0.35;
}

.tile-head {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.tile-no {
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.tile-type {
  font-size: 11px;
  color: var(--p-pms-muted);
}

.tile-memo {
  margin-left: auto;
  font-size: 11px;
  color: var(--p-pms-muted);
}

.tile-status {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  font-size: 12px;
  color: var(--p-pms-text);
}

.room-tile.is-ready .tile-status {
  color: var(--p-green-700);
}

.room-tile.is-clean .tile-status {
  color: var(--p-blue-600);
}

.room-tile.is-dirty .tile-status {
  color: var(--p-pms-warn);
}

.room-tile.is-ooo .tile-status {
  color: var(--p-pms-danger);
  font-weight: 600;
}

.tile-dot {
  width: 6px;
  height: 6px;
  border-radius: 50%;
  background: var(--p-green-500);
}

.tile-note {
  font-size: 11px;
  font-weight: 500;
  color: var(--p-pms-warn);
}

.tile-memo-line {
  overflow: hidden;
  font-size: 11px;
  color: var(--p-pms-muted);
  text-overflow: ellipsis;
  white-space: nowrap;
}

.status-footer {
  display: flex;
  flex-wrap: wrap;
  justify-content: space-between;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--p-pms-line-row);
}

.status-legend {
  display: flex;
  flex-wrap: wrap;
  gap: 12px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 12px;
  color: var(--p-pms-text);
}

.legend-code {
  color: var(--p-pms-muted);
}

.status-staff {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 10px;
  font-size: 12px;
}

.staff-title {
  font-weight: 600;
  color: var(--p-pms-head);
}

.staff-link {
  padding: 0;
  border: none;
  background: none;
  font-size: 12px;
  color: var(--p-primary-color);
  cursor: pointer;
}

.staff-empty {
  color: var(--p-pms-muted);
}
</style>
