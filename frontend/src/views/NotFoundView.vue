<script setup>
import { useRouter } from 'vue-router'
import Button from 'primevue/button'
import { useAuthStore } from '@/stores/auth'

const auth = useAuthStore()
const router = useRouter()

async function logout() {
  await auth.logout()
  router.replace('/login')
}
</script>

<template>
  <section class="not-found">
    <h1 class="not-found-title">화면을 찾을 수 없습니다</h1>
    <p class="not-found-text">아직 만들지 않은 화면이거나 주소가 잘못되었습니다.</p>
    <div class="not-found-actions">
      <Button label="첫 화면으로" severity="secondary" @click="router.push(auth.firstPage)" />
      <Button v-if="auth.user?.role === 'HOUSEKEEPING'" label="로그아웃" text @click="logout" />
    </div>
  </section>
</template>

<style scoped>
.not-found {
  padding: 48px 28px;
}

.not-found-title {
  margin: 0;
  font-size: 20px;
  font-weight: 600;
  color: var(--p-pms-strong);
}

.not-found-text {
  margin: 8px 0 16px;
  color: var(--p-pms-muted);
}

.not-found-actions {
  display: flex;
  gap: 8px;
}
</style>
