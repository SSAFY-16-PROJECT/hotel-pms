<!-- AI-02 답 한 건: 요약(3)(7), 결과 표(4), 조건·화면 링크(5), 제안 카드(8)~(10) -->
<script setup>
import { computed } from 'vue'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { formatMonthDay } from '@/common/format'
import AssistantProposalCard from './AssistantProposalCard.vue'
import { cellKind, cellLink, cellText, statusType } from './assistantFormat'

const props = defineProps({
  answer: { type: Object, required: true },
})

const table = computed(() => props.answer.table)
const showCount = computed(() => props.answer.type === 'ANSWER' && props.answer.count !== null)
</script>

<template>
  <div class="answer">
    <p :class="['answer-summary', { 'is-muted': answer.type === 'UNSUPPORTED' }]">
      {{ answer.summary }}
      <span v-if="showCount" class="answer-count tabular-nums">· {{ answer.count }}건</span>
    </p>

    <template v-if="table && table.rows.length > 0">
      <DataTable :value="table.rows" size="small" class="answer-table">
        <Column v-for="column in table.columns" :key="column.key" :header="column.label">
          <template #body="{ data }">
            <template v-if="cellKind(column) === 'link'">
              <RouterLink
                v-if="cellLink(column, data[column.key])"
                :to="cellLink(column, data[column.key])"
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
    </template>

    <div v-if="answer.conditions.length > 0 || answer.links.length > 0" class="answer-meta">
      <span v-for="condition in answer.conditions" :key="condition.label" class="answer-condition">
        {{ condition.label }} {{ condition.value }}
      </span>
      <RouterLink
        v-for="link in answer.links"
        :key="link.path + link.label"
        :to="{ path: link.path, query: link.query ?? {} }"
        class="answer-link"
      >
        {{ link.label }}
      </RouterLink>
    </div>

    <div v-if="answer.proposals.length > 0" class="answer-proposals">
      <AssistantProposalCard v-for="item in answer.proposals" :key="item.id" :item="item" />
    </div>
  </div>
</template>

<style scoped>
.answer {
  display: flex;
  flex-direction: column;
  gap: 10px;
}

.answer-summary {
  margin: 0;
  color: var(--p-pms-strong);
  line-height: 1.6;
}

.answer-summary.is-muted {
  color: var(--p-pms-text);
}

.answer-count {
  color: var(--p-pms-muted);
}

.answer-table {
  max-width: 880px;
}

.answer-more {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.answer-meta {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 6px 14px;
  font-size: 13px;
}

.answer-condition {
  color: var(--p-pms-muted);
}

.answer-link {
  color: var(--p-primary-color);
}

.answer-proposals {
  display: grid;
  grid-template-columns: repeat(auto-fill, minmax(320px, 1fr));
  gap: 12px;
  max-width: 1000px;
}
</style>
