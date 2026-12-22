<!-- SAL-02 객실 타입·요금제 -->
<script setup>
import { computed, onMounted, ref } from 'vue'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatPercent, formatRoomCount } from '@/common/format'
import { fetchRatePlans } from '@/api/ratePlans'
import { fetchRoomTypes } from '@/api/roomTypes'
import RatePlanFormDialog from './RatePlanFormDialog.vue'
import RoomTypeFormDialog from './RoomTypeFormDialog.vue'
import { cancelPolicyText } from './productFormat'

const roomTypes = ref([])
const ratePlans = ref([])
const totalRooms = computed(() => roomTypes.value.reduce((sum, type) => sum + type.roomCount, 0))
const loading = ref(true)
const typeDialogVisible = ref(false)
const editingType = ref(null)
const planDialogVisible = ref(false)
const editingPlan = ref(null)

async function load() {
  loading.value = true
  try {
    const [types, plans] = await Promise.all([fetchRoomTypes(), fetchRatePlans()])
    roomTypes.value = types
    ratePlans.value = plans
  } finally {
    loading.value = false
  }
}

async function reloadTypes() {
  roomTypes.value = await fetchRoomTypes()
}

async function reloadPlans() {
  ratePlans.value = await fetchRatePlans()
}

function openType(type) {
  editingType.value = type
  typeDialogVisible.value = true
}

function openPlan(plan) {
  editingPlan.value = plan
  planDialogVisible.value = true
}

async function reloadAfterConflict() {
  await reloadTypes()
  editingType.value = roomTypes.value.find((type) => type.id === editingType.value?.id) ?? null
}

onMounted(load)
</script>

<template>
  <header class="product-header">
    <h1 class="product-title">객실 타입·요금제</h1>
    <div class="product-stat">
      <span class="stat-label">객실 타입</span>
      <span class="stat-value tabular-nums">{{ roomTypes.length }}</span>
    </div>
    <div class="product-stat">
      <span class="stat-label">요금제</span>
      <span class="stat-value tabular-nums">{{ ratePlans.length }}</span>
    </div>
    <div class="product-stat">
      <span class="stat-label">호실</span>
      <span class="stat-value tabular-nums">{{ formatRoomCount(totalRooms) }}</span>
    </div>
    <div class="product-actions">
      <Button
        label="새 객실 타입"
        icon="pi pi-plus"
        severity="secondary"
        outlined
        @click="openType(null)"
      />
      <Button
        label="새 요금제"
        icon="pi pi-plus"
        severity="secondary"
        outlined
        @click="openPlan(null)"
      />
    </div>
  </header>

  <section class="product-section">
    <h2 class="product-section-title">
      객실 타입 <span class="product-count tabular-nums">{{ roomTypes.length }}</span>
    </h2>
    <DataTable
      :value="roomTypes"
      :loading="loading"
      data-key="id"
      size="small"
      row-hover
      class="product-table is-clickable"
      @row-click="openType($event.data)"
    >
      <template #empty>등록된 객실 타입이 없습니다</template>
      <Column field="code" header="코드" class="col-code" />
      <Column header="이름">
        <template #body="{ data }">
          <span class="product-name">{{ data.nameKo }}</span>
          <span class="product-sub">{{ data.nameEn }}</span>
        </template>
      </Column>
      <Column header="순위" class="product-number col-rank">
        <template #body="{ data }">{{ data.rank }}</template>
      </Column>
      <Column header="인원(기준/최대)" class="product-number col-people">
        <template #body="{ data }">{{ data.baseOccupancy }} / {{ data.maxOccupancy }}</template>
      </Column>
      <Column header="호실" class="product-number col-rooms">
        <template #body="{ data }">{{ formatRoomCount(data.roomCount) }}</template>
      </Column>
      <Column header="오버부킹 허용률" class="product-number col-rate">
        <template #body="{ data }">{{ formatPercent(data.overbookRate * 100) }}</template>
      </Column>
      <Column header="판매" class="col-sale">
        <template #body="{ data }">
          <StatusBadge type="sale" :code="data.onSale ? 'ON' : 'OFF'" />
        </template>
      </Column>
    </DataTable>
  </section>

  <section class="product-section">
    <h2 class="product-section-title">
      요금제 <span class="product-count tabular-nums">{{ ratePlans.length }}</span>
    </h2>
    <DataTable
      :value="ratePlans"
      :loading="loading"
      data-key="id"
      size="small"
      row-hover
      class="product-table is-clickable"
      @row-click="openPlan($event.data)"
    >
      <template #empty>등록된 요금제가 없습니다</template>
      <Column field="code" header="코드" class="col-code" />
      <Column header="이름">
        <template #body="{ data }">
          <span class="product-name">{{ data.nameKo }}</span>
          <span class="product-sub">{{ data.nameEn }}</span>
        </template>
      </Column>
      <Column header="취소 정책" class="col-policy">
        <template #body="{ data }">{{ cancelPolicyText(data) }}</template>
      </Column>
      <Column header="판매" class="col-sale">
        <template #body="{ data }">
          <StatusBadge type="sale" :code="data.onSale ? 'ON' : 'OFF'" />
        </template>
      </Column>
    </DataTable>
  </section>

  <RoomTypeFormDialog
    v-model:visible="typeDialogVisible"
    :room-type="editingType"
    :rate-plans="ratePlans"
    @saved="reloadTypes"
    @stale="reloadAfterConflict"
  />
  <RatePlanFormDialog
    v-model:visible="planDialogVisible"
    :rate-plan="editingPlan"
    :room-types="roomTypes"
    @saved="reloadPlans"
  />
</template>

<style scoped>
.product-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.product-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.product-stat {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.stat-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.stat-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.stat-note {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.product-actions {
  display: flex;
  align-items: center;
  gap: 8px;
  margin-left: auto;
}

.product-section {
  margin-top: 22px;
}

.product-section-title {
  margin: 0;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.product-count {
  margin-left: 4px;
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-muted);
}

.product-name {
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.product-sub {
  margin-left: 4px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.product-table :deep(table) {
  table-layout: fixed;
}

.product-table :deep(tbody tr) {
  height: 44px;
}

.product-table.is-clickable :deep(tbody tr) {
  cursor: pointer;
}

.product-table :deep(.product-number) {
  text-align: right;
}

.product-table :deep(.col-code) {
  width: 90px;
}

.product-table :deep(td.col-code) {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.product-table :deep(.col-rank) {
  width: 70px;
}

.product-table :deep(.col-people) {
  width: 130px;
}

.product-table :deep(.col-rooms) {
  width: 90px;
}

.product-table :deep(td.col-rooms) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.product-table :deep(.col-rate) {
  width: 140px;
}

.product-table :deep(.col-sale) {
  width: 110px;
  padding-left: 24px;
}

.product-table :deep(.col-policy) {
  width: 45%;
}
</style>
