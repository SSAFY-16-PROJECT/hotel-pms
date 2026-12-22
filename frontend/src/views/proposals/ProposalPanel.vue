<!-- AI-01 (11)~(15) 상세 패널: 이유·배정 조건·후보·승인할 값, 한 건 승인·거절 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Message from 'primevue/message'
import Select from 'primevue/select'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { EMPTY } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { approveProposal, fetchProposal } from '@/api/proposals'
import { fetchRoomCandidates } from '@/api/frontdesk'
import { fetchUsers } from '@/api/settings'
import { featureLabels } from '@/views/rooms/roomFeatures'
import { cleaningText, panelTitle, passedText, readinessText } from './proposalFormat'

// 승인할 값 문제: 제안은 그대로 두고 다른 값을 고르게 함(AP-06)
const VALUE_PROBLEMS = ['I003', 'I004', 'I005', 'I006']

const props = defineProps({
  proposalId: { type: Number, required: true },
})

// approved: AP-06 응답(다음 행 선택), reject: 거절 다이얼로그 열기, changed: 목록 다시 불러오기
const emit = defineEmits(['approved', 'reject', 'changed'])

const { banner, handle, clear } = useApiError()
const detail = ref(null)
const otherRooms = ref([])
const housekeepers = ref([])
const value = ref(null)
const loading = ref(false)
const saving = ref(false)
let requestNo = 0

const isRoomKind = computed(() => ['ROOM_ASSIGN', 'ROOM_MOVE'].includes(detail.value?.kind))
const isProposed = computed(() => detail.value?.status === 'PROPOSED')
const originalValue = computed(() => {
  if (!detail.value) {
    return null
  }
  if (isRoomKind.value) {
    return detail.value.candidates?.[0]?.roomId ?? null
  }
  return detail.value.kind === 'HK_ASSIGN' ? detail.value.payload?.assigneeId ?? null : null
})
const modified = computed(() => value.value !== null && value.value !== originalValue.value)

// 승인할 호실: 후보 1~3위(지금 빈 것) + 후보 밖 다른 빈 호실(OP-06)
const roomOptions = computed(() => {
  const candidates = (detail.value?.candidates ?? [])
    .filter((room) => room.available)
    .map((room) => ({
      value: room.roomId,
      label: `${room.roomNo} · ${room.rank}위 · ${readinessText(room.readiness)}`,
    }))
  const known = new Set(candidates.map((option) => option.value))
  const others = otherRooms.value
    .filter((room) => !known.has(room.roomId))
    .map((room) => ({ value: room.roomId, label: `${room.roomNo} · ${room.typeCode} · 후보 밖` }))
  return [...candidates, ...others]
})
const assigneeOptions = computed(() =>
  housekeepers.value.map((user) => ({ value: user.id, label: user.name })),
)

watch(
  () => props.proposalId,
  () => load(),
  { immediate: true },
)

async function load() {
  const no = ++requestNo
  clear()
  loading.value = true
  try {
    const next = await fetchProposal(props.proposalId)
    if (no !== requestNo) {
      return
    }
    detail.value = next
    value.value = next.approvedPayload?.roomId ?? next.approvedPayload?.assigneeId ?? originalValue.value
    loadOptions(next, no)
  } catch (error) {
    handle(error)
  } finally {
    if (no === requestNo) {
      loading.value = false
    }
  }
}

// 고를 값 목록은 실패해도 패널은 그대로(후보 1~3위만)
async function loadOptions(next, no) {
  otherRooms.value = []
  if (next.status !== 'PROPOSED') {
    return
  }
  try {
    if (['ROOM_ASSIGN', 'ROOM_MOVE'].includes(next.kind)) {
      const result = await fetchRoomCandidates(next.targetId)
      if (no === requestNo) {
        otherRooms.value = [
          ...result.sameType.rooms.map((room) => ({ ...room, typeCode: result.sameType.roomTypeCode })),
          ...result.upperTypes.flatMap((group) =>
            group.rooms.map((room) => ({ ...room, typeCode: group.roomTypeCode })),
          ),
        ]
      }
    } else if (next.kind === 'HK_ASSIGN' && housekeepers.value.length === 0) {
      const users = await fetchUsers()
      housekeepers.value = users.filter((user) => user.role === 'HOUSEKEEPING' && user.active)
    }
  } catch {
    // 후보 밖 선택지만 빠짐
  }
}

