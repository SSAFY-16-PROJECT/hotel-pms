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
import MaskedText from '@/common/components/MaskedText.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { EMPTY, formatCount } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { fetchGuest, updateGuest } from '@/api/guests'
import { COUNTRY_OPTIONS } from './countries'
import { useContactReveal } from './useContactReveal'

const TEXT_FIELDS = ['nameKo', 'nameEn', 'nationality', 'preferenceMemo']

const route = useRoute()
const router = useRouter()
const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()
const contactReveal = useContactReveal()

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
  [`방문 ${formatCount(guest.value.visitCount, '회')}`, guest.value.nationality]
    .filter(Boolean)
    .join(' · '),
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

function startEdit(field) {
  form.value[field === 'phone' ? 'editPhone' : 'editEmail'] = true
  form.value[field] = contactReveal.contact.value?.[field] ?? ''
}

function cancelEdit(field) {
  form.value[field === 'phone' ? 'editPhone' : 'editEmail'] = false
  form.value[field] = ''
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
    contactReveal.reset()
    notifySuccess('게스트 정보를 저장했습니다')
  } catch (error) {
    handle(error)
    if (error.response?.status === 409) {
      await load()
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
    <PageHeader :title="guest.nameKo || guest.nameEn" :description="summary">
      <template #actions>
        <Button label="저장" :loading="saving" :disabled="!changed" @click="save" />
      </template>
    </PageHeader>

    <form class="guest-form" novalidate @submit.prevent="save">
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

        <FormField label="연락처" for-id="guest-phone" required :error="fieldErrors.phone">
          <div v-if="form.editPhone" class="guest-edit">
            <InputText
              id="guest-phone"
              v-model="form.phone"
              maxlength="30"
              placeholder="010-1234-5678"
              :invalid="!!fieldErrors.phone"
            />
            <Button label="취소" text size="small" @click="cancelEdit('phone')" />
          </div>
          <div v-else class="guest-edit">
            <MaskedText
              :masked="guest.phone"
              :full="contactReveal.contact.value?.phone ?? null"
              :loading="contactReveal.loading.value"
              @reveal="contactReveal.reveal(guestId)"
            />
            <Button label="변경" text size="small" @click="startEdit('phone')" />
          </div>
        </FormField>

        <FormField
          label="이메일"
          for-id="guest-email"
          :help="form.editEmail ? '비워 두고 저장하면 이메일을 지웁니다' : ''"
          :error="fieldErrors.email"
        >
          <div v-if="form.editEmail" class="guest-edit">
            <InputText
              id="guest-email"
              v-model="form.email"
              type="email"
              maxlength="100"
              :invalid="!!fieldErrors.email"
            />
            <Button label="취소" text size="small" @click="cancelEdit('email')" />
          </div>
          <div v-else class="guest-edit">
            <MaskedText
              :masked="guest.email"
              :full="
                contactReveal.contact.value ? contactReveal.contact.value.email || EMPTY : null
              "
              :revealable="false"
            />
            <Button
              :label="guest.email ? '변경' : '추가'"
              text
              size="small"
              @click="startEdit('email')"
            />
          </div>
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
      <h2 class="guest-history-title">
        예약 이력 <span class="guest-sub tabular-nums">{{ guest.reservations.length }}</span>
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
        <Column field="reservationNo" header="예약번호" />
        <Column header="기간">
          <template #body="{ data }">
            <DateRangeText :from="data.checkInDate" :to="data.checkOutDate" />
          </template>
        </Column>
        <Column header="타입·호실">
          <template #body="{ data }">
            {{ [data.roomTypeCode, data.roomNo].filter(Boolean).join(' ') || EMPTY }}
          </template>
        </Column>
        <Column header="상태">
          <template #body="{ data }">
            <StatusBadge type="reservation" :code="data.status" />
          </template>
        </Column>
        <Column header="총액" class="guest-number">
          <template #body="{ data }"><MoneyText :value="data.totalAmount" /></template>
        </Column>
      </DataTable>
    </section>
  </template>
</template>

<style scoped>
.guest-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 8px;
  font-size: 13px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.guest-form {
  display: flex;
  flex-direction: column;
  gap: 16px;
  max-width: 720px;
}

.guest-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 16px 24px;
}

.guest-edit {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 36px;
}

.guest-edit :deep(input) {
  flex: 1;
}

.guest-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.guest-history {
  margin-top: 32px;
}

.guest-history-title {
  margin: 0 0 8px;
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.guest-table :deep(tbody tr) {
  cursor: pointer;
}

.guest-table :deep(.guest-number) {
  text-align: right;
}
</style>
