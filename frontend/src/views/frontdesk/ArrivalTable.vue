<!-- FRT-01 도착 탭: 체크인 전 행, 이어서 체크인 완료 그룹. 행 안 파란 버튼은 지금 할 일 하나 -->
<script setup>
import { computed, ref } from 'vue'
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { EMPTY } from '@/common/format'
import CheckInDialog from './CheckInDialog.vue'
import RoomAssignDialog from './RoomAssignDialog.vue'
import { PENDING_SCREENS } from './frontDeskLinks'
import {
  arrivalTimeText,
  checkedInGroupText,
  housekeepingText,
  isNextDayArrival,
  roomWaitText,
} from './frontdeskFormat'

const props = defineProps({
  rows: { type: Array, required: true },
  businessDate: { type: String, required: true },
  nightAuditRunning: { type: Boolean, default: false },
  loading: { type: Boolean, default: false },
})

// 배정·체크인 저장 뒤 목록과 요약을 다시 불러옴
const emit = defineEmits(['changed'])

const router = useRouter()

const assignVisible = ref(false)
const checkInVisible = ref(false)
const target = ref(null)
const preselectRoomId = ref(null)

const groups = computed(() => {
  const waiting = props.rows.filter((row) => row.status === 'CONFIRMED')
  const done = props.rows.filter((row) => row.status === 'IN_HOUSE')
  return [
    { key: 'waiting', rows: waiting },
    { key: 'done', rows: done },
  ].filter((group) => group.rows.length > 0)
})

function openAssign(row, roomId = null) {
  target.value = row
  preselectRoomId.value = roomId
  assignVisible.value = true
}

function openCheckIn(row) {
  target.value = row
  checkInVisible.value = true
}

function openReservation(row) {
  router.push(`/reservations/${row.reservationNo}`)
}

function typeText(row) {
  if (row.bookedRoomTypeCode !== row.roomTypeCode) {
    return `${row.roomTypeCode} · 예약 ${row.bookedRoomTypeCode}`
  }
  return row.roomTypeCode
}

function visitText(row) {
  return row.visitCount > 0 ? ` · 재방문 ${row.visitCount}회` : ''
}
</script>

<template>
  <template v-for="(group, index) in groups" :key="group.key">
    <h2 class="arrival-group">
      {{ group.key === 'done' ? checkedInGroupText(group.rows) : `도착 예정 ${group.rows.length}` }}
    </h2>
    <DataTable
      :value="group.rows"
      :loading="loading"
      :show-headers="index === 0"
      data-key="reservationId"
      size="small"
      row-hover
      :class="['arrival-table', { 'is-done': group.key === 'done' }]"
      @row-click="openReservation($event.data)"
    >
      <Column header="도착" class="col-time">
        <template #body="{ data }">
          <span :class="['arrival-time', { 'is-unknown': !data.eta }]">
            {{ arrivalTimeText(data) }}
          </span>
          <div v-if="isNextDayArrival(data, businessDate)" class="cell-sub">다음 날 새벽</div>
        </template>
      </Column>
      <Column header="게스트" class="col-guest">
        <template #body="{ data }">
          <div class="cell-main">{{ data.guestName ?? EMPTY }}</div>
          <div
            v-if="data.nameCheckNeeded"
            v-tooltip.top="`예약 이름: ${data.bookedGuestName}`"
            class="cell-sub is-warn"
          >
            이름 확인 필요
          </div>
          <div class="cell-sub tabular-nums">
            성인 {{ data.adults }} · 아동 {{ data.children }}{{ visitText(data) }}
          </div>
        </template>
      </Column>
      <Column header="호실" class="col-room">
        <template #body="{ data }">
          <template v-if="data.room">
            <div class="room-line">
              <span class="room-no tabular-nums">{{ data.room.roomNo }}</span>
              <StatusBadge type="roomClean" :code="data.room.hkStatus" />
            </div>
            <div class="cell-sub">
              {{ typeText(data) }}
              <template v-if="data.room.housekeeping && !data.room.ready">
                · {{ housekeepingText(data.room.housekeeping) }}
              </template>
            </div>
          </template>
          <template v-else>
            <div class="room-line">
              <span class="room-unassigned">미배정</span>
              <span v-if="data.overbookingAffected" v-tooltip.top="'오버부킹 영향'">
                <StatusBadge type="overbooking" code="OPEN" />
              </span>
            </div>
            <div class="cell-sub">{{ typeText(data) }}</div>
          </template>
        </template>
      </Column>
      <Column header="요청" class="col-request">
        <template #body="{ data }">
          <span v-if="data.specialRequest" v-tooltip.top="data.specialRequest" class="request-text">
            {{ data.specialRequest }}
          </span>
          <span v-else class="cell-sub">{{ EMPTY }}</span>
        </template>
      </Column>
      <Column header="예약번호" class="col-no">
        <template #body="{ data }">
          <div class="reservation-no tabular-nums">{{ data.reservationNo }}</div>
          <div class="cell-sub source-line tabular-nums">
            <StatusBadge type="reservationSource" :code="data.source" />
            <span v-if="data.otaReservationNo">{{ data.otaReservationNo }}</span>
          </div>
        </template>
      </Column>
      <Column header="" class="col-action">
        <template #body="{ data }">
          <div class="row-actions" @click.stop>
            <!-- 체크인 완료: 폴리오 -->
            <Button
              v-if="data.status === 'IN_HOUSE'"
              label="폴리오"
              text
              size="small"
              severity="secondary"
              class="row-button"
              @click="router.push(`/reservations/${data.reservationNo}?tab=folio`)"
            />
            <!-- 미배정: 배정, 오버부킹 영향이면 처리도 -->
            <template v-else-if="!data.room">
              <span v-if="data.overbookingAffected" v-tooltip.top="PENDING_SCREENS.overbooking">
                <Button label="처리" text size="small" severity="danger" disabled />
              </span>
              <Button
                label="배정"
                outlined
                size="small"
                class="row-button"
                @click="openAssign(data)"
              />
            </template>
            <!-- 준비됨: 체크인. 일 마감 중이면 막음(D-36) -->
            <span
              v-else-if="data.room.ready"
              v-tooltip.top="nightAuditRunning ? '일 마감 중입니다' : null"
            >
              <Button
                label="체크인"
                size="small"
                class="row-button"
                :disabled="nightAuditRunning"
                @click="openCheckIn(data)"
              />
            </span>
            <!-- 준비 안 됨: 버튼 대신 상태, 준비된 같은 타입 호실이 있으면 변경 -->
            <template v-else>
              <span class="wait-text">{{ roomWaitText(data.room) }}</span>
              <Button
                v-if="data.suggestedRoom"
                :label="`${data.suggestedRoom.roomNo}로 변경`"
                text
                size="small"
                @click="openAssign(data, data.suggestedRoom.roomId)"
              />
            </template>
          </div>
        </template>
      </Column>
    </DataTable>
  </template>

  <RoomAssignDialog
    v-model:visible="assignVisible"
    :reservation-id="target?.reservationId"
    :preselect-room-id="preselectRoomId"
    @assigned="emit('changed')"
  />
  <CheckInDialog
    v-model:visible="checkInVisible"
    :reservation-id="target?.reservationId"
    @checked-in="emit('changed')"
    @changed="emit('changed')"
  />
