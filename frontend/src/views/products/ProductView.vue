<!-- SAL-02 객실 타입·요금제 -->
<script setup>
import { onMounted, ref } from 'vue'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import PageHeader from '@/common/components/PageHeader.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatPercent, formatRoomCount } from '@/common/format'
import { fetchRatePlans } from '@/api/ratePlans'
import { fetchRoomTypes } from '@/api/roomTypes'
import RoomTypeFormDialog from './RoomTypeFormDialog.vue'
import SalesTabs from './SalesTabs.vue'
import { cancelPolicyText } from './productFormat'

const roomTypes = ref([])
const ratePlans = ref([])
const loading = ref(true)
const dialogVisible = ref(false)
const editingType = ref(null)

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

function openCreate() {
  editingType.value = null
  dialogVisible.value = true
}

function openEdit(type) {
  editingType.value = type
  dialogVisible.value = true
}

async function reloadAfterConflict() {
  await reloadTypes()
  editingType.value = roomTypes.value.find((type) => type.id === editingType.value?.id) ?? null
}

onMounted(load)
</script>

<template>
  <PageHeader title="객실 타입·요금제">
    <template #actions>
      <Button label="새 객실 타입" icon="pi pi-plus" severity="secondary" @click="openCreate" />
    </template>
  </PageHeader>
  <SalesTabs />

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
      @row-click="openEdit($event.data)"
    >
      <template #empty>등록된 객실 타입이 없습니다</template>
      <Column field="code" header="코드" />
      <Column header="이름">
        <template #body="{ data }">
          {{ data.nameKo }} <span class="product-muted">/ {{ data.nameEn }}</span>
        </template>
      </Column>
      <Column header="순위" class="product-number">
        <template #body="{ data }">{{ data.rank }}</template>
      </Column>
      <Column header="인원(기준/최대)" class="product-number">
        <template #body="{ data }">{{ data.baseOccupancy }} / {{ data.maxOccupancy }}</template>
      </Column>
      <Column header="호실" class="product-number">
        <template #body="{ data }">{{ formatRoomCount(data.roomCount) }}</template>
      </Column>
      <Column header="오버부킹 허용률" class="product-number">
        <template #body="{ data }">{{ formatPercent(data.overbookRate * 100) }}</template>
      </Column>
      <Column header="판매">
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
      class="product-table"
    >
      <template #empty>등록된 요금제가 없습니다</template>
      <Column field="code" header="코드" />
      <Column header="이름">
        <template #body="{ data }">
          {{ data.nameKo }} <span class="product-muted">/ {{ data.nameEn }}</span>
        </template>
      </Column>
      <Column header="취소 정책">
        <template #body="{ data }">{{ cancelPolicyText(data) }}</template>
      </Column>
      <Column header="판매">
        <template #body="{ data }">
          <StatusBadge type="sale" :code="data.onSale ? 'ON' : 'OFF'" />
        </template>
      </Column>
    </DataTable>
  </section>

  <RoomTypeFormDialog
    v-model:visible="dialogVisible"
    :room-type="editingType"
    :rate-plans="ratePlans"
    @saved="reloadTypes"
    @stale="reloadAfterConflict"
  />
</template>

<style scoped>
.product-section {
  margin-bottom: 24px;
}

.product-section-title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.product-count {
  margin-left: 4px;
  font-weight: 400;
  color: var(--p-pms-muted);
}

.product-muted {
  color: var(--p-pms-muted);
}

.product-table.is-clickable :deep(tbody tr) {
  cursor: pointer;
}

.product-table :deep(.product-number) {
  text-align: right;
}
</style>
