<!-- ROM-03 호실 관리 -->
<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import Select from 'primevue/select'
import { EMPTY, formatRoomCount, formatShortDate } from '@/common/format'
import { fetchRooms } from '@/api/rooms'
import { fetchRoomTypes } from '@/api/roomTypes'
import RoomFormDialog from './RoomFormDialog.vue'
import RoomOutOfOrderDialog from './RoomOutOfOrderDialog.vue'
import { ROOM_FEATURES, featureLabels } from './roomFeatures'

const route = useRoute()
const router = useRouter()

const rooms = ref([])
const roomTypes = ref([])
const loading = ref(true)
const dialogVisible = ref(false)
const editingRoom = ref(null)
const oooVisible = ref(false)
const oooRoom = ref(null)

const floors = computed(() =>
  [...new Set(rooms.value.map((room) => room.floor))].sort((a, b) => b - a),
)

const typeOptions = computed(() => [
  { label: '타입: 전체', value: '' },
  ...roomTypes.value.map((type) => ({ label: type.code, value: type.code })),
])
const floorOptions = computed(() => [
  { label: '층: 전체', value: '' },
  ...floors.value.map((floor) => ({ label: `${floor}층`, value: String(floor) })),
])
const tagOptions = [
  { label: '특징: 전체', value: '' },
  ...ROOM_FEATURES.map((feature) => ({ label: feature.label, value: feature.code })),
]

const filter = computed(() => ({
  type: route.query.type ?? '',
  floor: route.query.floor ?? '',
  tag: route.query.tag ?? '',
}))

const filteredRooms = computed(() =>
  rooms.value.filter(
    (room) =>
      (!filter.value.type || room.roomTypeCode === filter.value.type) &&
      (!filter.value.floor || String(room.floor) === filter.value.floor) &&
      (!filter.value.tag || room.features.includes(filter.value.tag)),
  ),
)

const summary = computed(() => [
  { label: '전체', value: rooms.value.length, note: '실' },
  { label: '사용', value: rooms.value.filter((room) => room.active).length },
  { label: '사용 안 함', value: rooms.value.filter((room) => !room.active).length },
  { label: '고장', value: rooms.value.filter((room) => room.outOfOrder).length, tone: 'danger' },
])

function setFilter(key, value) {
  router.replace({ query: { ...route.query, [key]: value || undefined } })
}

async function load() {
  loading.value = true
  try {
    const [roomList, types] = await Promise.all([fetchRooms(), fetchRoomTypes()])
    rooms.value = roomList
    roomTypes.value = types
  } finally {
    loading.value = false
  }
}

function openCreate() {
  editingRoom.value = null
  dialogVisible.value = true
}

function openEdit(room) {
  editingRoom.value = room
  dialogVisible.value = true
}

function openOutOfOrder(room) {
  oooRoom.value = room
  oooVisible.value = true
}

function featureList(room) {
  return room.features.length > 0 ? featureLabels(room.features).split(', ') : []
}

async function reloadAfterConflict() {
  await load()
  editingRoom.value = rooms.value.find((room) => room.id === editingRoom.value?.id) ?? null
}

async function reloadAfterOutOfOrderConflict() {
  await load()
  oooRoom.value = rooms.value.find((room) => room.id === oooRoom.value?.id) ?? null
}

function outOfOrderText(room) {
  return room.outOfOrder ? `고장 ~${formatShortDate(room.outOfOrder.endDate)}` : EMPTY
}

onMounted(load)
</script>

