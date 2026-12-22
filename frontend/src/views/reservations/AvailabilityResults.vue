<!-- RSV-02 가용 결과 (6)(7) -->
<script setup>
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import RadioButton from 'primevue/radiobutton'
import { formatMoney, formatRoomCount, formatShortDate } from '@/common/format'
import { resultKey } from './reservationForm'

const selected = defineModel({ type: String, default: null })

const props = defineProps({
  results: { type: Array, required: true },
  loading: { type: Boolean, default: false },
})

function nightDates() {
  return props.results[0]?.nightlyRates.map((rate) => rate.stayDate) ?? []
}

function select(result) {
  if (result.bookable) {
    selected.value = resultKey(result)
  }
}

function amountOn(result, date) {
  return result.nightlyRates.find((rate) => rate.stayDate === date)?.amount
}
</script>

<template>
  <DataTable
    :value="results"
    :loading="loading"
    :data-key="resultKey"
    :row-class="(row) => (row.bookable ? 'result-row' : 'result-row is-disabled')"
    size="small"
    scrollable
    @row-click="select($event.data)"
  >
    <template #empty>조건에 맞는 객실이 없습니다</template>
    <Column header="" class="result-radio">
      <template #body="{ data }">
        <RadioButton
          v-model="selected"
          :value="resultKey(data)"
          :disabled="!data.bookable"
          :aria-label="`${data.roomTypeName} ${data.ratePlanName}`"
        />
      </template>
    </Column>
    <Column header="객실 타입">
      <template #body="{ data }">
        <div class="result-type">{{ data.roomTypeName }}</div>
        <small class="result-sub">최대 {{ data.maxOccupancy }}명</small>
      </template>
    </Column>
    <Column header="요금제" field="ratePlanName" />
    <Column header="남은 객실" class="tabular-nums">
      <template #body="{ data }">
        <span v-if="data.bookable">{{ formatRoomCount(data.available) }}</span>
        <span v-else class="result-reason">{{ data.unavailableLabel }}</span>
      </template>
    </Column>
    <Column
      v-for="date in nightDates()"
      :key="date"
      :header="formatShortDate(date)"
      class="result-amount"
    >
      <template #body="{ data }">{{ formatMoney(amountOn(data, date)) }}</template>
    </Column>
    <Column header="총액" class="result-amount">
      <template #body="{ data }">
        <strong>{{ formatMoney(data.totalAmount) }}</strong>
      </template>
    </Column>
  </DataTable>
</template>

<style scoped>
:deep(.result-row) {
  height: 50px;
  cursor: pointer;
}

:deep(.result-row.is-disabled) {
  cursor: default;
  color: var(--p-pms-muted);
}

:deep(.result-radio) {
  width: 40px;
}

:deep(.result-amount) {
  text-align: right;
  white-space: nowrap;
  font-variant-numeric: tabular-nums;
}

:deep(.result-amount .p-datatable-column-header-content) {
  justify-content: flex-end;
}

.result-type {
  font-weight: 600;
  line-height: 17px;
  color: var(--p-pms-strong);
}

.result-sub {
  color: var(--p-pms-muted);
}

.result-reason {
  color: var(--p-pms-danger);
}
</style>
