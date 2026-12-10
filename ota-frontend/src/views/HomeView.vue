<script setup>
import { onMounted, ref } from 'vue'
import Button from 'primevue/button'
import { fetchHealth } from '@/api/health'

const result = ref('확인 전')

async function check() {
  try {
    const data = await fetchHealth()
    result.value = `${data.app} 서버 연결됨 (${data.status})`
  } catch {
    result.value = '서버에 연결할 수 없음'
  }
}

onMounted(check)
</script>

<template>
  <main style="padding: 2rem">
    <h1>StayLink (모의 OTA)</h1>
    <p>{{ result }}</p>
    <Button label="다시 확인" icon="pi pi-refresh" @click="check" />
  </main>
</template>
