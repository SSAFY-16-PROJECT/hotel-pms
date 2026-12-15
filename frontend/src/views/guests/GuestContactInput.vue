<!-- GST-02 연락처·이메일 칸: 가린 값 표시, 변경 누르면 입력 -->
<script setup>
import { computed } from 'vue'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import MaskedText from '@/common/components/MaskedText.vue'
import { EMPTY } from '@/common/format'

const editing = defineModel('editing', { type: Boolean, default: false })
const value = defineModel({ type: String, default: '' })

const props = defineProps({
  inputId: { type: String, required: true },
  masked: { type: String, default: null },
  full: { type: String, default: null },
  revealable: { type: Boolean, default: true },
  loading: { type: Boolean, default: false },
  invalid: { type: Boolean, default: false },
  type: { type: String, default: 'text' },
  maxlength: { type: Number, required: true },
  placeholder: { type: String, default: '' },
})

const emit = defineEmits(['reveal'])

const shown = computed(() => (props.full === null ? null : props.full || EMPTY))

function startEdit() {
  value.value = props.full ?? ''
  editing.value = true
}

function cancelEdit() {
  value.value = ''
  editing.value = false
}
</script>

<template>
  <div class="contact-input">
    <template v-if="editing">
      <InputText
        :id="inputId"
        v-model="value"
        :type="type"
        :maxlength="maxlength"
        :placeholder="placeholder"
        :invalid="invalid"
      />
      <Button label="취소" text size="small" @click="cancelEdit" />
    </template>
    <template v-else>
      <MaskedText
        :masked="masked"
        :full="shown"
        :revealable="revealable"
        :loading="loading"
        @reveal="emit('reveal')"
      />
      <Button :label="masked ? '변경' : '추가'" text size="small" @click="startEdit" />
    </template>
  </div>
</template>

<style scoped>
.contact-input {
  display: flex;
  align-items: center;
  gap: 8px;
  min-height: 36px;
}

.contact-input :deep(input) {
  flex: 1;
}
</style>
