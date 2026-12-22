<!-- ROM-P03 호실 등록·수정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Checkbox from 'primevue/checkbox'
import InputNumber from 'primevue/inputnumber'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Select from 'primevue/select'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { formatShortDate } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { createRoom, updateRoom } from '@/api/rooms'
import { ROOM_FEATURES, hasFeatureConflict } from './roomFeatures'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  room: { type: Object, default: null },
  roomTypes: { type: Array, required: true },
})

const emit = defineEmits(['saved', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()

const form = ref(emptyForm())
const saving = ref(false)
const soldOutDates = ref([])

const isEdit = computed(() => props.room !== null)
const typeLockReason = computed(() => {
  if (!props.room) {
    return ''
  }
  if (props.room.hasFutureAssignment) {
    return '배정된 예약이 있어 타입을 바꿀 수 없습니다'
  }
  if (props.room.hasFutureOutOfOrder) {
    return '고장 기간이 잡혀 있어 타입을 바꿀 수 없습니다'
  }
  return ''
})
// 사용 켜기는 언제나 되고, 끄기만 앞으로 배정·고장이 있으면 막힌다
const activeLocked = computed(
  () => !!props.room?.active && (props.room.hasFutureAssignment || props.room.hasFutureOutOfOrder),
)

function emptyForm() {
  return { roomNo: '', floor: null, roomTypeId: null, features: [], memo: '', active: true }
}

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  soldOutDates.value = []
  fillForm()
})

watch(
  () => props.room,
  (room, before) => {
    if (visible.value && room && room.version !== before?.version) {
      fillForm()
    }
  },
)

function fillForm() {
  const room = props.room
  form.value = room
    ? {
        roomNo: room.roomNo,
        floor: room.floor,
        roomTypeId: room.roomTypeId,
        features: [...room.features],
        memo: room.memo ?? '',
        active: room.active,
      }
    : emptyForm()
}

function validate() {
  const errors = {}
  if (!form.value.roomNo.trim()) {
    errors.roomNo = '호실 번호를 입력하십시오'
  }
  if (form.value.floor === null) {
    errors.floor = '층을 입력하십시오'
  } else if (form.value.floor < 1) {
    errors.floor = '층은 1 이상이어야 합니다'
  }
  if (form.value.roomTypeId === null) {
    errors.roomTypeId = '객실 타입을 고르십시오'
  }
  if (hasFeatureConflict(form.value.features)) {
    errors.features = '함께 고를 수 없는 특징입니다'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function save() {
  clear()
  soldOutDates.value = []
  if (saving.value || !validate()) {
    return
  }
  const body = {
    roomNo: form.value.roomNo.trim(),
    floor: form.value.floor,
    roomTypeId: form.value.roomTypeId,
    features: form.value.features,
    memo: form.value.memo.trim() || null,
    active: form.value.active,
  }
  saving.value = true
  try {
    const saved = isEdit.value
      ? await updateRoom(props.room.id, { ...body, version: props.room.version })
      : await createRoom(body)
    notifySuccess(`${saved.roomNo}호를 저장했습니다`)
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    soldOutDates.value = error.response?.data?.data?.dates ?? []
    if (error.response?.status === 409) {
      emit('stale')
    }
  } finally {
    saving.value = false
  }
}
</script>

<template>
  <FormDialog
    v-model:visible="visible"
    :title="isEdit ? '호실 수정' : '호실 등록'"
    :subtitle="isEdit ? room.roomNo : ''"
    :saving="saving"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">
      {{ banner.text }}
      <span v-if="soldOutDates.length > 0" class="room-form-dates">
        (막힌 날짜: {{ soldOutDates.map(formatShortDate).join(', ') }})
      </span>
    </Message>

    <div class="room-form-row">
      <FormField label="호실 번호" for-id="room-no" required :error="fieldErrors.roomNo">
        <InputText
          id="room-no"
          v-model="form.roomNo"
          maxlength="10"
          :invalid="!!fieldErrors.roomNo"
          fluid
        />
      </FormField>
      <FormField label="층" for-id="room-floor" required :error="fieldErrors.floor">
        <InputNumber
          v-model="form.floor"
          input-id="room-floor"
          :use-grouping="false"
          :min="1"
          :invalid="!!fieldErrors.floor"
          fluid
        />
      </FormField>
    </div>

    <FormField label="객실 타입" for-id="room-type" required :error="fieldErrors.roomTypeId">
      <span v-tooltip.top="typeLockReason">
        <Select
          v-model="form.roomTypeId"
          input-id="room-type"
          :options="roomTypes"
          option-label="code"
          option-value="id"
          placeholder="객실 타입 선택"
          :disabled="!!typeLockReason"
          :invalid="!!fieldErrors.roomTypeId"
          fluid
        />
      </span>
    </FormField>

    <FormField label="특징 태그" :error="fieldErrors.features">
      <div class="room-form-features">
        <label v-for="feature in ROOM_FEATURES" :key="feature.code" class="room-form-check">
          <Checkbox v-model="form.features" :value="feature.code" />
          <span>{{ feature.label }}</span>
        </label>
      </div>
    </FormField>

    <FormField label="메모" for-id="room-memo" :error="fieldErrors.memo">
      <Textarea id="room-memo" v-model="form.memo" rows="3" auto-resize fluid />
    </FormField>

    <FormField
      label="사용"
      :help="
        activeLocked
          ? '배정된 예약이나 고장 기간이 있어 사용을 끌 수 없습니다. 오래 못 쓰는 방은 고장으로 처리하십시오.'
          : '끄면 판매·배정 대상에서 빠집니다'
      "
      :error="fieldErrors.active"
    >
      <label class="room-form-check">
        <Checkbox v-model="form.active" binary :disabled="activeLocked" />
        <span>사용</span>
      </label>
    </FormField>
  </FormDialog>
</template>

<style scoped>
.room-form-row {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 16px;
}

.room-form-features {
  display: grid;
  grid-template-columns: repeat(2, 1fr);
  gap: 8px 16px;
}

.room-form-check {
  display: flex;
  align-items: center;
  gap: 8px;
  font-size: 14px;
  color: var(--p-pms-text);
}

.room-form-dates {
  margin-left: 4px;
}
</style>
