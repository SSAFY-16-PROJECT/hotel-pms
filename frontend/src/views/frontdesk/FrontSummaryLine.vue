<!-- FRT-01 한 줄 요약: 회색 라벨 + 굵은 숫자, 조치가 필요한 숫자만 앰버·빨강(UI 가이드 SummaryLine) -->
<script setup>
import { computed } from 'vue'
import { formatPercent } from '@/common/format'
import { PENDING_SCREENS } from './frontDeskLinks'

const props = defineProps({
  summary: { type: Object, required: true },
})

// select: { tab, query } — 필터가 걸린 목록으로
const emit = defineEmits(['select'])

const items = computed(() => {
  const summary = props.summary
  return [
    {
      key: 'occupancy',
      label: '점유',
      value: formatPercent(summary.occupancy.rate * 100),
      sub: `${summary.occupancy.occupiedRooms}/${summary.occupancy.availableRooms}실`,
      to: '/rooms/status',
    },
    {
      key: 'arrivals',
      label: '도착',
      value: summary.arrivals.total,
      sub: `남음 ${summary.arrivals.remaining}`,
      target: { tab: 'arrivals' },
    },
    {
      key: 'departures',
      label: '출발',
      value: summary.departures.total,
      sub: `남음 ${summary.departures.remaining}`,
      target: { tab: 'departures' },
    },
    {
      key: 'late',
      label: '퇴실 지연',
      value: summary.lateCheckOuts,
      tone: summary.lateCheckOuts > 0 ? 'warn' : '',
      target: { tab: 'departures', query: { late: '1' } },
    },
    {
      key: 'unassigned',
      label: '미배정',
      value: summary.unassignedArrivals,
      tone: summary.unassignedArrivals > 0 ? 'warn' : '',
      target: { tab: 'arrivals', query: { assign: 'unassigned' } },
    },
    {
      key: 'overbooking',
      label: '오버부킹',
      value: summary.openOverbookings,
      tone: summary.openOverbookings > 0 ? 'danger' : '',
      pending: PENDING_SCREENS.overbooking,
    },
  ]
})
</script>

<template>
  <dl class="summary-line">
    <div v-for="item in items" :key="item.key" class="summary-item">
      <dt class="summary-label">{{ item.label }}</dt>
      <dd class="summary-value">
        <RouterLink
          v-if="item.to"
          :to="item.to"
          :aria-label="`${item.label} ${item.value}`"
          class="summary-number is-link"
        >
          {{ item.value }}
        </RouterLink>
        <button
          v-else-if="item.target"
          type="button"
          :aria-label="`${item.label} ${item.value}`"
          :class="['summary-number', 'is-link', item.tone && `is-${item.tone}`]"
          @click="emit('select', item.target)"
        >
          {{ item.value }}
        </button>
        <span
          v-else
          v-tooltip.bottom="item.pending"
          :class="['summary-number', item.tone && `is-${item.tone}`]"
        >
          {{ item.value }}
        </span>
        <span v-if="item.sub" class="summary-sub">{{ item.sub }}</span>
      </dd>
    </div>
  </dl>
</template>

<style scoped>
.summary-line {
  display: flex;
  flex-wrap: wrap;
  gap: 8px 28px;
  margin: 0 0 16px;
}

.summary-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.summary-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.summary-value {
  display: flex;
  align-items: baseline;
  gap: 4px;
  margin: 0;
}

.summary-number {
  padding: 0;
  border: 0;
  background: none;
  font: inherit;
  font-size: 18px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--p-pms-strong);
}

.summary-number.is-link {
  cursor: pointer;
  text-decoration: none;
}

.summary-number.is-link:hover {
  text-decoration: underline;
}

.summary-number.is-warn {
  color: var(--p-pms-warn);
}

.summary-number.is-danger {
  color: var(--p-pms-danger);
}

.summary-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
  font-variant-numeric: tabular-nums;
}
</style>
