<!-- RSV-02 새 예약 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { onBeforeRouteLeave } from 'vue-router'
import Button from 'primevue/button'
import DatePicker from 'primevue/datepicker'
import Dialog from 'primevue/dialog'
import InputNumber from 'primevue/inputnumber'
import Message from 'primevue/message'
import Select from 'primevue/select'
import Textarea from 'primevue/textarea'
import FormField from '@/common/components/FormField.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { countNights, formatDateRange } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { fetchAvailability } from '@/api/inventory'
import { createReservation } from '@/api/reservations'
import { useHotelStore } from '@/stores/hotel'
import AvailabilityResults from './AvailabilityResults.vue'
import ReservationGuestForm from './ReservationGuestForm.vue'
import ReservationSummary from './ReservationSummary.vue'
import {
  BOOKING_ROUTES,
  ETA_OPTIONS,
  NONE,
  newKey,
  resultKey,
  toDate,
  toIso,
} from './reservationForm'

const hotel = useHotelStore()
const { confirmAction } = useConfirmAction()
const { fieldErrors, banner, handle, clear } = useApiError()

const range = ref(null)
const adults = ref(2)
const children = ref(0)
const condition = ref(null)
const results = ref([])
const searching = ref(false)
const stale = ref(false)
const selectedKey = ref(null)
const guest = ref(emptyGuest())
const pickedGuest = ref(null)
const eta = ref(NONE)
const bookingRoute = ref(NONE)
const specialRequest = ref('')
const paymentMethod = ref('CARD')
const paymentConfirmed = ref(false)
const idempotencyKey = ref(newKey())
const saving = ref(false)
const soldOutOpen = ref(false)
const created = ref(null)

const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)
const minDate = computed(() => (businessDate.value ? toDate(businessDate.value) : null))
const checkInDate = computed(() => (range.value?.[0] ? toIso(range.value[0]) : null))
const checkOutDate = computed(() => (range.value?.[1] ? toIso(range.value[1]) : null))
const nights = computed(() =>
  checkInDate.value && checkOutDate.value ? countNights(checkInDate.value, checkOutDate.value) : 0,
)
const canSearch = computed(() => nights.value > 0 && adults.value >= 1 && children.value >= 0)
const selected = computed(
  () => results.value.find((result) => resultKey(result) === selectedKey.value) ?? null,
)
const guestName = computed(() => {
  if (pickedGuest.value) {
    return pickedGuest.value.guestName
  }
  return guest.value.nameKo?.trim() || guest.value.nameEn?.trim() || ''
})
const blockedReason = computed(() => {
  if (!selected.value) {
    return '상품을 고르십시오'
  }
  if (!pickedGuest.value && !guestName.value) {
    return '이름을 입력하십시오'
  }
  if (!pickedGuest.value && !guest.value.phone?.trim()) {
    return '연락처를 입력하십시오'
  }
  if (!paymentConfirmed.value) {
    return '결제 받음을 확인하십시오'
  }
  return ''
})
const dirty = computed(
  () =>
    !!range.value ||
    !!pickedGuest.value ||
    !!guest.value.nameKo ||
    !!guest.value.nameEn ||
    !!guest.value.phone ||
    !!guest.value.email ||
    !!specialRequest.value,
)

watch([checkInDate, checkOutDate, adults, children], () => {
  if (results.value.length || condition.value) {
    results.value = []
    selectedKey.value = null
    condition.value = null
    stale.value = true
  }
})

watch(
  () => selected.value?.totalAmount,
  () => {
    paymentConfirmed.value = false
  },
)

function emptyGuest() {
  return { guestId: null, nameKo: '', nameEn: '', nationality: 'KR', phone: '', email: '' }
}

async function search() {
  if (!canSearch.value) {
    return
  }
  clear()
  searching.value = true
  const query = {
    checkInDate: checkInDate.value,
    checkOutDate: checkOutDate.value,
    adults: adults.value,
    children: children.value,
  }
  try {
    const response = await fetchAvailability(query)
    results.value = response.results
    condition.value = query
    stale.value = false
    if (
      !results.value.some((result) => resultKey(result) === selectedKey.value && result.bookable)
    ) {
      selectedKey.value = null
    }
  } catch (error) {
    handle(error)
  } finally {
    searching.value = false
  }
}

