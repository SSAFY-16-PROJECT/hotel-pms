<!-- FRT-P02 체크인 다이얼로그 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Button from 'primevue/button'
import Checkbox from 'primevue/checkbox'
import Dialog from 'primevue/dialog'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import RadioButton from 'primevue/radiobutton'
import Select from 'primevue/select'
import FormField from '@/common/components/FormField.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { notifySuccess } from '@/common/notify'
import { checkIn, fetchStay } from '@/api/frontdesk'
import { COUNTRY_OPTIONS } from '@/views/guests/countries'
import RoomAssignDialog from './RoomAssignDialog.vue'
import {
  housekeepingText,
  isStale,
  lastCleanedText,
  prepaidMethodLabel,
  staySubtitle,
} from './frontdeskFormat'

const DEFAULT_EARLY_FEE = 30000

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  reservationId: { type: Number, default: null },
})

const emit = defineEmits(['checked-in', 'changed'])

const { fieldErrors, banner, handle, clear } = useApiError()

const stay = ref(null)
const loading = ref(false)
const saving = ref(false)
const assignVisible = ref(false)

const idChecked = ref(false)
const phone = ref('')
const identity = ref(null)
const nameKo = ref('')
const nameEn = ref('')
const actualName = ref('')
const actualPhone = ref('')
const actualNationality = ref(null)
const earlyMode = ref('NONE')
const earlyFee = ref(DEFAULT_EARLY_FEE)
const preauthAmount = ref(null)

const reservation = computed(() => stay.value?.reservation ?? null)
const room = computed(() => stay.value?.room ?? null)
const nameCheckNeeded = computed(() => reservation.value?.nameCheckNeeded === true)
const title = computed(() => (reservation.value ? `${reservation.value.guestName} 체크인` : '체크인'))
const subtitle = computed(() => (reservation.value ? staySubtitle(reservation.value) : ''))
const phoneChanged = computed(() => phone.value.trim() !== (reservation.value?.guestPhone ?? ''))
const roomNotReadyText = computed(() => {
  if (!room.value || room.value.ready) {
    return ''
  }
  if (room.value.previousGuestStaying) {
    return `${room.value.roomNo}호 이전 손님이 아직 퇴실하지 않았습니다. 다른 호실을 배정하거나 퇴실 후 다시 시도하십시오.`
  }
  return `${room.value.roomNo}호 청소가 끝나지 않아 체크인할 수 없습니다. 다른 호실을 배정하거나 청소 완료 후 다시 시도하십시오.`
})

// 비활성 사유: 버튼 왼쪽에 회색으로
const blockedReason = computed(() => {
  if (!stay.value) {
    return ''
  }
  if (reservation.value.status !== 'CONFIRMED') {
    return '체크인할 수 있는 예약이 아닙니다'
  }
  if (stay.value.nightAuditRunning) {
    return '일 마감 중입니다'
  }
  if (!stay.value.fullyAssigned) {
    return '숙박 기간 전체에 호실을 배정하십시오'
  }
  if (!room.value?.ready) {
    return room.value?.previousGuestStaying ? '이전 손님 퇴실 지연' : '청소가 끝나야 체크인할 수 있습니다'
  }
  if (!phone.value.trim()) {
    return '연락처를 입력하십시오'
  }
  if (phoneChanged.value && phone.value.includes('*')) {
    return '연락처를 바꾸려면 전체 번호를 입력하십시오'
  }
  if (!idChecked.value) {
    return '신분증 확인이 필요합니다'
  }
  if (nameCheckNeeded.value && !identity.value) {
    return '같은 사람인지 다른 사람인지 고르십시오'
  }
  if (identity.value === 'OTHER' && (!actualName.value.trim() || !actualPhone.value.trim())) {
    return '실제 투숙객 이름과 연락처를 입력하십시오'
  }
  if (stay.value.earlyCheckInNow && earlyMode.value === 'CHARGE' && !(earlyFee.value > 0)) {
    return '얼리 체크인 요금을 입력하십시오'
  }
  return ''
})

watch(visible, (open) => {
  if (open) {
    clear()
    stay.value = null
    load(true)
  }
})

async function load(resetInputs) {
  loading.value = true
  try {
    stay.value = await fetchStay(props.reservationId)
    if (resetInputs) {
      resetForm()
    }
  } catch (error) {
    handle(error)
  } finally {
    loading.value = false
  }
}

