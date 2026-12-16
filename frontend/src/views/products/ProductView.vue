<!-- SAL-02 객실 타입·요금제 -->
<script setup>
import { onMounted, ref } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import PageHeader from '@/common/components/PageHeader.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatPercent, formatRoomCount } from '@/common/format'
import { fetchRatePlans } from '@/api/ratePlans'
import { fetchRoomTypes } from '@/api/roomTypes'
import SalesTabs from './SalesTabs.vue'
import { cancelPolicyText } from './productFormat'

const roomTypes = ref([])
const ratePlans = ref([])
const loading = ref(true)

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

onMounted(load)
</script>

<template>
  <PageHeader title="객실 타입·요금제" />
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
      class="product-table"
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

.product-table :deep(.product-number) {
  text-align: right;
}
</style>