function requestBody() {
  const picked = pickedGuest.value
  return {
    roomTypeId: selected.value.roomTypeId,
    ratePlanId: selected.value.ratePlanId,
    checkInDate: condition.value.checkInDate,
    checkOutDate: condition.value.checkOutDate,
    adults: condition.value.adults,
    children: condition.value.children,
    guest: picked
      ? { guestId: picked.guestId }
      : {
          nameKo: guest.value.nameKo || null,
          nameEn: guest.value.nameEn || null,
          nationality: guest.value.nationality,
          phone: guest.value.phone,
          email: guest.value.email || null,
        },
    eta: eta.value === NONE ? null : eta.value,
    bookingRoute: bookingRoute.value === NONE ? null : bookingRoute.value,
    specialRequest: specialRequest.value || null,
    paymentMethod: paymentMethod.value,
    paymentConfirmed: paymentConfirmed.value,
    expectedTotalAmount: selected.value.totalAmount,
  }
}

async function submit() {
  if (blockedReason.value) {
    return
  }
  clear()
  saving.value = true
  try {
    const result = await createReservation(idempotencyKey.value, requestBody())
    notifySuccess(`예약을 만들었습니다 (${result.reservationNo})`)
    created.value = { ...result, guestName: guestName.value }
    reset()
  } catch (error) {
    await onSubmitError(error)
  } finally {
    saving.value = false
  }
}

async function onSubmitError(error) {
  const code = error.response?.data?.code
  if (code === 'S003') {
    soldOutOpen.value = true
    return
  }
  handle(error)
  if (code === 'S019') {
    const kept = banner.value
    await search()
    banner.value = kept
  }
}

function closeSoldOut() {
  soldOutOpen.value = false
  selectedKey.value = null
  search()
}

function reset() {
  range.value = null
  adults.value = 2
  children.value = 0
  results.value = []
  condition.value = null
  stale.value = false
  selectedKey.value = null
  guest.value = emptyGuest()
  pickedGuest.value = null
  eta.value = NONE
  bookingRoute.value = NONE
  specialRequest.value = ''
  paymentMethod.value = 'CARD'
  paymentConfirmed.value = false
  idempotencyKey.value = newKey()
}

function warnUnload(event) {
  if (dirty.value) {
    event.preventDefault()
  }
}

onMounted(() => window.addEventListener('beforeunload', warnUnload))
onBeforeUnmount(() => window.removeEventListener('beforeunload', warnUnload))

onBeforeRouteLeave(() => {
  if (!dirty.value || saving.value) {
    return true
  }
  return confirmAction({
    header: '이동 확인',
    message: '입력한 내용이 사라집니다. 나가시겠습니까?',
    acceptLabel: '나가기',
  })
})
</script>

