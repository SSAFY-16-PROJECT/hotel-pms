import { defineStore } from 'pinia'
import { ref } from 'vue'

// 비서 기록을 화면 밖에서도 들고 있어 탭을 오가도 표·링크·제안 카드가 남게 함.
// 서버(AP-09)는 문장만 저장하므로, 새로고침 뒤에는 문장 기록만 보임
export const useAssistantStore = defineStore('assistant', () => {
  const key = ref(null)
  const entries = ref([])
  let entryNo = 0

  function reset(nextKey) {
    key.value = nextKey
    entries.value = []
  }

  function add(entry) {
    entries.value.push({ id: ++entryNo, ...entry })
    return entries.value[entries.value.length - 1]
  }

  function remove(...targets) {
    entries.value = entries.value.filter((entry) => !targets.includes(entry))
  }

  return { key, entries, reset, add, remove }
})
