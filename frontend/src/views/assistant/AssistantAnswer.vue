<!-- AI-02 답 한 건: 요약(3)(7), 결과 표(4), 조건·화면 링크(5), 제안 카드(8)~(10) -->
<script setup>
import { computed } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatMonthDay } from '@/common/format'
import AssistantProposalCard from './AssistantProposalCard.vue'
import {
  cellKind,
  cellLink,
  cellText,
  columnLabel,
  isNumberColumn,
  statusType,
} from './assistantFormat'

const props = defineProps({
  answer: { type: Object, required: true },
})

const table = computed(() => props.answer.table)
const showCount = computed(() => props.answer.type === 'ANSWER' && props.answer.count !== null)
const conditionText = computed(() =>
  props.answer.conditions.map((condition) => `${condition.label} ${condition.value}`).join(', '),
)
</script>

<template>
  <div class="answer">
    <p class="answer-summary">{{ answer.summary }}</p>

    <div v-if="table && table.rows.length > 0" class="answer-table-box">
      <div v-if="showCount || table.moreCount > 0" class="answer-table-head">
        <span v-if="showCount" class="tabular-nums">결과 {{ answer.count }}건</span>
        <span v-if="table.moreCount > 0" class="tabular-nums">
          {{ table.rows.length }}건 표시 · 외 {{ table.moreCount }}건
        </span>
      </div>
      <DataTable
        :value="table.rows"
        size="small"
        scrollable
        scroll-height="360px"
        class="answer-table"
      >
        <Column
          v-for="column in table.columns"
          :key="column.key"
          :header="columnLabel(column)"
          :class="{ 'col-num': isNumberColumn(column, table.rows) }"
        >
          <template #body="{ data }">
            <template v-if="cellKind(column) === 'link'">
              <RouterLink
                v-if="cellLink(column, data[column.key])"
                :to="cellLink(column, data[column.key])"
                class="answer-cell-link"
              >
                {{ data[column.key] }}
              </RouterLink>
              <span v-else>{{ cellText(data[column.key]) }}</span>
            </template>
            <StatusBadge
              v-else-if="cellKind(column) === 'status'"
              :type="statusType(column)"
              :code="data[column.key]"
            />
            <MoneyText v-else-if="cellKind(column) === 'money'" :value="data[column.key]" />
            <span v-else-if="cellKind(column) === 'date'" class="tabular-nums">
              {{ formatMonthDay(data[column.key]) }}
            </span>
            <span v-else :class="{ 'tabular-nums': typeof data[column.key] === 'number' }">
              {{ cellText(data[column.key]) }}
            </span>
          </template>
        </Column>
      </DataTable>
    </div>
    <p v-else-if="showCount" class="answer-count tabular-nums">결과 {{ answer.count }}건</p>

    <div v-if="answer.proposals.length > 0" class="answer-proposals">
      <AssistantProposalCard v-for="item in answer.proposals" :key="item.id" :item="item" />
    </div>

    <p v-if="conditionText" class="answer-conditions">조회 조건 · {{ conditionText }}</p>
    <div v-if="answer.links.length > 0" class="answer-links">
      <RouterLink
        v-for="link in answer.links"
        :key="link.path + link.label"
        :to="{ path: link.path, query: link.query ?? {} }"
        class="answer-link"
      >
        {{ link.label }}
        <i class="pi pi-arrow-right" aria-hidden="true" />
      </RouterLink>
    </div>
  </div>
</template>

<style scoped>
.answer {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.answer-summary {
  margin: 0;
  font-size: 15px;
  line-height: 1.7;
  color: var(--p-pms-strong);
}

.answer-count {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.answer-table-box {
  overflow: hidden;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
}

.answer-table-head {
  display: flex;
  justify-content: space-between;
  gap: 12px;
  padding: 8px 12px;
  border-bottom: 1px solid var(--p-pms-line-section);
  background: var(--p-pms-subtle);
  font-size: 12px;
  color: var(--p-pms-muted);
}

.answer-table :deep(th) {
  font-weight: 500;
  color: var(--p-pms-head);
}

.answer-table :deep(tr:last-child td) {
  border-bottom: 0;
}

.answer-table :deep(.col-num) {
  text-align: right;
}

.answer-table :deep(th.col-num .p-datatable-column-header-content) {
  justify-content: flex-end;
}

.answer-cell-link {
  color: var(--p-primary-color);
  font-weight: 500;
  text-decoration: none;
}

.answer-cell-link:hover {
  text-decoration: underline;
}

.answer-proposals {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.answer-conditions {
  margin: 0;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.answer-links {
  display: flex;
  flex-wrap: wrap;
  gap: 8px;
}

.answer-link {
  display: inline-flex;
  align-items: center;
  gap: 6px;
  padding: 5px 12px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 999px;
  font-size: 13px;
  color: var(--p-primary-color);
  text-decoration: none;
}

.answer-link i {
  font-size: 11px;
}

.answer-link:hover {
  border-color: var(--p-primary-color);
}
</style>
