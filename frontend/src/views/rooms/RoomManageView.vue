<!-- ROM-03 호실 관리 -->
<script setup>
import { computed, onMounted, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import Menu from 'primevue/menu'
import Select from 'primevue/select'
import PageHeader from '@/common/components/PageHeader.vue'
import { EMPTY, formatRoomCount, formatShortDate } from '@/common/format'
import { fetchRooms } from '@/api/rooms'
import RoomFormDialog from './RoomFormDialog.vue'
import RoomOutOfOrderDialog from './RoomOutOfOrderDialog.vue'
import RoomTabs from './RoomTabs.vue'
import { ROOM_FEATURES, featureLabels } from './roomFeatures'

const route = useRoute()
const router = useRouter()

const rooms = ref([])
const loading = ref(true)
const dialogVisible = ref(false)
const editingRoom = ref(null)
const rowMenu = ref(null)
const menuRoom = ref(null)
const oooVisible = ref(false)
const oooRoom = ref(null)

// SA-01 객실 타입 목록이 생기기 전까지는 호실 목록에 나온 타입으로 선택지를 만든다
const roomTypes = computed(() => {
  const types = new Map()
  for (const room of rooms.value) {
    types.set(room.roomTypeId, { id: room.roomTypeId, code: room.roomTypeCode })
  }
  return [...types.values()].sort((a, b) => a.id - b.id)
})
const floors = computed(() =>
  [...new Set(rooms.value.map((room) => room.floor))].sort((a, b) => b - a),
)

const typeOptions = computed(() => [
  { label: '전체', value: '' },
  ...roomTypes.value.map((type) => ({ label: type.code, value: type.code })),
])
const floorOptions = computed(() => [
  { label: '전체', value: '' },
  ...floors.value.map((floor) => ({ label: `${floor}층`, value: String(floor) })),
])
const tagOptions = [
  { label: '전체', value: '' },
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

const menuItems = computed(() => {
  const room = menuRoom.value
  if (!room) {
    return []
  }
  return [
    { label: '수정', command: () => openEdit(room) },
    {
      label: room.outOfOrder ? '고장 해제' : '고장 등록',
      disabled: !room.outOfOrder && !room.active,
      command: () => openOutOfOrder(room),
    },
  ]
})

function setFilter(key, value) {
  router.replace({ query: { ...route.query, [key]: value || undefined } })
}

async function load() {
  loading.value = true
  try {
    rooms.value = await fetchRooms()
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

function openRowMenu(event, room) {
  menuRoom.value = room
  rowMenu.value.toggle(event)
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
  <PageHeader title="호실 관리">
    <template #actions>
      <Button label="호실 등록" icon="pi pi-plus" @click="openCreate" />
    </template>
  </PageHeader>
  <RoomTabs />

  <div class="room-filters">
    <label class="room-filter">
      <span class="room-filter-label">타입</span>
      <Select
        :model-value="filter.type"
        :options="typeOptions"
        option-label="label"
        option-value="value"
        size="small"
        placeholder="전체"
        @update:model-value="setFilter('type', $event)"
      />
    </label>
    <label class="room-filter">
      <span class="room-filter-label">층</span>
      <Select
        :model-value="filter.floor"
        :options="floorOptions"
        option-label="label"
        option-value="value"
        size="small"
        placeholder="전체"
        @update:model-value="setFilter('floor', $event)"
      />
    </label>
    <label class="room-filter">
      <span class="room-filter-label">특징</span>
      <Select
        :model-value="filter.tag"
        :options="tagOptions"
        option-label="label"
        option-value="value"
        size="small"
        placeholder="전체"
        @update:model-value="setFilter('tag', $event)"
      />
    </label>
    <span class="room-count tabular-nums">{{ formatRoomCount(filteredRooms.length) }}</span>
  </div>

  <DataTable
    :value="filteredRooms"
    :loading="loading"
    data-key="id"
    size="small"
    paginator
    :rows="20"
    row-hover
    class="room-table"
    @row-click="openEdit($event.data)"
  >
    <template #empty>조건에 맞는 호실이 없습니다</template>
    <Column field="roomNo" header="호실" />
    <Column header="층" class="room-number">
      <template #body="{ data }">{{ data.floor }}</template>
    </Column>
    <Column field="roomTypeCode" header="타입" />
    <Column header="특징">
      <template #body="{ data }">{{ featureLabels(data.features) || EMPTY }}</template>
    </Column>
    <Column header="고장">
      <template #body="{ data }">
        <span :class="{ 'room-ooo': data.outOfOrder }">{{ outOfOrderText(data) }}</span>
      </template>
    </Column>
    <Column header="사용">
      <template #body="{ data }">
        <span :class="{ 'room-muted': !data.active }">{{
          data.active ? '사용' : '사용 안 함'
        }}</span>
      </template>
    </Column>
    <Column class="room-actions">
      <template #body="{ data }">
        <Button
          icon="pi pi-ellipsis-h"
          text
          rounded
          size="small"
          severity="secondary"
          :aria-label="`${data.roomNo}호 메뉴`"
          @click.stop="openRowMenu($event, data)"
        />
      </template>
    </Column>
  </DataTable>
  <Menu ref="rowMenu" :model="menuItems" popup />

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
.room-filters {
  display: flex;
  align-items: center;
  gap: 16px;
  margin-bottom: 12px;
}

.room-filter {
  display: flex;
  align-items: center;
  gap: 6px;
}

.room-filter-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.room-count {
  margin-left: auto;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.room-table :deep(tbody tr) {
  cursor: pointer;
}

.room-table :deep(.room-number) {
  text-align: right;
}

.room-table :deep(.room-actions) {
  width: 48px;
  text-align: right;
}

.room-ooo {
  color: var(--p-pms-danger);
}

.room-muted {
  color: var(--p-pms-muted);
}
</style>
