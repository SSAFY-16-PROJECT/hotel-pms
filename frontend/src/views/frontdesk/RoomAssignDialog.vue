<!-- FRT-P01 호실 배정 다이얼로그 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Dialog from 'primevue/dialog'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Select from 'primevue/select'
import Tab from 'primevue/tab'
import TabList from 'primevue/tablist'
import TabPanel from 'primevue/tabpanel'
import TabPanels from 'primevue/tabpanels'
import Tabs from 'primevue/tabs'
import FormField from '@/common/components/FormField.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { formatDateRange, formatShortDate } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { assignRoom, changeRoom, fetchRoomCandidates } from '@/api/frontdesk'
import { featureLabels } from '@/views/rooms/roomFeatures'
import { housekeepingText, staySubtitle } from './frontdeskFormat'

const REASONS = [
  { value: 'OUT_OF_ORDER', label: '고장' },
  { value: 'GUEST_REQUEST', label: '고객 요청' },
  { value: 'OTHER', label: '기타(직접 입력)' },
]

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  reservationId: { type: Number, default: null },
  // FRT-01 "204로 변경"에서 열 때 미리 고를 호실
  preselectRoomId: { type: Number, default: null },
  defaultReason: { type: String, default: null },
})

const emit = defineEmits(['assigned'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const candidates = ref(null)
const loading = ref(false)
const tab = ref('same')
const selectedRoomId = ref(null)
const openUnavailable = ref({})
const saving = ref(false)
const reasonCode = ref(null)
const reasonText = ref('')

const reservation = computed(() => candidates.value?.reservation ?? null)
const isMove = computed(() => candidates.value?.mode === 'MOVE')
const title = computed(() => {
  if (isMove.value) {
    return '객실 변경'
  }
  return reservation.value?.currentRoomId ? '호실 변경' : '호실 배정'
})
const subtitle = computed(() => {
  if (!reservation.value) {
    return ''
  }
  if (isMove.value) {
    const { currentRoomNo, roomTypeCode } = reservation.value
    const { fromDate, toDate } = candidates.value
    return `${currentRoomNo} ${roomTypeCode} · 남은 기간 ${formatDateRange(fromDate, toDate)}`
  }
  return staySubtitle(reservation.value)
})
const moveNotice = computed(() => {
  const { currentRoomNo, checkInDate } = reservation.value
  const dirty = `${currentRoomNo}호는 청소 필요가 되고 퇴실 정비 작업이 생깁니다.`
  return checkInDate === candidates.value.fromDate ? `기존 배정을 해제합니다. ${dirty}` : dirty
})
const hasReason = computed(
  () => reasonCode.value !== null && (reasonCode.value !== 'OTHER' || reasonText.value.trim() !== ''),
)
const canSave = computed(() => selected.value !== null && (!isMove.value || hasReason.value))
const groups = computed(() => {
  if (!candidates.value) {
    return []
  }
  return [
    { ...candidates.value.sameType, isUpper: false },
    ...candidates.value.upperTypes.map((group) => ({ ...group, isUpper: true })),
  ]
})
const selected = computed(() => {
  for (const group of groups.value) {
    const room = group.rooms.find((item) => item.roomId === selectedRoomId.value)
    if (room) {
      return { room, group }
    }
  }
  return null
})
// 무상 업그레이드: 지금 예약 타입보다 높은 타입 호실
const isUpgrade = computed(
  () => selected.value?.group.isUpper && selected.value.group.roomTypeCode !== reservation.value.roomTypeCode,
)
const submitLabel = computed(() => {
  const roomNo = selected.value?.room.roomNo
  if (isMove.value) {
    return roomNo ? `${roomNo}호로 변경` : '변경'
  }
  return roomNo ? `${roomNo} 배정` : '배정'
})

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  candidates.value = null
  tab.value = 'same'
  selectedRoomId.value = props.preselectRoomId
  openUnavailable.value = {}
  reasonCode.value = props.defaultReason
  reasonText.value = ''
  load()
})

async function load() {
  loading.value = true
  try {
    candidates.value = await fetchRoomCandidates(props.reservationId)
    if (selected.value?.group.isUpper) {
      tab.value = 'upper'
    }
    if (!selected.value) {
      selectedRoomId.value = null
    }
  } catch (error) {
    handle(error)
  } finally {
    loading.value = false
  }
}

