<!-- SET-01 설정 — 호텔 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import Button from 'primevue/button'
import InputMask from 'primevue/inputmask'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { notifySuccess } from '@/common/notify'
import { fetchHotelSetting, updateHotelSetting } from '@/api/settings'
import { useHotelStore } from '@/stores/hotel'

const CHECK_OUT_RULE = '체크아웃 시각은 체크인 시각보다 빨라야 합니다'
const TIME_PATTERN = /^([01]\d|2[0-3]):[0-5]\d$/
const TIME_FIELDS = [
  ['checkInTime', '체크인 시각'],
  ['checkOutTime', '체크아웃 시각'],
  ['nightAuditTime', '일 마감 시각'],
]

const hotel = useHotelStore()
const { confirmAction } = useConfirmAction()
const { fieldErrors, banner, handle, clear } = useApiError()

const saved = ref(null)
const form = ref(null)
const saving = ref(false)

const changed = computed(
  () =>
    !!saved.value &&
    ['name', 'checkInTime', 'checkOutTime', 'nightAuditTime'].some(
      (key) => form.value[key] !== saved.value[key],
    ),
)
const checkOutError = computed(
  () => fieldErrors.value.checkOutTime || fieldErrors.value.checkOutBeforeCheckIn,
)

function apply(setting) {
  saved.value = setting
  form.value = { ...setting }
  hotel.set(setting)
}

async function load() {
  apply(await fetchHotelSetting())
}

function revert() {
  clear()
  form.value = { ...saved.value }
}

function validate() {
  const errors = {}
  if (!form.value.name?.trim()) {
    errors.name = '호텔 이름을 입력하십시오'
  }
  for (const [key, label] of TIME_FIELDS) {
    if (!form.value[key]) {
      errors[key] = `${label}을 입력하십시오`
    } else if (!TIME_PATTERN.test(form.value[key])) {
      errors[key] = `${label}을 00:00 ~ 23:59로 입력하십시오`
    }
  }
  if (
    !errors.checkInTime &&
    !errors.checkOutTime &&
    form.value.checkOutTime >= form.value.checkInTime
  ) {
    errors.checkOutTime = CHECK_OUT_RULE
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

async function save() {
  clear()
  if (saving.value || !validate()) {
    return
  }
  saving.value = true
  try {
    apply(
      await updateHotelSetting({
        name: form.value.name.trim(),
        checkInTime: form.value.checkInTime,
        checkOutTime: form.value.checkOutTime,
        nightAuditTime: form.value.nightAuditTime,
        version: saved.value.version,
      }),
    )
    notifySuccess('설정을 저장했습니다')
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
      await load()
    }
  } finally {
    saving.value = false
  }
}

function warnUnload(event) {
  if (changed.value) {
    event.preventDefault()
  }
}

onBeforeRouteLeave(() => {
  if (!changed.value || saving.value) {
    return true
  }
  return confirmAction({
    header: '이동 확인',
    message: '저장하지 않은 변경 내용이 사라집니다. 나가시겠습니까?',
    acceptLabel: '나가기',
  })
})

onMounted(() => {
  window.addEventListener('beforeunload', warnUnload)
  load()
})
onBeforeUnmount(() => window.removeEventListener('beforeunload', warnUnload))
</script>

<template>
  <form v-if="form" class="hotel-form" novalidate @submit.prevent="save">
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <section class="hotel-section">
      <h2 class="hotel-section-title">기본 정보</h2>
      <FormField label="호텔 이름" for-id="hotel-name" required :error="fieldErrors.name">
        <InputText
          id="hotel-name"
          v-model="form.name"
          maxlength="100"
          :invalid="!!fieldErrors.name"
        />
      </FormField>
    </section>

    <section class="hotel-section">
      <h2 class="hotel-section-title">운영</h2>
      <div class="hotel-row">
        <FormField
          label="체크인 시각"
          for-id="hotel-check-in"
          required
          :error="fieldErrors.checkInTime"
        >
          <InputMask
            id="hotel-check-in"
            v-model="form.checkInTime"
            mask="99:99"
            placeholder="00:00"
            :auto-clear="false"
            class="hotel-time"
            :invalid="!!fieldErrors.checkInTime"
          />
        </FormField>
        <FormField label="체크아웃 시각" for-id="hotel-check-out" required :error="checkOutError">
          <InputMask
            id="hotel-check-out"
            v-model="form.checkOutTime"
            mask="99:99"
            placeholder="00:00"
            :auto-clear="false"
            class="hotel-time"
            :invalid="!!checkOutError"
          />
        </FormField>
      </div>
      <FormField
        label="일 마감 시각"
        for-id="hotel-night-audit"
        required
        help="이 시각이 지나도 마감하지 않으면 프론트에 알립니다. 마감은 일 마감 화면에서 직접 실행합니다"
        :error="fieldErrors.nightAuditTime"
      >
        <InputMask
          id="hotel-night-audit"
          v-model="form.nightAuditTime"
          mask="99:99"
          placeholder="00:00"
          :auto-clear="false"
          class="hotel-time"
          :invalid="!!fieldErrors.nightAuditTime"
        />
      </FormField>
    </section>

    <div class="hotel-actions">
      <Button
        type="button"
        label="되돌리기"
        severity="secondary"
        :disabled="!changed || saving"
        @click="revert"
      />
      <Button type="submit" label="저장" :loading="saving" :disabled="!changed" />
    </div>
  </form>
</template>

<style scoped>
.hotel-form {
  display: flex;
  flex-direction: column;
  gap: 22px;
  max-width: 560px;
}

.hotel-section {
  display: flex;
  flex-direction: column;
  gap: 14px;
}

.hotel-section-title {
  margin: 0;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.hotel-row {
  display: flex;
  gap: 24px;
}

.hotel-time {
  width: 110px;
}

.hotel-actions {
  display: flex;
  justify-content: flex-end;
  gap: 8px;
  padding-top: 14px;
  border-top: 1px solid var(--p-pms-line-row);
}

.hotel-actions :deep(.p-button) {
  min-width: 76px;
}
</style>
