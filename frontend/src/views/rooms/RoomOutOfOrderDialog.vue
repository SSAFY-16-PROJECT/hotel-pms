<!-- ROM-P01 고장 등록·해제 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import DatePicker from 'primevue/datepicker'
import Dialog from 'primevue/dialog'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { EMPTY, formatDate, formatShortDate } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { fetchOutOfOrderImpact, registerOutOfOrder, releaseOutOfOrder } from '@/api/rooms'
import { useHotelStore } from '@/stores/hotel'
import RoomAssignDialog from '@/views/frontdesk/RoomAssignDialog.vue'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  room: { type: Object, default: null },
})

const emit = defineEmits(['saved', 'stale'])

const hotel = useHotelStore()
const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const range = ref(null)
const reason = ref('')
const impact = ref(null)
const impactLoading = ref(false)
const saving = ref(false)
const assignVisible = ref(false)
const assignTargetId = ref(null)
let impactSeq = 0

const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)
const outOfOrder = computed(() => props.room?.outOfOrder ?? null)
const isRelease = computed(() => outOfOrder.value !== null)
const title = computed(() =>
  props.room ? `${props.room.roomNo}호 ${isRelease.value ? '고장 해제' : '고장 등록'}` : '',
)
const subtitle = computed(() =>
  props.room ? `${props.room.roomTypeCode} · ${props.room.floor}층` : '',
)
const minDate = computed(() => (businessDate.value ? toDate(businessDate.value) : null))

const startDate = computed(() => (range.value?.[0] ? toIso(range.value[0]) : null))
const endDate = computed(() => (range.value?.[1] ? toIso(range.value[1]) : null))
const assigned = computed(() => impact.value?.assignedReservations ?? [])
const overbookingDates = computed(() => impact.value?.overbookingDates ?? [])

const blockedReason = computed(() => {
  if (!startDate.value || !endDate.value || !reason.value.trim()) {
    return '기간과 사유를 입력하십시오'
  }
  if (assigned.value.length > 0) {
    return `배정된 예약 ${assigned.value.length}건을 먼저 다른 호실로 옮기십시오`
  }
  return ''
})
const canRegister = computed(
  () => !blockedReason.value && !impactLoading.value && impact.value?.canRegister === true,
)

const started = computed(
  () => isRelease.value && outOfOrder.value.startDate < (businessDate.value ?? ''),
)
const releaseText = computed(() => {
  if (!isRelease.value) {
    return ''
  }
  const type = props.room.roomTypeCode
  const end = formatShortDate(outOfOrder.value.endDate)
  if (started.value) {
    const lastDay = formatShortDate(addDays(businessDate.value, -1))
    return `마지막 고장일을 ${lastDay}(영업일 전날)으로 줄입니다. ${formatShortDate(businessDate.value)}–${end} ${type} 판매 가능 +1`
  }
  return `고장 기록을 무효로 합니다. ${formatShortDate(outOfOrder.value.startDate)}–${end} ${type} 판매 가능 +1`
})

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  range.value = null
  reason.value = ''
  impact.value = null
  impactLoading.value = false
})

watch([startDate, endDate], loadImpact)

function toIso(date) {
  const pad = (value) => String(value).padStart(2, '0')
  return `${date.getFullYear()}-${pad(date.getMonth() + 1)}-${pad(date.getDate())}`
}

function toDate(iso) {
  const [year, month, day] = iso.split('-').map(Number)
  return new Date(year, month - 1, day)
}

function addDays(iso, days) {
  const date = toDate(iso)
  date.setDate(date.getDate() + days)
  return toIso(date)
}

function periodText(from, to) {
  return from === to ? formatShortDate(from) : `${formatShortDate(from)}–${formatShortDate(to)}`
}

async function loadImpact() {
  impact.value = null
  if (!props.room || isRelease.value || !startDate.value || !endDate.value) {
    return
  }
  const seq = ++impactSeq
  clear()
  impactLoading.value = true
  try {
    const result = await fetchOutOfOrderImpact(props.room.id, {
      startDate: startDate.value,
      endDate: endDate.value,
    })
    if (seq === impactSeq) {
      impact.value = result
    }
  } catch (error) {
    if (seq === impactSeq) {
      handle(error)
    }
  } finally {
    if (seq === impactSeq) {
      impactLoading.value = false
    }
  }
}

function onReassigned() {
  emit('saved')
  loadImpact()
}

function openAssign(item) {
  assignTargetId.value = item.reservationId
  assignVisible.value = true
}

async function register() {
  if (!canRegister.value || saving.value) {
    return
  }
  const roomNo = props.room.roomNo
  const ok = await confirmAction({
    header: '고장 등록',
    message: `${roomNo}호를 ${periodText(startDate.value, endDate.value)} 판매 불가로 바꿉니다. StayLink 남은 객실이 줄어듭니다.`,
    acceptLabel: '고장 등록',
  })
  if (!ok) {
    return
  }
  clear()
  saving.value = true
  try {
    await registerOutOfOrder(props.room.id, {
      startDate: startDate.value,
      endDate: endDate.value,
      reason: reason.value.trim(),
    })
    notifySuccess(`${roomNo}호를 고장 처리했습니다`)
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    const reservations = error.response?.data?.data?.reservations
    if (reservations && impact.value) {
      impact.value = { ...impact.value, assignedReservations: reservations, canRegister: false }
    }
  } finally {
    saving.value = false
  }
}

