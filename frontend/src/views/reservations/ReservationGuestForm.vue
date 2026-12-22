<!-- RSV-02 게스트 (8)~(12) -->
<script setup>
import { ref } from 'vue'
import AutoComplete from 'primevue/autocomplete'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Select from 'primevue/select'
import FormField from '@/common/components/FormField.vue'
import { EMPTY } from '@/common/format'
import { fetchGuests } from '@/api/guests'
import { COUNTRY_OPTIONS } from '@/views/guests/countries'
import { formatCountry } from '@/views/guests/guestFormat'

const guest = defineModel({ type: Object, required: true })
const picked = defineModel('picked', { type: Object, default: null })

defineProps({
  fieldErrors: { type: Object, default: () => ({}) },
})

const query = ref('')
const candidates = ref([])

async function search(event) {
  try {
    const page = await fetchGuests({ q: event.query, size: 10 })
    candidates.value = page.content
  } catch {
    candidates.value = []
  }
}

function pick(event) {
  picked.value = event.value
  guest.value = { ...guest.value, guestId: event.value.guestId }
  query.value = ''
}

function release() {
  picked.value = null
  guest.value = { ...guest.value, guestId: null }
}
</script>

<template>
  <div class="guest-section">
    <FormField label="기존 게스트 검색" for-id="rsv-guest-search">
      <AutoComplete
        v-model="query"
        input-id="rsv-guest-search"
        :suggestions="candidates"
        option-label="guestName"
        :delay="300"
        :min-length="1"
        placeholder="이름, 연락처, 이메일"
        empty-search-message="일치하는 게스트 없음"
        show-empty-message
        fluid
        @complete="search"
        @option-select="pick"
      >
        <template #option="{ option }">
          <div class="guest-option">
            <span class="guest-option-name">{{ option.guestName }}</span>
            <span class="guest-option-sub"
              >{{ option.phone || EMPTY }} · {{ option.email || EMPTY }}</span
            >
          </div>
        </template>
      </AutoComplete>
    </FormField>

    <div v-if="picked" class="guest-picked">
      <dl class="guest-picked-grid">
        <dt>이름</dt>
        <dd>{{ picked.nameKo || EMPTY }} / {{ picked.nameEn || EMPTY }}</dd>
        <dt>국적</dt>
        <dd>{{ formatCountry(picked.nationality) }}</dd>
        <dt>연락처</dt>
        <dd>{{ picked.phone || EMPTY }}</dd>
        <dt>이메일</dt>
        <dd>{{ picked.email || EMPTY }}</dd>
      </dl>
      <Button label="다른 게스트" link size="small" @click="release" />
    </div>

    <div v-else class="guest-grid">
      <FormField label="한글 이름" for-id="rsv-name-ko" :error="fieldErrors['guest.name']">
        <InputText
          id="rsv-name-ko"
          v-model="guest.nameKo"
          maxlength="50"
          :invalid="!!fieldErrors['guest.name']"
          fluid
        />
      </FormField>
      <FormField label="영문 이름" for-id="rsv-name-en" :error="fieldErrors['guest.nameEn']">
        <InputText id="rsv-name-en" v-model="guest.nameEn" maxlength="100" fluid />
      </FormField>
      <FormField label="국적" for-id="rsv-nationality">
        <Select
          v-model="guest.nationality"
          input-id="rsv-nationality"
          :options="COUNTRY_OPTIONS"
          option-label="label"
          option-value="code"
          filter
          fluid
        />
      </FormField>
      <FormField
        label="연락처"
        for-id="rsv-phone"
        required
        :error="fieldErrors['guest.phone'] || fieldErrors.phone"
      >
        <InputText
          id="rsv-phone"
          v-model="guest.phone"
          maxlength="30"
          placeholder="010-1234-5678"
          :invalid="!!(fieldErrors['guest.phone'] || fieldErrors.phone)"
          fluid
        />
      </FormField>
      <FormField label="이메일" for-id="rsv-email" :error="fieldErrors['guest.email']">
        <InputText
          id="rsv-email"
          v-model="guest.email"
          type="email"
          maxlength="100"
          :invalid="!!fieldErrors['guest.email']"
          fluid
        />
      </FormField>
    </div>
  </div>
</template>

<style scoped>
.guest-section {
  display: flex;
  flex-direction: column;
  gap: 12px;
}

.guest-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px 12px;
}

.guest-option {
  display: flex;
  flex-direction: column;
}

.guest-option-name {
  font-weight: 500;
}

.guest-option-sub {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.guest-picked {
  display: flex;
  align-items: flex-start;
  justify-content: space-between;
  padding: 12px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 6px;
}

.guest-picked-grid {
  display: grid;
  grid-template-columns: 64px 1fr;
  gap: 4px 12px;
  margin: 0;
  font-size: 13px;
}

.guest-picked-grid dt {
  color: var(--p-pms-muted);
}

.guest-picked-grid dd {
  margin: 0;
}
</style>