function resetForm() {
  idChecked.value = false
  phone.value = reservation.value.guestPhone ?? ''
  identity.value = null
  nameKo.value = reservation.value.guestNameKo ?? ''
  nameEn.value = reservation.value.guestNameEn ?? ''
  actualName.value = ''
  actualPhone.value = ''
  actualNationality.value = null
  earlyMode.value = 'NONE'
  earlyFee.value = DEFAULT_EARLY_FEE
  preauthAmount.value = null
}

// 이름 고침: 신분증 이름이 프로필과 다를 때만
function nameFix() {
  const ko = nameKo.value.trim()
  const en = nameEn.value.trim()
  const changed = ko !== (reservation.value.guestNameKo ?? '') || en !== (reservation.value.guestNameEn ?? '')
  return identity.value === 'SAME' && changed ? { nameKo: ko || null, nameEn: en || null } : null
}

async function save() {
  if (blockedReason.value || saving.value) {
    return
  }
  clear()
  saving.value = true
  const roomNo = room.value.roomNo
  try {
    const result = await checkIn(props.reservationId, {
      version: reservation.value.version,
      idChecked: idChecked.value,
      phone: phoneChanged.value ? phone.value.trim() : null,
      earlyFee: stay.value.earlyCheckInNow && earlyMode.value === 'CHARGE' ? earlyFee.value : null,
      preauthAmount: preauthAmount.value > 0 ? preauthAmount.value : null,
      identity: identity.value,
      nameFix: nameFix(),
      actualGuest:
        identity.value === 'OTHER'
          ? {
              name: actualName.value.trim(),
              phone: actualPhone.value.trim(),
              nationality: actualNationality.value,
            }
          : null,
    })
    notifySuccess(`${roomNo}호 체크인했습니다`)
    emit('checked-in', result)
    visible.value = false
  } catch (error) {
    handle(error)
    // 상태·버전·청소 상태가 그사이 바뀜: 입력값은 두고 다시 불러오기
    if (isStale(error)) {
      await load(false)
    }
  } finally {
    saving.value = false
  }
}