async function release() {
  if (saving.value) {
    return
  }
  const roomNo = props.room.roomNo
  clear()
  saving.value = true
  try {
    await releaseOutOfOrder(props.room.id, outOfOrder.value.id)
    notifySuccess(`${roomNo}호 고장을 해제했습니다`)
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
      emit('stale')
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
    :style="{ width: '560px' }"
  >
    <template #header>
      <div class="ooo-header">
        <h2 class="ooo-title">{{ title }}</h2>
        <span class="ooo-subtitle">{{ subtitle }}</span>
      </div>
    </template>

    <div v-if="room" class="ooo-body">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

      <template v-if="isRelease">
        <dl class="ooo-info">
          <dt>기간</dt>
          <dd class="tabular-nums">
            {{ formatDate(outOfOrder.startDate) }} – {{ formatDate(outOfOrder.endDate) }}
          </dd>
          <dt>사유</dt>
          <dd>{{ outOfOrder.reason }}</dd>
        </dl>
        <p class="ooo-text">{{ releaseText }}</p>
        <p v-if="started" class="ooo-help">호실은 청소 필요로 바뀌어 점검 뒤 판매합니다.</p>
      </template>

      <template v-else>
        <FormField
          label="기간 (시작일 – 마지막 판매 불가일)"
          for-id="ooo-range"
          required
          :error="fieldErrors.startDate || fieldErrors.endDate"
        >
          <DatePicker
            v-model="range"
            input-id="ooo-range"
            selection-mode="range"
            date-format="yy.mm.dd"
            :min-date="minDate"
            :manual-input="false"
            hide-on-range-selection
            show-icon
            fluid
          />
        </FormField>
        <FormField label="사유" for-id="ooo-reason" required :error="fieldErrors.reason">
          <InputText
            id="ooo-reason"
            v-model="reason"
            maxlength="200"
            :invalid="!!fieldErrors.reason"
            fluid
          />
        </FormField>

        <section v-if="startDate && endDate" class="ooo-impact">
          <h3 class="ooo-impact-title">영향</h3>
          <p v-if="impactLoading" class="ooo-help">영향을 계산하고 있습니다</p>
          <template v-else-if="impact">
            <dl class="ooo-info">
              <dt>판매 가능</dt>
              <dd>
                {{ room.roomTypeCode }} {{ periodText(startDate, endDate) }}
                {{ startDate === endDate ? '−1' : '각 −1' }} (StayLink에도 반영)
              </dd>
              <dt>배정된 예약</dt>
              <dd>
                <span v-if="assigned.length === 0">없음</span>
                <ul v-else class="ooo-reservations">
                  <li v-for="item in assigned" :key="item.reservationId">
                    <span>
                      {{ item.reservationNo ?? EMPTY }} {{ item.guestName ?? '' }} ·
                      {{
                        item.status === 'IN_HOUSE'
                          ? '투숙 중'
                          : `${formatShortDate(item.checkInDate ?? item.assignmentStartDate)} 도착`
                      }}
                    </span>
                    <span
                      v-tooltip.top="
                        item.status === 'IN_HOUSE' ? '객실 변경 화면을 준비하고 있습니다' : null
                      "
                    >
                      <Button
                        label="재배정"
                        text
                        size="small"
                        :disabled="item.status === 'IN_HOUSE'"
                        @click="openAssign(item)"
                      />
                    </span>
                  </li>
                </ul>
              </dd>
            </dl>
            <Message v-if="overbookingDates.length > 0" severity="error">
              고장으로 {{ room.roomTypeCode }}
              {{ overbookingDates.map(formatShortDate).join(', ') }} 판매 수가 실제 객실 수를
              넘습니다. 오버부킹 건이 생깁니다.
            </Message>
          </template>
        </section>
      </template>
    </div>

    <template #footer>
      <span v-if="!isRelease && blockedReason" class="ooo-blocked">{{ blockedReason }}</span>
      <Button type="button" label="취소" text :disabled="saving" @click="visible = false" />
      <Button v-if="isRelease" type="button" label="고장 해제" :loading="saving" @click="release" />
      <Button
        v-else
        type="button"
        label="고장 등록"
        severity="danger"
        :loading="saving"
        :disabled="!canRegister"
        @click="register"
      />
    </template>

    <RoomAssignDialog
      v-model:visible="assignVisible"
      :reservation-id="assignTargetId"
      @assigned="onReassigned"
    />
  </Dialog>
</template>

<style scoped>
.ooo-header {
  display: flex;
  align-items: baseline;
  gap: 8px;
}

.ooo-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.ooo-subtitle {
  font-size: 14px;
  color: var(--p-pms-muted);
}

.ooo-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.ooo-info {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 8px;
  margin: 0;
}

.ooo-info dt {
  color: var(--p-pms-muted);
}

.ooo-info dd {
  margin: 0;
}

.ooo-impact {
  display: flex;
  flex-direction: column;
  gap: 12px;
  padding-top: 12px;
  border-top: 1px solid var(--p-pms-line-section);
}

.ooo-impact-title {
  margin: 0;
  font-size: 14px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.ooo-reservations {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin: 0;
  padding: 0;
  list-style: none;
}

.ooo-reservations li {
  display: flex;
  align-items: center;
  justify-content: space-between;
  gap: 8px;
}

.ooo-text {
  margin: 0;
  color: var(--p-pms-text);
}

.ooo-help {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.ooo-blocked {
  margin-right: auto;
  font-size: 13px;
  color: var(--p-pms-muted);
}
</style>
