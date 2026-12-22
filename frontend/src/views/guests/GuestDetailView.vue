<!-- GST-02 게스트 상세 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref } from 'vue'
import { onBeforeRouteLeave, useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Column from 'primevue/column'
import DataTable from 'primevue/datatable'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import Select from 'primevue/select'
import Textarea from 'primevue/textarea'
import DateRangeText from '@/common/components/DateRangeText.vue'
import EmptyState from '@/common/components/EmptyState.vue'
import FormField from '@/common/components/FormField.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { EMPTY } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { fetchGuest, updateGuest } from '@/api/guests'
import { COUNTRY_OPTIONS } from './countries'
import GuestContactInput from './GuestContactInput.vue'
import { formatCount } from './guestFormat'
import { useContactReveal } from './useContactReveal'

const TEXT_FIELDS = ['nameKo', 'nameEn', 'nationality', 'preferenceMemo']

const route = useRoute()
const router = useRouter()
const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()
const { contact, loading: revealing, reveal, reset: resetContact } = useContactReveal()

const guestId = Number(route.params.id)
const guest = ref(null)
const form = ref(null)
const missing = ref(false)
const saving = ref(false)

const changed = computed(
  () =>
    !!guest.value &&
    (form.value.editPhone ||
      form.value.editEmail ||
      TEXT_FIELDS.some((key) => (form.value[key] ?? '') !== (guest.value[key] ?? ''))),
)
const summary = computed(() =>
  [
    { label: '방문', value: formatCount(guest.value.visitCount, '회') },
    { label: '국적', value: guest.value.nationality },
  ].filter((item) => item.value),
)

function toForm(detail) {
  return {
    nameKo: detail.nameKo ?? '',
    nameEn: detail.nameEn ?? '',
    nationality: detail.nationality,
    preferenceMemo: detail.preferenceMemo ?? '',
    editPhone: false,
    phone: '',
    editEmail: false,
    email: '',
  }
}

async function load() {
  try {
    guest.value = await fetchGuest(guestId)
  } catch (error) {
    if (error.response?.status === 404) {
      missing.value = true
      return
    }
    throw error
  }
}

async function loadAndReset() {
  await load()
  if (guest.value) {
    form.value = toForm(guest.value)
  }
}

function validate() {
  const errors = {}
  if (!form.value.nameKo.trim() && !form.value.nameEn.trim()) {
    errors.name = '한글 이름과 영문 이름 중 하나 이상 입력하십시오'
  }
  if (form.value.editPhone && !form.value.phone.trim()) {
    errors.phone = '연락처를 입력하십시오'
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
    guest.value = await updateGuest(guestId, {
      nameKo: form.value.nameKo,
      nameEn: form.value.nameEn,
      nationality: form.value.nationality,
      phone: form.value.editPhone ? form.value.phone : null,
      email: form.value.editEmail ? form.value.email : null,
      preferenceMemo: form.value.preferenceMemo,
      version: guest.value.version,
    })
    form.value = toForm(guest.value)
    resetContact()
    notifySuccess('게스트 정보를 저장했습니다')
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
      const version = guest.value.version
      await load()
      if (guest.value.version !== version) {
        form.value = toForm(guest.value)
        resetContact()
      }
    }
  } finally {
    saving.value = false
  }
}

function openReservation(reservation) {
  router.push(`/reservations/${reservation.reservationId}`)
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
  loadAndReset()
})
onBeforeUnmount(() => window.removeEventListener('beforeunload', warnUnload))
</script>

