<!-- COM-02 로그인 -->
<script setup>
import { computed, ref } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import InputText from 'primevue/inputtext'
import Message from 'primevue/message'
import FormField from '@/common/components/FormField.vue'
import { useApiError } from '@/common/composables/useApiError'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()
const { fieldErrors, banner, handle, clear } = useApiError()

const loginId = ref('')
const password = ref('')
const passwordInput = ref(null)
const submitting = ref(false)
const filled = computed(() => loginId.value.trim() !== '' && password.value !== '')

function validate() {
  const errors = {}
  if (!loginId.value.trim()) {
    errors.loginId = '아이디를 입력하십시오'
  }
  if (!password.value) {
    errors.password = '비밀번호를 입력하십시오'
  }
  fieldErrors.value = errors
  return Object.keys(errors).length === 0
}

function focusPassword() {
  passwordInput.value?.$el.focus()
}

function nextPage() {
  const redirect = route.query.redirect
  const safe =
    typeof redirect === 'string' &&
    redirect.startsWith('/') &&
    !redirect.startsWith('//') &&
    !redirect.startsWith('/login')
  if (safe && (auth.user.role === 'ADMIN' || redirect.startsWith('/hk'))) {
    return redirect
  }
  return auth.firstPage
}

async function submit() {
  clear()
  if (submitting.value || !validate()) {
    return
  }
  submitting.value = true
  try {
    await auth.login(loginId.value.trim(), password.value)
    router.replace(nextPage())
  } catch (error) {
    handle(error)
    password.value = ''
  } finally {
    submitting.value = false
  }
}
</script>

<template>
  <main class="login-page">
    <form class="login-card" novalidate @submit.prevent="submit">
      <header class="login-head">
        <h1 class="login-title">호텔 싸피 PMS</h1>
        <p class="login-guide">아이디와 비밀번호를 입력하십시오</p>
      </header>
      <FormField label="아이디" for-id="login-id" required :error="fieldErrors.loginId">
        <InputText
          id="login-id"
          v-model="loginId"
          autocomplete="username"
          autofocus
          fluid
          :invalid="!!fieldErrors.loginId"
          @keydown.enter.prevent="focusPassword"
        />
      </FormField>
      <FormField label="비밀번호" for-id="login-password" required :error="fieldErrors.password">
        <InputText
          id="login-password"
          ref="passwordInput"
          v-model="password"
          type="password"
          autocomplete="current-password"
          fluid
          :invalid="!!fieldErrors.password"
          @keydown.enter.prevent="submit"
        />
      </FormField>
      <Message v-if="banner" :severity="banner.severity">{{ banner.text }}</Message>
      <Button type="submit" label="로그인" :loading="submitting" :disabled="!filled" fluid />
    </form>
  </main>
</template>

<style scoped>
.login-page {
  display: flex;
  min-height: 100vh;
  align-items: center;
  justify-content: center;
  background: var(--p-pms-subtle);
}

.login-card {
  display: flex;
  flex-direction: column;
  gap: 14px;
  width: 360px;
  padding: 28px;
  background: var(--p-surface-0);
  border: 1px solid var(--p-pms-line-section);
  border-radius: 8px;
}

.login-head {
  margin-bottom: 4px;
  padding-bottom: 16px;
  border-bottom: 1px solid var(--p-pms-line-row);
}

.login-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.login-guide {
  margin: 4px 0 0;
  font-size: 13px;
  color: var(--p-pms-muted);
}

.login-card :deep(.p-inputtext),
.login-card :deep(.p-button) {
  height: 40px;
}

.login-card :deep(.p-button) {
  margin-top: 6px;
}

@media (max-width: 480px) {
  .login-page {
    align-items: flex-start;
    background: var(--p-surface-0);
  }

  .login-card {
    width: 100%;
    padding: 48px 24px;
    border: none;
  }
}
</style>