function pickCandidate(room) {
  if (isProposed.value && room.available) {
    value.value = room.roomId
  }
}

async function approve() {
  clear()
  saving.value = true
  try {
    const body = !modified.value
      ? {}
      : isRoomKind.value
        ? { roomId: value.value }
        : { assigneeId: value.value }
    const result = await approveProposal(props.proposalId, body)
    notifySuccess(result.applyResult)
    emit('approved', result)
  } catch (error) {
    handle(error)
    const code = error.response?.data?.code
    // 후보·상태를 다시 불러오고 사유는 남김(AI-01 (15)). 승인할 값 문제가 아니면 목록도 다시
    const message = banner.value
    await load()
    banner.value = message
    if (!VALUE_PROBLEMS.includes(code)) {
      emit('changed')
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <aside class="proposal-panel">
    <template v-if="detail">
      <header class="panel-header">
        <h2 class="panel-title tabular-nums">{{ panelTitle(detail) }}</h2>
        <StatusBadge type="aiProposal" :code="detail.status" />
      </header>

      <Message v-if="banner" :severity="banner.severity" size="small" class="panel-banner">{{ banner.text }}</Message>

      <section v-if="detail.kind === 'ROOM_ASSIGN'" class="panel-section">
        <h3 class="panel-label">요청 사항</h3>
        <p class="panel-text">{{ detail.detail.specialRequest ?? '요청 없음' }}</p>
      </section>

      <section class="panel-section">
        <h3 class="panel-label">이유</h3>
        <p class="panel-text">{{ detail.reason ?? EMPTY }}</p>
        <p v-if="detail.applyResult" class="panel-text is-muted">{{ detail.applyResult }}</p>
      </section>

      <section v-if="detail.checks" class="panel-section">
        <h3 class="panel-label">배정 조건</h3>
        <dl class="panel-checks">
          <dt>통과</dt>
          <dd>{{ passedText(detail.checks.passed) }}</dd>
          <template v-if="detail.checks.cleaning">
            <dt>확인</dt>
            <dd class="is-warn">{{ cleaningText(detail.checks.cleaning) }}</dd>
          </template>
          <template v-if="detail.checks.overlaps.length">
            <dt>겹침</dt>
            <dd>
              <div v-for="overlap in detail.checks.overlaps" :key="overlap.proposalId">
                {{ overlap.roomNo }} {{ overlap.guestName ?? '' }} 후보
              </div>
            </dd>
          </template>
        </dl>
      </section>

      <section v-if="detail.candidates" class="panel-section">
        <h3 class="panel-label">후보 호실</h3>
        <table class="panel-candidates">
          <tbody>
            <tr
              v-for="room in detail.candidates"
              :key="room.roomId"
              :class="{ 'is-unavailable': !room.available, 'is-picked': room.roomId === value }"
              @click="pickCandidate(room)"
            >
              <td class="tabular-nums">{{ room.roomNo }}</td>
              <td>{{ room.matched.length ? featureLabels(room.matched) : '맞는 조건 없음' }}</td>
              <td>{{ room.available ? readinessText(room.readiness) : '사용 불가' }}</td>
            </tr>
          </tbody>
        </table>
      </section>

      <section v-if="detail.batch.length" class="panel-section">
        <h3 class="panel-label">같은 묶음</h3>
        <div v-for="member in detail.batch" :key="member.id" class="panel-batch">
          <span class="tabular-nums">{{ member.title }}</span>
          <StatusBadge type="aiProposal" :code="member.status" />
        </div>
        <p class="panel-text is-muted">묶음으로 승인하지 않습니다. 건마다 승인하십시오.</p>
      </section>

      <section v-if="isProposed" class="panel-section">
        <h3 class="panel-label">승인할 값</h3>
        <Select
          v-if="isRoomKind"
          v-model="value"
          :options="roomOptions"
          option-label="label"
          option-value="value"
          placeholder="호실 선택"
          aria-label="승인할 호실"
          fluid
        />
        <Select
          v-else-if="detail.kind === 'HK_ASSIGN'"
          v-model="value"
          :options="assigneeOptions"
          option-label="label"
          option-value="value"
          placeholder="담당자 선택"
          aria-label="승인할 담당자"
          fluid
        />
        <p v-else class="panel-text is-muted">고장 처리 제안은 고칠 수 없습니다. 그대로 승인하거나 거절하십시오.</p>
        <p v-if="modified" class="panel-text is-muted">원래 제안과 달라 수정 승인으로 기록합니다.</p>
      </section>

      <footer v-if="isProposed" class="panel-actions">
        <Button
          label="거절"
          severity="secondary"
          outlined
          class="panel-reject"
          :disabled="saving"
          @click="emit('reject', detail)"
        />
        <Button
          label="이 제안 승인"
          class="panel-approve"
          :loading="saving"
          :disabled="loading || (isRoomKind && !value)"
          @click="approve"
        />
      </footer>
    </template>
    <p v-else-if="banner" class="panel-text panel-empty">{{ banner.text }}</p>
  </aside>
</template>

<style scoped>
.proposal-panel {
  position: sticky;
  top: 16px;
  width: 320px;
  flex-shrink: 0;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
  background: var(--p-surface-0);
}

.panel-header {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
  padding: 14px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.panel-title {
  margin: 0;
  font-size: 18px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.panel-banner {
  margin: 12px 16px 0;
}

.panel-section {
  display: flex;
  flex-direction: column;
  gap: 6px;
  padding: 12px 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.panel-label {
  margin: 0;
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-head);
}

.panel-text {
  margin: 0;
  font-size: 13px;
  line-height: 19px;
  color: var(--p-pms-text);
}

.panel-empty {
  padding: 16px;
}

.is-muted {
  color: var(--p-pms-muted);
}

.is-warn {
  color: var(--p-pms-warn);
}

.panel-checks {
  display: grid;
  grid-template-columns: 40px 1fr;
  gap: 4px 8px;
  margin: 0;
  font-size: 13px;
}

.panel-checks dt {
  color: var(--p-pms-muted);
}

.panel-checks dd {
  margin: 0;
}

.panel-candidates {
  width: 100%;
  border-collapse: separate;
  border-spacing: 0 2px;
  font-size: 12px;
}

.panel-candidates td {
  height: 32px;
  padding: 0 8px;
}

.panel-candidates td:first-child {
  width: 52px;
  border-radius: 5px 0 0 5px;
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.panel-candidates td:last-child {
  border-radius: 0 5px 5px 0;
  text-align: right;
  white-space: nowrap;
}

.panel-candidates tr {
  cursor: pointer;
}

.panel-candidates tr:hover td,
.panel-candidates tr.is-picked td {
  background: var(--p-pms-subtle);
}

.panel-candidates tr.is-picked {
  outline: 1px solid var(--p-primary-color);
  outline-offset: -1px;
  border-radius: 5px;
}

.panel-candidates tr.is-unavailable,
.panel-candidates tr.is-unavailable td:first-child {
  color: var(--p-pms-muted);
  cursor: default;
}

.panel-candidates tr.is-unavailable:hover td {
  background: none;
}

.panel-batch {
  display: flex;
  justify-content: space-between;
  gap: 8px;
  font-size: 13px;
}

.panel-actions {
  display: flex;
  gap: 8px;
  padding: 14px 16px;
}

.panel-reject {
  flex: 1;
}

.panel-approve {
  flex: 2;
}
</style>