</template>

<style scoped>
.arrival-table :deep(table) {
  table-layout: fixed;
}

.arrival-table :deep(tbody tr) {
  height: 50px;
  cursor: pointer;
}

.arrival-table.is-done :deep(tbody tr) {
  height: 46px;
  color: var(--p-pms-muted);
}

.arrival-group {
  display: flex;
  align-items: center;
  height: 32px;
  margin: 0;
  padding: 0 12px;
  border-bottom: 1px solid var(--p-pms-line-row);
  background: var(--p-pms-subtle);
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.arrival-table :deep(.col-time) {
  width: 96px;
}

.arrival-table :deep(.col-guest) {
  width: 210px;
}

.arrival-table :deep(.col-room) {
  width: 180px;
}

.arrival-table :deep(.col-no) {
  width: 160px;
}

.arrival-table :deep(.col-action) {
  width: 190px;
  text-align: right;
}

.arrival-time {
  font-size: 15px;
  font-weight: 600;
  font-variant-numeric: tabular-nums;
  color: var(--p-pms-strong);
}

.arrival-time.is-unknown {
  font-weight: 400;
  color: var(--p-pms-muted);
}

.cell-main {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
  font-size: 14px;
  font-weight: 500;
  color: var(--p-pms-strong);
}

.cell-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.cell-sub.is-warn {
  color: var(--p-pms-warn);
  font-weight: 600;
}

.room-line {
  display: flex;
  align-items: center;
  gap: 8px;
}

.room-no {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.room-unassigned {
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-warn);
}

.reservation-no {
  color: var(--p-pms-muted);
}

.source-line {
  display: flex;
  align-items: center;
  gap: 6px;
}

.source-line :deep(.status-text) {
  font-size: 12px;
}

.request-text {
  display: -webkit-box;
  max-width: 520px;
  overflow: hidden;
  -webkit-box-orient: vertical;
  -webkit-line-clamp: 2;
  line-height: 18px;
}

.row-actions {
  display: flex;
  align-items: center;
  justify-content: flex-end;
  gap: 4px;
}

.row-button {
  min-width: 76px;
}

.wait-text {
  font-size: 12px;
  color: var(--p-pms-warn);
}

.is-done .cell-main,
.is-done .room-no,
.is-done .arrival-time {
  color: var(--p-pms-muted);
}
</style>
