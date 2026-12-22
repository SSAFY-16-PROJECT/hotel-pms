<!-- FRT-01 경고 띠: OPEN 오버부킹 건마다 한 줄, 영업일 밀림(D-42, D-29). 회색 바탕 + 빨간 !, 빨강은 핵심 숫자에만 -->
<script setup>
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import { formatMonthDay } from '@/common/format'
import { PENDING_SCREENS } from './frontDeskLinks'

defineProps({
  summary: { type: Object, required: true },
})

const router = useRouter()

function guestsText(band) {
  if (band.unassignedGuests.length === 0) {
    return ''
  }
  const names = band.unassignedGuests.map((guest) => guest.guestName).join(', ')
  return ` · ${names} 미배정`
}
</script>

<template>
  <div
    v-if="summary.overbookingBands.length > 0 || summary.businessDateBehind"
    class="warning-bands"
  >
    <div v-for="band in summary.overbookingBands" :key="band.caseId" class="warning-band">
      <i class="pi pi-exclamation-circle warning-icon" aria-hidden="true" />
      <span class="warning-text">
        <span v-if="band.stayDate !== summary.businessDate"
          >{{ formatMonthDay(band.stayDate) }}
        </span>
        {{ band.roomTypeCode }} <strong class="warning-number">{{ band.overCount }}실 초과</strong
        >{{ guestsText(band) }}
        <span class="warning-sub tabular-nums"
          >(판매 {{ band.soldRooms }} / 객실 {{ band.actualRooms }})</span
        >
      </span>
      <span v-tooltip.top="PENDING_SCREENS.overbooking" class="warning-action">
        <Button label="오버부킹 처리" text size="small" disabled />
      </span>
    </div>
    <div v-if="summary.businessDateBehind" class="warning-band">
      <i class="pi pi-exclamation-circle warning-icon" aria-hidden="true" />
      <span class="warning-text">영업일이 밀렸습니다. 일 마감을 실행하십시오</span>
      <Button
        label="일 마감 열기"
        text
        size="small"
        class="warning-action"
        @click="router.push('/night-audit')"
      />
    </div>
  </div>
</template>

<style scoped>
.warning-bands {
  display: flex;
  flex-direction: column;
  gap: 4px;
  margin-bottom: 16px;
}

.warning-band {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 40px;
  padding: 4px 8px 4px 12px;
  border-radius: 6px;
  background: var(--p-pms-subtle);
  font-size: 14px;
  color: var(--p-pms-text);
}

.warning-icon {
  color: var(--p-pms-danger);
}

.warning-number {
  color: var(--p-pms-danger);
  font-weight: 600;
}

.warning-sub {
  color: var(--p-pms-muted);
}

.warning-action {
  margin-left: auto;
}
</style>
