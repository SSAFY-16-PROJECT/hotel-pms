<script setup>
import { ref } from 'vue'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import DateRangeText from '@/common/components/DateRangeText.vue'
import DateText from '@/common/components/DateText.vue'
import EmptyState from '@/common/components/EmptyState.vue'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import MaskedText from '@/common/components/MaskedText.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import PageHeader from '@/common/components/PageHeader.vue'
import StatusBadge from '@/common/components/StatusBadge.vue'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import {
  formatCountry,
  formatDateTime,
  formatGuests,
  formatPercent,
  formatPhone,
  formatRoomCount,
  formatTime,
} from '@/common/format'
import { STATUS } from '@/common/status'
import { notifyError, notifySuccess, notifyWarn } from '@/common/notify'

const { confirmAction } = useConfirmAction()
const dialogVisible = ref(false)
const dialogSaving = ref(false)
const revealedPhone = ref(null)

async function confirmSample() {
  const ok = await confirmAction({
    header: '고장 등록',
    message: '903호를 12.04–12.05 판매 불가로 바꿉니다. StayLink 남은 객실이 줄어듭니다.',
    acceptLabel: '고장 등록',
  })
  if (ok) {
    notifySuccess('903호를 고장 처리했습니다')
  }
}

function submitSample() {
  dialogSaving.value = true
  setTimeout(() => {
    dialogSaving.value = false
    dialogVisible.value = false
    notifySuccess('903호를 저장했습니다')
  }, 800)
}
</script>

<template>
  <PageHeader title="스타일 가이드" description="개발 중에만 열리는 공통 조각 모음">
    <template #actions>
      <Button label="보조 버튼" severity="secondary" />
      <Button label="주 버튼" />
    </template>
  </PageHeader>

  <section class="sg-section">
    <h2 class="sg-title">상태 표시</h2>
    <div v-for="(codes, type) in STATUS" :key="type" class="sg-row">
      <span class="sg-key">{{ type }}</span>
      <span v-for="(_, code) in codes" :key="code" class="sg-item">
        <StatusBadge :type="type" :code="code" />
      </span>
    </div>
  </section>

  <section class="sg-section">
    <h2 class="sg-title">숫자와 날짜</h2>
    <dl class="sg-list">
      <dt>금액</dt>
      <dd>
        <MoneyText :value="1234500" /> / <MoneyText :value="-50000" /> / <MoneyText :value="null" />
      </dd>
      <dt>날짜</dt>
      <dd><DateText value="2026-12-04" /></dd>
      <dt>기간</dt>
      <dd>
        <DateRangeText from="2026-12-04" to="2026-12-06" /> /
        <DateRangeText from="2026-12-31" to="2027-01-02" />
      </dd>
      <dt>시각</dt>
      <dd class="tabular-nums">
        {{ formatTime('15:00:00') }} / {{ formatDateTime('2026-12-04T05:30:00Z') }}
      </dd>
      <dt>기타</dt>
      <dd class="tabular-nums">
        {{ formatPercent(87.456) }} / {{ formatGuests(2, 1) }} / {{ formatRoomCount(3) }}
      </dd>
    </dl>
  </section>

  <section class="sg-section">
    <h2 class="sg-title">개인정보와 빈 목록</h2>
    <dl class="sg-list">
      <dt>연락처</dt>
      <dd>
        <MaskedText
          masked="010-****-5678"
          :full="revealedPhone"
          @reveal="revealedPhone = formatPhone('+821012345678')"
        />
      </dd>
      <dt>이메일</dt>
      <dd><MaskedText masked="ho***@mail.example" :revealable="false" /></dd>
      <dt>국적</dt>
      <dd>{{ formatCountry('KR') }} / {{ formatCountry('PH') }} / {{ formatCountry(null) }}</dd>
    </dl>
    <EmptyState text="검색 결과가 없습니다">
      <Button label="검색 지우기" severity="secondary" size="small" />
    </EmptyState>
  </section>

  <section class="sg-section">
    <h2 class="sg-title">입력과 알림</h2>
    <div class="sg-form">
      <FormField label="게스트 이름" for-id="sg-name" required help="예약자 이름을 그대로 적습니다">
        <InputText id="sg-name" fluid />
      </FormField>
      <FormField label="연락처" for-id="sg-phone" required error="연락처를 입력하십시오">
        <InputText id="sg-phone" fluid invalid />
      </FormField>
    </div>
    <div class="sg-row">
      <Message severity="warn"
        >다른 사용자가 먼저 바꿨습니다. 새로 불러온 뒤 다시 시도하십시오</Message
      >
    </div>
    <div class="sg-row">
      <Button label="성공 토스트" severity="secondary" @click="notifySuccess('저장했습니다')" />
      <Button
        label="경고 토스트"
        severity="secondary"
        @click="notifyWarn('권한이 없는 화면입니다')"
      />
      <Button
        label="오류 토스트"
        severity="secondary"
        @click="notifyError('잠시 후 다시 시도하십시오')"
      />
      <Button label="폼 다이얼로그" severity="secondary" @click="dialogVisible = true" />
      <Button label="위험 동작 확인" severity="secondary" @click="confirmSample" />
    </div>
    <FormDialog
      v-model:visible="dialogVisible"
      title="호실 수정"
      subtitle="903"
      :saving="dialogSaving"
      @submit="submitSample"
    >
      <FormField label="호실 번호" for-id="sg-room-no" required>
        <InputText id="sg-room-no" model-value="903" fluid />
      </FormField>
    </FormDialog>
  </section>
</template>

<style scoped>
.sg-section {
  padding: 16px 0;
  border-top: 1px solid var(--p-pms-line-section);
}

.sg-title {
  margin: 0 0 12px;
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.sg-row {
  display: flex;
  flex-wrap: wrap;
  align-items: center;
  gap: 8px 16px;
  margin-bottom: 8px;
}

.sg-key {
  width: 180px;
  font-size: 12px;
  color: var(--p-pms-muted);
}

.sg-list {
  display: grid;
  grid-template-columns: 80px 1fr;
  gap: 8px;
  margin: 0;
}

.sg-list dt {
  color: var(--p-pms-muted);
}

.sg-list dd {
  margin: 0;
}

.sg-form {
  display: grid;
  grid-template-columns: repeat(2, 280px);
  gap: 16px;
  margin-bottom: 16px;
}
</style>
