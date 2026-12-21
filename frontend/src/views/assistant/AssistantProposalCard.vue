<!-- AI-02 제안 카드(8), 상태(9), 승인함에서 열기(10) -->
<script setup>
import { computed } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY, formatDateRange } from '@/common/format'
import { alternativesText, periodText, roomText } from '@/views/proposals/proposalFormat'
import { affectedText, cardTitle, moveCauseText, moveText, resumeText } from './assistantFormat'

const props = defineProps({
  item: { type: Object, required: true },
})

const router = useRouter()
const detail = computed(() => props.item.detail ?? {})
const affected = computed(() => detail.value.affectedReservations ?? [])
const hasMoves = computed(() =>
  affected.value.some((reservation) => reservation.roomMoveProposalId),
)

function openInbox() {
  router.push({ path: '/proposals', query: { kind: props.item.kind, id: props.item.id } })
}
</script>

<template>
  <article class="proposal-card">
    <header class="proposal-card-head">
      <strong class="proposal-card-title">{{ cardTitle(item) }}</strong>
      <StatusBadge type="aiProposal" :code="item.status" />
    </header>

    <dl v-if="item.kind === 'OUT_OF_ORDER'" class="proposal-card-body">
      <dt>판매 불가</dt>
      <dd>{{ periodText(detail.startDate, detail.endDate) }}</dd>
      <dt>판매 재개</dt>
      <dd>{{ resumeText(detail.resumeDate) }}</dd>
      <dt>사유</dt>
      <dd>{{ detail.outReason ?? EMPTY }}</dd>
      <dt>재고 영향</dt>
      <dd>{{ detail.roomTypeCode ?? EMPTY }} 판매 가능 −1 (기간 동안)</dd>
      <dt>투숙객</dt>
      <dd>
        <template v-if="affected.length === 0">없음</template>
        <ul v-else class="proposal-card-list">
          <li v-for="reservation in affected" :key="reservation.reservationId">
            {{ affectedText(reservation) }}
          </li>
        </ul>
      </dd>
    </dl>

    <dl v-else-if="item.kind === 'ROOM_MOVE'" class="proposal-card-body">
      <dt>게스트</dt>
      <dd>{{ detail.guestName ?? EMPTY }}</dd>
      <dt>호실</dt>
      <dd>
        {{ moveText(detail) }}
        <span class="proposal-card-muted">{{ alternativesText(detail) }}</span>
      </dd>
      <dt>기간</dt>
      <dd>
        {{
          detail.moveDate && detail.checkOutDate
            ? formatDateRange(detail.moveDate, detail.checkOutDate)
            : EMPTY
        }}
      </dd>
      <dt>이유</dt>
      <dd>{{ moveCauseText(detail.cause) }}</dd>
    </dl>

    <dl v-else-if="item.kind === 'ROOM_ASSIGN'" class="proposal-card-body">
      <dt>게스트</dt>
      <dd>{{ detail.guestName ?? EMPTY }}</dd>
      <dt>호실</dt>
      <dd>
        {{ roomText(detail.roomNo) }}
        <span class="proposal-card-muted">{{ alternativesText(detail) }}</span>
      </dd>
      <dt>숙박</dt>
      <dd>
        {{
          detail.checkInDate && detail.checkOutDate
            ? formatDateRange(detail.checkInDate, detail.checkOutDate)
            : EMPTY
        }}
      </dd>
    </dl>

    <p v-if="item.reason" class="proposal-card-reason">{{ item.reason }}</p>
    <p v-if="hasMoves" class="proposal-card-note">묶인 객실 변경 제안을 먼저 승인하십시오.</p>

    <footer class="proposal-card-foot">
      <Button label="승인함에서 열기" icon="pi pi-inbox" outlined size="small" @click="openInbox" />
    </footer>
  </article>
</template>

<style scoped>
.proposal-card {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding: 14px 16px;
  border: 1px solid var(--p-pms-line-section);
  border-left: 3px solid var(--p-primary-color);
  border-radius: 8px;
  background: var(--p-content-background);
}

.proposal-card-head {
  display: flex;
  align-items: baseline;
  justify-content: space-between;
  gap: 8px;
}

.proposal-card-title {
  font-size: 15px;
  color: var(--p-pms-strong);
}

.proposal-card-body {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 6px 12px;
  margin: 0;
  font-size: 14px;
}

.proposal-card-body dt {
  color: var(--p-pms-muted);
}

.proposal-card-body dd {
  margin: 0;
  color: var(--p-pms-text);
}

.proposal-card-list {
  margin: 0;
  padding: 0;
  list-style: none;
}

.proposal-card-muted {
  margin-left: 6px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.proposal-card-reason,
.proposal-card-note {
  margin: 0;
  font-size: 13px;
}

.proposal-card-reason {
  color: var(--p-pms-muted);
}

.proposal-card-note {
  color: var(--p-pms-warn);
}

.proposal-card-foot {
  display: flex;
  justify-content: flex-end;
  padding-top: 10px;
  border-top: 1px solid var(--p-pms-line-row);
}
</style>