<template>
  <RouterLink to="/reservations" class="rsv-back"><i class="pi pi-angle-left" /> 예약</RouterLink>
  <PageHeader title="새 예약" />

  <Message v-if="created" severity="success" class="rsv-created" closable @close="created = null">
    {{ created.reservationNo }} 예약을 만들었습니다. {{ created.guestName }},
    {{ formatDateRange(created.checkInDate, created.checkOutDate) }}
    <template v-if="created.nameCheckNeeded">
      (같은 연락처의 게스트 이름이 달라 이름 확인 필요)
    </template>
    <RouterLink :to="`/reservations/${created.reservationNo}`" class="rsv-created-link">
      예약 상세 보기
    </RouterLink>
  </Message>

  <div class="rsv-layout">
    <div class="rsv-main">
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

      <section class="rsv-section">
        <h2 class="rsv-section-title">숙박 조건</h2>
        <div class="rsv-condition">
          <FormField
            label="체크인 – 체크아웃"
            for-id="rsv-range"
            required
            :error="fieldErrors.checkInDate || fieldErrors.checkOutDate"
          >
            <DatePicker
              v-model="range"
              input-id="rsv-range"
              selection-mode="range"
              date-format="yy.mm.dd"
              :min-date="minDate"
              :manual-input="false"
              hide-on-range-selection
              show-icon
              fluid
            />
          </FormField>
          <span class="rsv-nights tabular-nums">{{ nights ? `${nights}박` : '' }}</span>
          <FormField label="성인" for-id="rsv-adults" required :error="fieldErrors.adults">
            <InputNumber
              v-model="adults"
              input-id="rsv-adults"
              :min="0"
              :max="20"
              show-buttons
              button-layout="horizontal"
              :invalid="adults < 1"
              @input="adults = $event.value ?? 0"
            />
          </FormField>
          <FormField label="아동" for-id="rsv-children">
            <InputNumber
              v-model="children"
              input-id="rsv-children"
              :min="0"
              :max="20"
              show-buttons
              button-layout="horizontal"
              @input="children = $event.value ?? 0"
            />
          </FormField>
          <Button
            label="조회"
            severity="secondary"
            class="rsv-search"
            :loading="searching"
            :disabled="!canSearch"
            @click="search"
          />
        </div>
        <Message v-if="adults < 1" severity="error" size="small" variant="simple">
          성인은 1명 이상이어야 합니다
        </Message>
        <Message v-if="stale" severity="info" size="small" variant="simple">
          조건이 바뀌었습니다. 다시 조회하십시오
        </Message>
        <AvailabilityResults
          v-if="condition"
          v-model="selectedKey"
          :results="results"
          :loading="searching"
        />
      </section>

      <section class="rsv-section">
        <h2 class="rsv-section-title">게스트</h2>
        <ReservationGuestForm
          v-model="guest"
          v-model:picked="pickedGuest"
          :field-errors="fieldErrors"
        />
      </section>

      <section class="rsv-section">
        <h2 class="rsv-section-title">추가 정보</h2>
        <div class="rsv-extra">
          <FormField label="도착 예정 시각" for-id="rsv-eta" :error="fieldErrors.eta">
            <Select
              v-model="eta"
              input-id="rsv-eta"
              :options="ETA_OPTIONS"
              option-label="label"
              option-value="value"
              fluid
            />
          </FormField>
          <FormField label="예약 경로" for-id="rsv-route">
            <Select
              v-model="bookingRoute"
              input-id="rsv-route"
              :options="BOOKING_ROUTES"
              option-label="label"
              option-value="value"
              fluid
            />
          </FormField>
        </div>
        <FormField label="특별 요청" for-id="rsv-request">
          <Textarea id="rsv-request" v-model="specialRequest" rows="3" auto-resize fluid />
        </FormField>
      </section>
    </div>

    <ReservationSummary
      v-model:payment-method="paymentMethod"
      v-model:payment-confirmed="paymentConfirmed"
      :condition="condition"
      :result="selected"
      :guest-name="guestName"
      :blocked-reason="blockedReason"
      :payment-error="fieldErrors.paymentConfirmed"
      :loading="saving"
      @confirm="submit"
    />
  </div>

  <Dialog
    v-model:visible="soldOutOpen"
    header="객실 마감"
    modal
    :closable="false"
    :style="{ width: '400px' }"
  >
    <p>방금 마지막 객실이 판매되었습니다. 다른 객실 타입을 선택하십시오.</p>
    <template #footer>
      <Button label="확인" @click="closeSoldOut" />
    </template>
  </Dialog>
</template>

<style scoped>
.rsv-back {
  display: inline-flex;
  align-items: center;
  gap: 4px;
  margin-bottom: 6px;
  font-size: 12px;
  color: var(--p-pms-muted);
  text-decoration: none;
}

.rsv-created-link {
  margin-left: 8px;
  font-weight: 600;
  color: inherit;
}

.rsv-created {
  margin-bottom: 16px;
}

.rsv-layout {
  display: grid;
  grid-template-columns: minmax(0, 880px) 320px;
  gap: 28px;
  align-items: start;
}

.rsv-main {
  display: flex;
  flex-direction: column;
  gap: 22px;
  min-width: 0;
}

.rsv-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.rsv-section-title {
  margin: 0;
  padding-bottom: 8px;
  border-bottom: 1px solid var(--p-pms-line-head);
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.rsv-condition {
  display: grid;
  grid-template-columns: minmax(220px, 1fr) 30px 124px 124px auto;
  gap: 10px;
  align-items: end;
}

.rsv-nights {
  padding-bottom: 10px;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.rsv-condition :deep(.p-inputnumber-input) {
  width: 44px;
  text-align: center;
}

.rsv-extra {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px 12px;
}
</style>