<template>
  <RouterLink to="/guests" class="guest-back"><i class="pi pi-angle-left" /> 게스트</RouterLink>

  <EmptyState v-if="missing" text="게스트를 찾을 수 없습니다">
    <Button label="게스트 목록" severity="secondary" size="small" @click="router.push('/guests')" />
  </EmptyState>

  <template v-else-if="guest && form">
    <header class="guest-header">
      <h1 class="guest-title">{{ guest.nameKo || guest.nameEn }}</h1>
      <div v-for="item in summary" :key="item.label" class="guest-summary">
        <span class="summary-label">{{ item.label }}</span>
        <span class="summary-value tabular-nums">{{ item.value }}</span>
      </div>
      <Button label="저장" class="guest-save" :loading="saving" :disabled="!changed" @click="save" />
    </header>

    <div class="guest-body">
    <form class="guest-form" novalidate @submit.prevent="save">
      <h2 class="guest-section-title">게스트 정보</h2>
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

      <div class="guest-grid">
        <FormField
          label="한글 이름"
          for-id="guest-name-ko"
          :error="fieldErrors.nameKo || fieldErrors.name"
        >
          <InputText
            id="guest-name-ko"
            v-model="form.nameKo"
            maxlength="50"
            :invalid="!!(fieldErrors.nameKo || fieldErrors.name)"
          />
        </FormField>
        <FormField
          label="영문 이름"
          for-id="guest-name-en"
          help="저장할 때 대문자로 바꿉니다"
          :error="fieldErrors.nameEn"
        >
          <InputText
            id="guest-name-en"
            v-model="form.nameEn"
            maxlength="100"
            :invalid="!!fieldErrors.nameEn"
          />
        </FormField>

        <FormField label="국적" for-id="guest-nationality" :error="fieldErrors.nationality">
          <Select
            v-model="form.nationality"
            input-id="guest-nationality"
            :options="COUNTRY_OPTIONS"
            option-label="label"
            option-value="code"
            filter
            show-clear
            placeholder="선택"
            :invalid="!!fieldErrors.nationality"
          />
        </FormField>
        <div />

        <FormField label="연락처" for-id="guest-phone" required class="guest-wide" :error="fieldErrors.phone">
          <GuestContactInput
            v-model="form.phone"
            v-model:editing="form.editPhone"
            input-id="guest-phone"
            :masked="guest.phone"
            :full="contact?.phone ?? null"
            :loading="revealing"
            :maxlength="30"
            placeholder="010-1234-5678"
            :invalid="!!fieldErrors.phone"
            @reveal="reveal(guestId)"
          />
        </FormField>

        <FormField
          label="이메일"
          for-id="guest-email"
          class="guest-wide"
          :help="form.editEmail ? '비워 두고 저장하면 이메일을 지웁니다' : ''"
          :error="fieldErrors.email"
        >
          <GuestContactInput
            v-model="form.email"
            v-model:editing="form.editEmail"
            input-id="guest-email"
            type="email"
            :masked="guest.email"
            :full="contact?.email ?? null"
            :revealable="false"
            :maxlength="100"
            :invalid="!!fieldErrors.email"
          />
          <small v-if="guest.otaTempEmail && !form.editEmail" class="guest-sub">
            OTA 임시 이메일
          </small>
        </FormField>
      </div>

      <FormField
        label="선호 메모"
        for-id="guest-memo"
        help="객실 배정 제안에 참고합니다"
        :error="fieldErrors.preferenceMemo"
      >
        <Textarea id="guest-memo" v-model="form.preferenceMemo" rows="3" auto-resize />
      </FormField>
    </form>

    <section class="guest-history">
      <h2 class="guest-section-title">
        예약 이력 <span class="guest-section-count tabular-nums">{{ guest.reservations.length }}</span>
      </h2>
      <DataTable
        :value="guest.reservations"
        data-key="reservationId"
        size="small"
        row-hover
        class="guest-table"
        @row-click="openReservation($event.data)"
      >
        <template #empty><EmptyState text="예약 이력이 없습니다" /></template>
        <Column field="reservationNo" header="예약번호" class="col-no" />
        <Column header="기간">
          <template #body="{ data }">
            <DateRangeText :from="data.checkInDate" :to="data.checkOutDate" />
          </template>
        </Column>
        <Column header="타입·호실" class="col-room">
          <template #body="{ data }">
            {{ [data.roomTypeCode, data.roomNo].filter(Boolean).join(' ') || EMPTY }}
          </template>
        </Column>
        <Column header="상태" class="col-status">
          <template #body="{ data }">
            <StatusBadge type="reservation" :code="data.status" />
          </template>
        </Column>
        <Column header="총액" class="col-amount">
          <template #body="{ data }"><MoneyText :value="data.totalAmount" /></template>
        </Column>
      </DataTable>
    </section>
    </div>
  </template>
</template>

<style scoped>
.guest-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.guest-header {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 4px 28px;
  min-height: 36px;
  margin-bottom: 14px;
}

.guest-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-summary {
  display: flex;
  align-items: baseline;
  gap: 5px;
}

.summary-label {
  font-size: 13px;
  color: var(--p-pms-muted);
}

.summary-value {
  font-size: 18px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-save {
  min-width: 76px;
  margin-left: auto;
}

.guest-body {
  display: flex;
  align-items: flex-start;
  gap: 28px;
  margin-top: 20px;
}

.guest-form {
  display: flex;
  flex: 0 1 440px;
  min-width: 0;
  flex-direction: column;
  gap: 14px;
}

.guest-grid {
  display: grid;
  grid-template-columns: minmax(0, 1fr) minmax(0, 1fr);
  gap: 14px 12px;
}

.guest-wide {
  grid-column: 1 / -1;
}

.guest-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.guest-history {
  flex: 1;
  min-width: 580px;
}

.guest-section-title {
  margin: 0;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-section-count {
  margin-left: 2px;
  font-size: 13px;
  font-weight: 500;
  color: var(--p-pms-muted);
}

.guest-table :deep(table) {
  table-layout: fixed;
}

.guest-table :deep(tbody tr) {
  height: 44px;
  cursor: pointer;
}

.guest-table :deep(th),
.guest-table :deep(td) {
  overflow: hidden;
  text-overflow: ellipsis;
  white-space: nowrap;
}

.guest-table :deep(.col-no) {
  width: 126px;
}

.guest-table :deep(td.col-no),
.guest-table :deep(td.col-amount) {
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-table :deep(.col-room) {
  width: 84px;
}

.guest-table :deep(.col-status) {
  width: 72px;
}

.guest-table :deep(.col-amount) {
  width: 96px;
  text-align: right;
}
</style>
