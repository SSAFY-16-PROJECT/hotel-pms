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
    <p class="answer-summary">
      {{ answer.summary }}
      <span v-if="showCount" class="answer-count tabular-nums">{{ answer.count }}건</span>
    </p>

    <div v-if="table && table.rows.length > 0" class="answer-table-wrap">
      <DataTable :value="table.rows" size="small" class="answer-table">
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
      <p v-if="table.moreCount > 0" class="answer-more">외 {{ table.moreCount }}건</p>
    </div>

    <p v-if="answer.conditions.length > 0 || answer.links.length > 0" class="answer-meta">
      <span v-if="conditionText">조회 조건: {{ conditionText }}</span>
      <template v-for="link in answer.links" :key="link.path + link.label">
        <span v-if="conditionText" class="answer-dot">·</span>
        <RouterLink :to="{ path: link.path, query: link.query ?? {} }" class="answer-link">
          {{ link.label }}
        </RouterLink>
      </template>
    </p>

    <div v-if="answer.proposals.length > 0" class="answer-proposals">
      <AssistantProposalCard v-for="item in answer.proposals" :key="item.id" :item="item" />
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
  line-height: 1.6;
  color: var(--p-pms-strong);
}

.answer-count {
  margin-left: 6px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.answer-table-wrap {
  max-width: 760px;
}

.answer-table :deep(th) {
  font-weight: 500;
  color: var(--p-pms-head);
}

.answer-table :deep(.col-num) {
  text-align: right;
}

.answer-table :deep(th.col-num .p-datatable-column-header-content) {
  justify-content: flex-end;
}

.answer-cell-link {
  color: var(--p-primary-color);
  text-decoration: none;
}

.answer-cell-link:hover {
  text-decoration: underline;
}

.answer-more {
  margin: 6px 0 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.answer-meta {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.answer-dot {
  margin: 0 6px;
}

.answer-link {
  color: var(--p-primary-color);
  text-decoration: none;
}

.answer-link:hover {
  text-decoration: underline;
}

.answer-link + .answer-link {
  margin-left: 12px;
}

.answer-proposals {
  display: flex;
  flex-direction: column;
  gap: 4px;
  max-width: 620px;
}
</style>
