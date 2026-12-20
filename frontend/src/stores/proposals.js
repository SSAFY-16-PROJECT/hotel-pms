import { defineStore } from 'pinia'
import { computed, ref } from 'vue'
import { fetchProposalSummary } from '@/api/proposals'

// 승인함 대기 건수: 사이드바 배지와 승인함 탭이 함께 씀(D-42)
export const useProposalStore = defineStore('proposals', () => {
  const summary = ref(null)
  let requestNo = 0

  const proposedCount = computed(() => summary.value?.proposedCount ?? 0)

  async function refresh() {
    const no = ++requestNo
    const next = await fetchProposalSummary()
    if (no === requestNo) {
      summary.value = next
    }
    return next
  }

  function kindSummary(kind) {
    return summary.value?.kinds.find((item) => item.kind === kind) ?? null
  }

  return { summary, proposedCount, refresh, kindSummary }
})