<template>
  <header class="room-header">
    <h1 class="room-title">호실 관리</h1>
    <div v-for="item in summary" :key="item.label" class="room-summary">
      <span class="summary-label">{{ item.label }}</span>
      <span :class="['summary-value', 'tabular-nums', item.value > 0 && item.tone && `is-${item.tone}`]">{{ item.value }}</span>
      <span v-if="item.note" class="summary-note">{{ item.note }}</span>
    </div>
    <Button label="호실 등록" icon="pi pi-plus" class="room-create" @click="openCreate" />
  </header>

  <div class="room-filters">
    <Select
      :model-value="filter.type"
      :options="typeOptions"
      option-label="label"
      option-value="value"
      size="small"
      aria-label="타입"
      placeholder="타입: 전체"
      class="room-filter"
      @update:model-value="setFilter('type', $event)"
    />
    <Select
      :model-value="filter.floor"
      :options="floorOptions"
      option-label="label"
      option-value="value"
      size="small"
      aria-label="층"
      placeholder="층: 전체"
      class="room-filter"
      @update:model-value="setFilter('floor', $event)"
    />
    <Select
      :model-value="filter.tag"
      :options="tagOptions"
      option-label="label"
      option-value="value"
      size="small"
      aria-label="특징"
      placeholder="특징: 전체"
      class="room-filter is-wide"
      @update:model-value="setFilter('tag', $event)"
    />
    <span class="room-count tabular-nums">조건에 맞는 호실 <b>{{ formatRoomCount(filteredRooms.length) }}</b></span>
  </div>

  <DataTable
    :value="filteredRooms"
    :loading="loading"
    data-key="id"
    size="small"
    paginator
    :rows="20"
    row-hover
    :row-class="(room) => ({ 'is-inactive': !room.active })"
    class="room-table"
    @row-click="openEdit($event.data)"
  >
    <template #empty>조건에 맞는 호실이 없습니다</template>
    <Column header="호실" class="col-room">
      <template #body="{ data }"><span class="cell-room tabular-nums">{{ data.roomNo }}</span></template>
    </Column>
    <Column field="roomTypeCode" header="타입" class="col-type" />
    <Column header="층" class="col-floor">
      <template #body="{ data }"><span class="tabular-nums">{{ data.floor }}층</span></template>
    </Column>
    <Column header="특징">
      <template #body="{ data }">
        <span v-if="featureList(data).length > 0" class="cell-chips">
          <span v-for="feature in featureList(data)" :key="feature" class="cell-chip">{{ feature }}</span>
        </span>
        <span v-else class="room-muted">{{ EMPTY }}</span>
      </template>
    </Column>
    <Column header="고장" class="col-ooo">
      <template #body="{ data }">
        <span :class="data.outOfOrder ? 'room-ooo' : 'room-muted'">{{ outOfOrderText(data) }}</span>
      </template>
    </Column>
    <Column header="사용" class="col-active">
      <template #body="{ data }">
        <span :class="{ 'room-muted': !data.active }">{{ data.active ? '사용' : '사용 안 함' }}</span>
      </template>
    </Column>
    <Column class="col-action">
      <template #body="{ data }">
        <div class="row-actions" @click.stop>
          <Button
            label="수정"
            outlined
            size="small"
            severity="secondary"
            class="row-button"
            :aria-label="`${data.roomNo}호 수정`"
            @click="openEdit(data)"
          />
          <span v-tooltip.top="!data.outOfOrder && !data.active ? '사용 안 하는 호실입니다' : null">
            <Button
              :label="data.outOfOrder ? '고장 해제' : '고장 등록'"
              outlined
              size="small"
              :severity="data.outOfOrder ? 'secondary' : 'danger'"
              class="row-button"
              :disabled="!data.outOfOrder && !data.active"
              :aria-label="`${data.roomNo}호 ${data.outOfOrder ? '고장 해제' : '고장 등록'}`"
              @click="openOutOfOrder(data)"
            />
          </span>
        </div>
      </template>
    </Column>
  </DataTable>

  <RoomFormDialog
    v-model:visible="dialogVisible"
    :room="editingRoom"
    :room-types="roomTypes"
    @saved="load"
    @stale="reloadAfterConflict"
  />
  <RoomOutOfOrderDialog
    v-model:visible="oooVisible"
    :room="oooRoom"
    @saved="load"
    @stale="reloadAfterOutOfOrderConflict"
  />
</template>

<style scoped>
.room-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.room-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.room-summary {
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

.summary-value.is-danger {
  color: var(--p-pms-danger);
}

.summary-note {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.room-create {
  margin-left: auto;
}

.room-filters {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
  margin-bottom: 12px;
}

.room-filter {
  width: 130px;
}

.room-filter.is-wide {
  width: 190px;
}

.room-count {
  margin-left: auto;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.room-count b {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.room-table :deep(table) {
  table-layout: fixed;
}

.room-table :deep(tbody tr) {
  height: 44px;
  cursor: pointer;
}

.room-table :deep(.col-room) {
  width: 90px;
}

.room-table :deep(.col-type) {
  width: 80px;
}

.room-table :deep(.col-floor) {
  width: 64px;
  text-align: right;
}

.room-table :deep(.col-ooo) {
  width: 130px;
}

.room-table :deep(.col-active) {
  width: 96px;
}

.room-table :deep(.col-action) {
  width: 184px;
}

.cell-room {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.room-table :deep(tr.is-inactive) .cell-room {
  color: var(--p-pms-muted);
}

.cell-chips {
  display: flex;
  gap: 4px;
  overflow: hidden;
}

.cell-chip {
  flex-shrink: 0;
  height: 20px;
  padding: 0 7px;
  border-radius: 4px;
  background: var(--p-pms-line-row);
  font-size: 12px;
  line-height: 20px;
  white-space: nowrap;
}

.row-actions {
  display: flex;
  justify-content: flex-end;
  gap: 6px;
}

.row-button {
  min-width: 76px;
}

.room-ooo {
  font-weight: 600;
  color: var(--p-pms-danger);
}

.room-muted {
  color: var(--p-pms-muted);
}
</style>
