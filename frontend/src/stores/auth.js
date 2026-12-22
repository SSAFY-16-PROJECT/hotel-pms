import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import * as authApi from '@/api/auth'
import { useAssistantStore } from './assistant'

const FIRST_PAGE = { ADMIN: '/front', HOUSEKEEPING: '/hk' }

export const ROLE_LABEL = { ADMIN: '관리자', HOUSEKEEPING: '하우스키핑', SYSTEM: '시스템' }

export const useAuthStore = defineStore('auth', () => {
  const user = ref(null)
  const loaded = ref(false)
  const leaving = ref(false)
  const firstPage = computed(() => FIRST_PAGE[user.value?.role] ?? '/login')

  async function load() {
    if (loaded.value) {
      return
    }
    try {
      user.value = await authApi.fetchMe()
    } catch {
      user.value = null
    }
    loaded.value = true
  }

  async function login(loginId, password) {
    user.value = await authApi.login(loginId, password)
    loaded.value = true
  }

  async function logout() {
    try {
      await authApi.logout()
    } finally {
      clear()
    }
  }

  // 서버가 로그아웃 때 비서 대화를 지우므로 화면에 들고 있던 기록도 버림
  function clear() {
    user.value = null
    useAssistantStore().reset(null)
  }

  return { user, leaving, firstPage, load, login, logout, clear }
})
