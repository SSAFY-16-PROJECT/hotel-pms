<!-- RSV-03 폴리오 탭 (예약 상세 화면 #14에 끼워 쓰는 패널) -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import Menu from 'primevue/menu'
import Message from 'primevue/message'
import Tag from 'primevue/tag'
import DateText from '@/common/components/DateText.vue'
import EmptyState from '@/common/components/EmptyState.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import { EMPTY, formatMoney, formatShortDate } from '@/common/format'
import { fetchFolio } from '@/api/folios'
import FolioAddItemDialog from './FolioAddItemDialog.vue'
import FolioAdjustDialog from './FolioAdjustDialog.vue'
import FolioPaymentDialog from './FolioPaymentDialog.vue'
import FolioRefundDialog from './FolioRefundDialog.vue'
import { itemLabel, methodLabel } from './folioLabels'

const props = defineProps({
  reservationId: { type: Number, required: true },
  // 다이얼로그 부제: 게스트 이름 · 호실(상세 화면이 넘김)
  context: { type: String, default: '' },
})

const emit = defineEmits(['changed'])

const folio = ref(null)
const loading = ref(false)
const notFound = ref(false)
const dialog = ref(null)
const adjustTarget = ref(null)
const rowMenu = ref()
const menuItem = ref(null)

const isOpen = computed(() => folio.value?.status === 'OPEN')
const inHouse = computed(() => folio.value?.reservationStatus === 'IN_HOUSE')

// 입력 막힘 사유: 닫힌 폴리오(D-32), 투숙 중 아님(UC-17)
const inputBlocked = computed(() => {
  if (!isOpen.value) {
    return '폴리오가 닫혀 있습니다'
  }
  if (!inHouse.value) {
    return '투숙 중인 예약에만 기록할 수 있습니다'
  }
  if (folio.value.nightAuditRunning) {
    return '일 마감 중입니다'
  }
  return ''
})
const refundBlocked = computed(() => {
  if (!isOpen.value) {
    return '폴리오가 닫혀 있습니다'
  }
  if (folio.value.nightAuditRunning) {
    return '일 마감 중입니다'
  }
  if (folio.value.maxRefund <= 0) {
    return '돌려줄 초과 결제가 없습니다. 보상·할인은 항목 추가의 ‘보상·할인’으로 처리하십시오'
  }
  return ''
})

// 큰 금액: 받을 금액 우선, 없으면 남은 선결제(OP-15)
const headline = computed(() => {
  const value = folio.value
  if (value.amountDue > 0) {
    return { label: '받을 금액', amount: value.amountDue }
  }
  return { label: '남은 선결제', amount: value.remainingPrepaid }
})
const headlineSub = computed(() => {
  const value = folio.value
  const parts = [`원장 잔액 ${formatMoney(value.balance)}`]
  if (value.unpostedNights.length > 0) {
    const dates = value.unpostedNights.map((night) => formatShortDate(night.stayDate)).join(', ')
    parts.push(`객실료 미전기 ${dates} (${formatMoney(value.unpostedAmount)})`)
  }
  return parts.join(' · ')
})
const summaryRows = computed(() => {
  const summary = folio.value.summary
  return [
    { label: `객실료 ${summary.roomChargeNights}박`, amount: summary.roomCharges },
    { label: '부대 매출', amount: summary.incidentals },
    { label: '위약금', amount: summary.fees },
    { label: '결제·환불', amount: summary.payments },
    { label: '보상·할인', amount: summary.otherAdjustments },
  ]
})
const menuItems = computed(() => [
  {
    label: '조정',
    disabled: folio.value?.nightAuditRunning,
    command: () => openAdjust(menuItem.value),
  },
])

watch(() => props.reservationId, load, { immediate: true })

async function load() {
  loading.value = true
  notFound.value = false
  try {
    folio.value = await fetchFolio(props.reservationId)
  } catch (error) {
    if (error.response?.status === 404) {
      folio.value = null
      notFound.value = true
      return
    }
    throw error
  } finally {
    loading.value = false
  }
}

async function onSaved() {
  await load()
  emit('changed')
}

function open(name) {
  dialog.value = name
}

function openRowMenu(event, item) {
  menuItem.value = item
  rowMenu.value.toggle(event)
}

function openAdjust(item) {
  adjustTarget.value = item
  dialog.value = 'adjust'
}

function dialogModel(name) {
  return {
    visible: dialog.value === name,
    'onUpdate:visible': (visible) => {
      dialog.value = visible ? name : null
    },
  }
}
</script>

<template>
  <EmptyState v-if="notFound" text="이 예약의 폴리오를 찾을 수 없습니다" />
  <p v-else-if="!folio" class="folio-muted">폴리오를 불러오고 있습니다</p>

  <section v-else class="folio">
    <header class="folio-head">
      <div class="folio-headline">
        <span class="folio-headline-label">{{ headline.label }}</span>
        <MoneyText :value="headline.amount" class="folio-headline-amount" />
        <span class="folio-muted">{{ headlineSub }}</span>
      </div>
      <div class="folio-actions">
        <span v-tooltip.top="inputBlocked">
          <Button
            label="결제 입력"
            severity="secondary"
            outlined
            :disabled="!!inputBlocked"
            @click="open('payment')"
          />
        </span>
        <span v-tooltip.top="refundBlocked">
          <Button
            label="환불 입력"
            severity="secondary"
            outlined
            :disabled="!!refundBlocked"
            @click="open('refund')"
          />
        </span>
        <span v-tooltip.top="inputBlocked">
          <Button
            label="항목 추가"
            severity="secondary"
            outlined
            :disabled="!!inputBlocked"
            @click="open('item')"
          />
        </span>
      </div>
    </header>

    <Message v-if="!isOpen" severity="secondary">
      {{
        folio.reservationStatus === 'CHECKED_OUT'
          ? '폴리오가 닫혀 있습니다. 체크아웃 뒤 늦은 청구는 받지 않습니다.'
          : '취소나 노쇼로 닫힌 폴리오입니다.'
      }}
    </Message>

    <dl class="folio-summary">
      <div v-for="row in summaryRows" :key="row.label" class="folio-summary-item">
        <dt>{{ row.label }}</dt>
        <dd><MoneyText :value="row.amount" /></dd>
      </div>
      <div v-if="folio.preauthAmount !== null" class="folio-summary-item">
        <dt>카드 가승인</dt>
        <dd>
          <MoneyText :value="folio.preauthUsed" /> / <MoneyText :value="folio.preauthAmount" />
        </dd>
      </div>
    </dl>

    <DataTable :value="folio.items" :loading="loading" data-key="itemId" size="small">
      <template #empty>기록된 항목이 없습니다</template>
      <Column header="영업일">
        <template #body="{ data }"><DateText :value="data.businessDate" /></template>
      </Column>
      <Column header="항목">
        <template #body="{ data }">
          {{ itemLabel(data) }}
          <span v-if="data.stayDate" class="folio-muted">
            {{ formatShortDate(data.stayDate) }}박
          </span>
        </template>
      </Column>
      <Column header="내용">
        <template #body="{ data }">{{ data.description ?? EMPTY }}</template>
      </Column>
      <Column header="수단">
        <template #body="{ data }">{{ methodLabel(data.method) || EMPTY }}</template>
      </Column>
      <Column header="작성자">
        <template #body="{ data }">{{ data.createdByName }}</template>
      </Column>
      <Column header="금액" class="folio-amount">
        <template #body="{ data }">
          <Tag
            v-if="data.adjusted"
            value="조정됨"
            severity="secondary"
            class="folio-adjusted-tag"
          />
          <MoneyText :value="data.amount" :class="{ 'is-adjusted': data.adjusted }" />
        </template>
      </Column>
      <Column class="folio-row-actions">
        <template #body="{ data }">
          <Button
            v-if="isOpen && data.adjustable"
            icon="pi pi-ellipsis-h"
            text
            rounded
            size="small"
            severity="secondary"
            :aria-label="`${itemLabel(data)} 메뉴`"
            @click="openRowMenu($event, data)"
          />
        </template>
      </Column>
    </DataTable>
    <Menu ref="rowMenu" :model="menuItems" popup />

    <footer class="folio-balance">
      <span>원장 잔액</span>
      <MoneyText :value="folio.balance" class="folio-balance-amount" />
    </footer>

    <FolioAddItemDialog
      v-bind="dialogModel('item')"
      :folio="folio"
      :context="context"
      @saved="onSaved"
      @stale="load"
    />
    <FolioPaymentDialog
      v-bind="dialogModel('payment')"
      :folio="folio"
      :context="context"
      @saved="onSaved"
      @stale="load"
    />
    <FolioRefundDialog
      v-bind="dialogModel('refund')"
      :folio="folio"
      :context="context"
      @saved="onSaved"
      @stale="load"
    />
    <FolioAdjustDialog
      v-bind="dialogModel('adjust')"
      :folio="folio"
      :item="adjustTarget"
      @saved="onSaved"
      @stale="load"
    />
  </section>
</template>

<style scoped>
.folio {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.folio-head {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  gap: 16px;
}

.folio-headline {
  display: flex;
  flex-direction: column;
  gap: 4px;
}

.folio-headline-label {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.folio-headline-amount {
  font-size: 26px;
  font-weight: 600;
  line-height: 32px;
  color: var(--p-pms-strong);
}

.folio-actions {
  display: flex;
  gap: 6px;
}

.folio-summary {
  display: flex;
  flex-wrap: wrap;
  gap: 6px 24px;
  margin: 0;
  padding: 10px 0;
  border-top: 1px solid var(--p-pms-line-row);
  border-bottom: 1px solid var(--p-pms-line-row);
}

.folio-summary-item {
  display: flex;
  align-items: baseline;
  gap: 6px;
}

.folio-summary-item dt {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.folio-summary-item dd {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.folio :deep(.p-datatable-tbody > tr) {
  height: 44px;
}

.folio :deep(td.folio-amount) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.folio-muted {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

:deep(.folio-amount) {
  text-align: right;
  white-space: nowrap;
}

:deep(.folio-row-actions) {
  width: 48px;
  text-align: right;
}

.folio-adjusted-tag {
  margin-right: 6px;
}

.is-adjusted {
  color: var(--p-pms-muted);
  text-decoration: line-through;
}

.folio-balance {
  display: flex;
  justify-content: flex-end;
  gap: 16px;
  padding: 0 12px;
  font-weight: 600;
  color: var(--p-pms-strong);
}
</style>
