import { ref } from 'vue'

export function useApiError() {
  const fieldErrors = ref({})
  const banner = ref(null)

  function clear() {
    fieldErrors.value = {}
    banner.value = null
  }

  function handle(error) {
    clear()
    const response = error.response
    if (error.handled || !response) {
      return
    }
    const body = response.data ?? {}
    if (response.status === 400 && Array.isArray(body.data)) {
      fieldErrors.value = Object.fromEntries(body.data.map((item) => [item.field, item.message]))
      return
    }
    const warn = response.status === 409 || response.status === 422
    banner.value = {
      status: response.status,
      code: body.code,
      text: body.message,
      severity: warn ? 'warn' : 'error',
    }
  }

  return { fieldErrors, banner, handle, clear }
}