function unavailableText(item) {
  switch (item.reason) {
    case 'ASSIGNED':
      return `${item.reservationNo ?? ''} ${item.guestName ?? ''} 배정`.trim()
    case 'IN_HOUSE':
      return `투숙 중 ${item.guestName ?? ''}`.trim()
    case 'OUT_OF_ORDER':
      return `고장 (${formatShortDate(item.outOfOrderEndDate)}까지)`
    default:
      return '청소가 끝나지 않음'
  }
}

function roomNote(room) {
  const notes = []
  if (room.proposedForThis) {
    notes.push('승인함 제안 호실')
  }
  room.proposedForOthers.forEach((other) => notes.push(`${other.guestName ?? ''} 변경 후보로도 쓰임`.trim()))
  return notes.join(' · ')
}

function toggleUnavailable(roomTypeId) {
  openUnavailable.value = { ...openUnavailable.value, [roomTypeId]: !openUnavailable.value[roomTypeId] }
}

async function save() {
  if (!canSave.value || saving.value) {
    return
  }
  const { room, group } = selected.value
  if (isUpgrade.value) {
    const ok = await confirmAction({
      header: '무상 업그레이드',
      message: `${group.roomTypeCode}로 무상 업그레이드합니다. 요금 차액은 받지 않습니다.`,
      acceptLabel: submitLabel.value,
      severity: 'primary',
    })
    if (!ok) {
      return
    }
  }
  clear()
  saving.value = true
  try {
    const body = { roomId: room.roomId, version: reservation.value.version }
    const result = isMove.value
      ? await changeRoom(props.reservationId, {
          ...body,
          reasonCode: reasonCode.value,
          reasonText: reasonText.value.trim() || null,
        })
      : await assignRoom(props.reservationId, body)
    notifySuccess(isMove.value ? `${room.roomNo}호로 옮겼습니다` : `${room.roomNo}호를 배정했습니다`)
    emit('assigned', result)
    visible.value = false
  } catch (error) {
    handle(error)
    // 그사이 다른 예약 배정·매진: 후보 다시 불러오기(OP-06 규칙)
    if (error.response?.status === 409 || error.response?.status === 422) {
      await load()
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <Dialog
    v-model:visible="visible"
    modal
    :draggable="false"
    :closable="!saving"
    :close-on-escape="!saving"
    :style="{ width: '640px' }"
  >
    <template #header>
      <div class="assign-header">
        <h2 class="assign-title">{{ title }}</h2>
        <span class="assign-subtitle">{{ subtitle }}</span>
      </div>
    </template>

    <div class="assign-body">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <p v-if="loading && !candidates" class="assign-muted">후보 호실을 불러오고 있습니다</p>

      <template v-if="candidates">
        <dl v-if="reservation.currentRoomNo && !isMove" class="assign-request">
          <dt>현재 호실</dt>
          <dd class="tabular-nums">{{ reservation.currentRoomNo }}</dd>
        </dl>
        <dl v-if="reservation.specialRequest" class="assign-request">
          <dt>요청</dt>
          <dd>{{ reservation.specialRequest }}</dd>
        </dl>

        <Tabs v-model:value="tab">
          <TabList>
            <Tab value="same">같은 타입 {{ candidates.sameTypeCount }}</Tab>
            <Tab value="upper" :disabled="candidates.upperTypeCount === 0">
              <span
                v-tooltip.top="
                  candidates.upperTypeCount === 0 ? '상위 타입에 남은 객실이 없습니다' : null
                "
                class="assign-tab-label"
              >
                상위 타입 {{ candidates.upperTypeCount }}
              </span>
            </Tab>
          </TabList>
          <TabPanels :class="{ 'assign-scroll': isMove }">
            <TabPanel
              v-for="panel in ['same', 'upper']"
              :key="panel"
              :value="panel"
            >
              <section
                v-for="group in groups.filter((item) => item.isUpper === (panel === 'upper'))"
                :key="group.roomTypeId"
                class="assign-group"
              >
                <h3 v-if="group.isUpper" class="assign-group-title">
                  {{ group.roomTypeCode }} {{ group.roomTypeName }} · 남은 {{ group.remaining }}실 ·
                  최대 {{ group.maxOccupancy }}명
                </h3>
                <p v-if="group.rooms.length === 0" class="assign-muted">
                  {{
                    isMove && !group.isUpper
                      ? '옮길 수 있는 호실이 없습니다. 청소가 끝나길 기다리거나 상위 타입을 확인하십시오.'
                      : '고를 수 있는 호실이 없습니다'
                  }}
                </p>
                <label v-for="room in group.rooms" :key="room.roomId" class="assign-room">
                  <RadioButton v-model="selectedRoomId" name="assign-room" :value="room.roomId" />
                  <span class="assign-room-no tabular-nums">{{ room.roomNo }}</span>
                  <span class="assign-room-main">
                    <span class="assign-room-line">
                      <StatusBadge type="roomClean" :code="room.hkStatus" />
                      <span v-if="room.features.length > 0" class="assign-muted">
                        {{ featureLabels(room.features) }}
                      </span>
                    </span>
                    <span v-if="room.housekeeping" class="assign-muted">
                      {{ housekeepingText(room.housekeeping) }}
                    </span>
                    <span v-if="roomNote(room)" class="assign-note">{{ roomNote(room) }}</span>
                  </span>
                </label>

                <template v-if="group.unavailable.length > 0">
                  <Button
                    :label="
                      openUnavailable[group.roomTypeId]
                        ? '배정할 수 없는 호실 접기'
                        : `배정할 수 없는 ${group.roomTypeCode} ${group.unavailable.length}실 모두 보기`
                    "
                    text
                    size="small"
                    class="assign-toggle"
                    @click="toggleUnavailable(group.roomTypeId)"
                  />
                  <ul v-if="openUnavailable[group.roomTypeId]" class="assign-unavailable">
                    <li v-for="item in group.unavailable" :key="item.roomId">
                      <span class="tabular-nums">{{ item.roomNo }}</span>
                      <span>{{ unavailableText(item) }}</span>
                    </li>
                  </ul>
                </template>
              </section>
            </TabPanel>
          </TabPanels>
        </Tabs>

        <p v-if="selected && !selected.room.ready" class="assign-muted">
          {{ selected.room.roomNo }}은 청소가 끝나야 체크인 가능
        </p>

        <template v-if="isMove">
          <FormField
            label="사유"
            for-id="room-change-reason"
            required
            :error="fieldErrors.reasonCode || fieldErrors.reasonText"
          >
            <div class="assign-reason">
              <Select
                v-model="reasonCode"
                input-id="room-change-reason"
                :options="REASONS"
                option-label="label"
                option-value="value"
                placeholder="사유 선택"
              />
              <InputText
                v-model="reasonText"
                maxlength="200"
                aria-label="사유 내용"
                :placeholder="reasonCode === 'OTHER' ? '사유 입력' : '내용(선택)'"
              />
            </div>
          </FormField>
          <p class="assign-muted">{{ moveNotice }}</p>
        </template>
      </template>
    </div>

    <template #footer>
      <Button type="button" label="취소" text :disabled="saving" @click="visible = false" />
      <Button
        type="button"
        :label="submitLabel"
        :loading="saving"
        :disabled="!canSave"
        @click="save"
      />
    </template>
  </Dialog>
</template>

<style scoped>
.assign-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.assign-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.assign-subtitle {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.assign-body {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.assign-request {
  display: grid;
  grid-template-columns: 64px 1fr;
  gap: 8px;
  margin: 0;
}

.assign-request dt {
  color: var(--p-pms-muted);
}

.assign-request dd {
  margin: 0;
}

.assign-scroll {
  max-height: 40vh;
  overflow-y: auto;
}

.assign-reason {
  display: grid;
  grid-template-columns: 180px 1fr;
  gap: 8px;
}

.assign-tab-label {
  pointer-events: auto;
}

.assign-group {
  display: flex;
  flex-direction: column;
  gap: 4px;
  padding-top: 8px;
}

.assign-group-title {
  margin: 0;
  font-size: 13px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.assign-room {
  display: flex;
  align-items: flex-start;
  gap: 10px;
  padding: 8px 0;
  border-bottom: 1px solid var(--p-pms-line-section);
  cursor: pointer;
}

.assign-room-no {
  width: 48px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.assign-room-main {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.assign-room-line {
  display: flex;
  gap: 8px;
  align-items: baseline;
}

.assign-note {
  font-size: 12px;
  color: var(--p-pms-text);
}

.assign-muted {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.assign-toggle {
  align-self: flex-start;
}

.assign-unavailable {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.assign-unavailable li {
  display: flex;
  gap: 10px;
}
</style>
