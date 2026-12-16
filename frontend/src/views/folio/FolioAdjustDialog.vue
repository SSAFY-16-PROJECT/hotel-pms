<!-- RSV-P08 항목 조정 -->
<script setup>
import { computed, ref, watch } from 'vue'
import Message from 'primevue/message'
import Textarea from 'primevue/textarea'
import FormDialog from '@/common/components/FormDialog.vue'
import FormField from '@/common/components/FormField.vue'
import MoneyText from '@/common/components/MoneyText.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useConfirmAction } from '@/common/composables/useConfirmAction'
import { formatMoney } from '@/common/format'
import { notifySuccess } from '@/common/notify'
import { adjustFolioItem } from '@/api/folios'
import { itemSummary } from './folioLabels'
import { isStale } from './folioErrors'

const visible = defineModel('visible', { type: Boolean, default: false })

const props = defineProps({
  folio: { type: Object, required: true },
  item: { type: Object, default: null },
})

const emit = defineEmits(['saved', 'stale'])

const { fieldErrors, banner, handle, clear } = useApiError()
const { confirmAction } = useConfirmAction()

const reason = ref('')
const saving = ref(false)

// 조정 금액: 원 금액의 반대 부호 전액, 바꿀 수 없음(D-46)
const adjustAmount = computed(() => (props.item ? -props.item.amount : null))
const isFee = computed(() => props.item?.itemType === 'FEE')
const canSave = computed(() => !!props.item && reason.value.trim() !== '')

watch(visible, (open) => {
  if (!open) {
    return
  }
  clear()
  reason.value = ''
})

// 위약금 되돌리기: 위약금 면제라 숫자 확인을 거침(FR-B4-06)
async function confirmWaive() {
  if (!isFee.value) {
    return true
  }
  return confirmAction({
    header: '위약금 면제',
    message: `위약금 ${formatMoney(props.item.amount)}을 면제합니다. 잔액이 ${formatMoney(props.item.amount)} 줄어듭니다.`,
    acceptLabel: '위약금 면제',
  })
}

async function save() {
  if (!canSave.value || saving.value || !(await confirmWaive())) {
    return
  }
  clear()
  saving.value = true
  try {
    await adjustFolioItem(props.folio.folioId, {
      refItemId: props.item.itemId,
      reason: reason.value.trim(),
    })
    notifySuccess('조정 항목을 추가했습니다')
    emit('saved')
    visible.value = false
  } catch (error) {
    handle(error)
    if (isStale(error)) {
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
    title="항목 조정"
    :submit-label="isFee ? '위약금 면제' : '조정 저장'"
    :saving="saving"
    :submit-disabled="!canSave"
    @submit="save"
  >
    <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>

    <dl v-if="item" class="folio-adjust-info">
      <dt>원 항목</dt>
      <dd>{{ itemSummary(item) }}</dd>
      <dt>조정 금액</dt>
      <dd><MoneyText :value="adjustAmount" /></dd>
    </dl>
    <p class="folio-adjust-help">
      잘못 넣은 항목을 같은 금액의 반대 항목으로 되돌립니다. 보상·할인은 항목 추가의 ‘보상·할인’으로
      넣으십시오.
    </p>
    <FormField label="사유" for-id="folio-adjust-reason" required :error="fieldErrors.reason">
      <Textarea
        id="folio-adjust-reason"
        v-model="reason"
        rows="3"
        maxlength="200"
        auto-resize
        :invalid="!!fieldErrors.reason"
        fluid
      />
    </FormField>
  </FormDialog>
</template>

<style scoped>
.folio-adjust-info {
  display: grid;
  grid-template-columns: 88px 1fr;
  gap: 8px;
  margin: 0;
}

.folio-adjust-info dt {
  color: var(--p-pms-muted);
}

.folio-adjust-info dd {
  margin: 0;
}

.folio-adjust-help {
  margin: 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}
</style>
