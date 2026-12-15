import { ref } from 'vue'
import { useConfirm } from 'primevue/useconfirm'
import { fetchGuestContact } from '@/api/guests'
import { formatPhone } from '@/common/format'
import { notifyError } from '@/common/notify'

// RSV-P09: 전체 값은 이 화면 안에만 둔다(떠나면 다시 가림)
export function useContactReveal() {
  const confirm = useConfirm()
  const contact = ref(null)
  const loading = ref(false)

  async function load(guestId) {
    loading.value = true
    try {
      const result = await fetchGuestContact(guestId)
      contact.value = { phone: formatPhone(result.phone), email: result.email ?? '' }
    } catch (error) {
      if (!error.handled) {
        notifyError(error.response?.data?.message ?? '잠시 후 다시 시도하십시오')
      }
    } finally {
      loading.value = false
    }
  }

  function reveal(guestId) {
    confirm.require({
      header: '연락처 전체 보기',
      message: '연락처와 이메일 전체를 표시합니다. 이 조회는 감사 기록에 남습니다.',
      rejectProps: { label: '닫기', severity: 'secondary', text: true },
      acceptProps: { label: '전체 보기' },
      accept: () => load(guestId),
    })
  }

  function reset() {
    contact.value = null
  }

  return { contact, loading, reveal, reset }
}