function onAssigned() {
  emit('changed')
  clear()
  load(false)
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
      <div class="checkin-header">
        <h2 class="checkin-title">{{ title }}</h2>
        <span v-if="nameCheckNeeded" class="checkin-name-check">
          이름 확인 필요 · 예약 이름 {{ reservation.bookedGuestName }}
        </span>
        <span class="checkin-subtitle">{{ subtitle }}</span>
      </div>
    </template>

    <div class="checkin-body">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <p v-if="loading && !stay" class="checkin-muted">예약 정보를 불러오고 있습니다</p>

      <template v-if="stay">
        <dl class="checkin-info">
          <dt>호실</dt>
          <dd class="checkin-room">
            <template v-if="room">
              <span class="checkin-room-no tabular-nums">{{ room.roomNo }}</span>
              <StatusBadge type="roomClean" :code="room.hkStatus" />
              <span class="checkin-muted">점검 {{ lastCleanedText(room) }}</span>
            </template>
            <span v-else class="checkin-muted">미배정</span>
            <Button
              :label="room ? '호실 변경' : '호실 배정'"
              text
              size="small"
              @click="assignVisible = true"
            />
          </dd>
          <dt>객실료 / 결제</dt>
          <dd>
            <template v-if="stay.folio">
              선결제 <MoneyText :value="stay.folio.prepaidAmount" />
              ({{ prepaidMethodLabel(stay.folio.prepaidMethod) }})
            </template>
            <span v-else class="checkin-muted">폴리오 없음</span>
          </dd>
        </dl>

        <Message v-if="roomNotReadyText" severity="warn">
          {{ roomNotReadyText }}
          <span v-if="room.housekeeping" class="checkin-help">{{ housekeepingText(room.housekeeping) }}</span>
        </Message>

        <FormField label="연락처" for-id="checkin-phone" required :error="fieldErrors.phone">
          <InputText id="checkin-phone" v-model="phone" :invalid="!!fieldErrors.phone" fluid />
        </FormField>

        <FormField label="신분증 확인" required :error="fieldErrors.idChecked">
          <label class="checkin-option">
            <Checkbox v-model="idChecked" binary input-id="checkin-id-checked" />
            <span>신분증을 확인했습니다 (번호는 저장하지 않음)</span>
          </label>
        </FormField>

        <FormField v-if="nameCheckNeeded" label="신분증의 사람" required :error="fieldErrors.identity">
          <div class="checkin-options">
            <label class="checkin-option">
              <RadioButton v-model="identity" name="checkin-identity" value="SAME" />
              <span>같은 사람</span>
            </label>
            <label class="checkin-option">
              <RadioButton v-model="identity" name="checkin-identity" value="OTHER" />
              <span>다른 사람</span>
            </label>
          </div>
        </FormField>

        <template v-if="identity === 'SAME'">
          <FormField
            label="한글 이름 (신분증과 다르면 고침)"
            for-id="checkin-name-ko"
            :error="fieldErrors.nameFix"
          >
            <InputText id="checkin-name-ko" v-model="nameKo" maxlength="50" fluid />
          </FormField>
          <FormField label="영문 이름" for-id="checkin-name-en">
            <InputText id="checkin-name-en" v-model="nameEn" maxlength="100" fluid />
          </FormField>
        </template>

        <template v-if="identity === 'OTHER'">
          <FormField
            label="실제 투숙객 이름"
            for-id="checkin-actual-name"
            required
            :error="fieldErrors['actualGuest.name']"
          >
            <InputText id="checkin-actual-name" v-model="actualName" maxlength="100" fluid />
          </FormField>
          <FormField
            label="실제 투숙객 연락처"
            for-id="checkin-actual-phone"
            required
            :error="fieldErrors['actualGuest.phone']"
          >
            <InputText id="checkin-actual-phone" v-model="actualPhone" fluid />
          </FormField>
          <FormField label="국적" for-id="checkin-actual-nationality">
            <Select
              v-model="actualNationality"
              input-id="checkin-actual-nationality"
              :options="COUNTRY_OPTIONS"
              option-label="label"
              option-value="code"
              filter
              show-clear
              fluid
            />
          </FormField>
        </template>

        <FormField v-if="stay.earlyCheckInNow" label="얼리 체크인" :error="fieldErrors.earlyFee">
          <div class="checkin-options">
            <label class="checkin-option">
              <RadioButton v-model="earlyMode" name="checkin-early" value="NONE" />
              <span>요금 받지 않음</span>
            </label>
            <label class="checkin-option">
              <RadioButton v-model="earlyMode" name="checkin-early" value="CHARGE" />
              <span>요금 전기</span>
            </label>
          </div>
          <InputNumber
            v-if="earlyMode === 'CHARGE'"
            v-model="earlyFee"
            input-id="checkin-early-fee"
            locale="ko-KR"
            suffix=" 원"
            :min="0"
            :invalid="!!fieldErrors.earlyFee"
            fluid
          />
        </FormField>

        <FormField
          label="카드 가승인 (부대 비용)"
          for-id="checkin-preauth"
          help="단말기에서 받은 금액"
          :error="fieldErrors.preauthAmount"
        >
          <InputNumber
            v-model="preauthAmount"
            input-id="checkin-preauth"
            locale="ko-KR"
            suffix=" 원"
            :min="0"
            :invalid="!!fieldErrors.preauthAmount"
            fluid
          />
        </FormField>
      </template>
    </div>

    <template #footer>
      <span v-if="blockedReason" class="checkin-blocked">{{ blockedReason }}</span>
      <Button type="button" label="취소" text :disabled="saving" @click="visible = false" />
      <Button
        type="button"
        label="체크인"
        :loading="saving"
        :disabled="!!blockedReason || !stay"
        @click="save"
      />
    </template>

    <RoomAssignDialog
      v-model:visible="assignVisible"
      :reservation-id="reservationId"
      @assigned="onAssigned"
    />
  </Dialog>
</template>

<style scoped>
.checkin-header {
  display: flex;
  flex-wrap: wrap;
  align-items: baseline;
  gap: 4px 8px;
}

.checkin-title {
  margin: 0;
  font-size: 16px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.checkin-name-check {
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-warn);
}

.checkin-subtitle {
  width: 100%;
  font-size: 14px;
  color: var(--p-pms-muted);
}

.checkin-body {
  display: flex;
  flex-direction: column;
  gap: 16px;
}

.checkin-info {
  display: grid;
  grid-template-columns: 96px 1fr;
  gap: 8px;
  margin: 0;
}

.checkin-info dt {
  color: var(--p-pms-muted);
}

.checkin-info dd {
  margin: 0;
}

.checkin-room {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px;
}

.checkin-room-no {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.checkin-options {
  display: flex;
  gap: 16px;
}

.checkin-option {
  display: flex;
  align-items: center;
  gap: 6px;
}

.checkin-help {
  display: block;
  margin-top: 4px;
  font-size: 13px;
}

.checkin-muted {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.checkin-blocked {
  margin-right: auto;
  font-size: 12px;
  color: var(--p-pms-muted);
}
</style>
