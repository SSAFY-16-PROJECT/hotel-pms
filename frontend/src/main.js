import { createApp } from 'vue'
import { createPinia } from 'pinia'
import PrimeVue from 'primevue/config'
import ToastService from 'primevue/toastservice'
import ConfirmationService from 'primevue/confirmationservice'
import Tooltip from 'primevue/tooltip'
import 'primeicons/primeicons.css'

import App from './App.vue'
import router from './router'
import { installHttpErrorHandling } from './api/http'
import { useAuthStore } from './stores/auth'
import PmsPreset from './theme/pmsPreset'

const KOREAN = {
  dayNames: ['일요일', '월요일', '화요일', '수요일', '목요일', '금요일', '토요일'],
  dayNamesShort: ['일', '월', '화', '수', '목', '금', '토'],
  dayNamesMin: ['일', '월', '화', '수', '목', '금', '토'],
  monthNames: [
    '1월',
    '2월',
    '3월',
    '4월',
    '5월',
    '6월',
    '7월',
    '8월',
    '9월',
    '10월',
    '11월',
    '12월',
  ],
  monthNamesShort: [
    '1월',
    '2월',
    '3월',
    '4월',
    '5월',
    '6월',
    '7월',
    '8월',
    '9월',
    '10월',
    '11월',
    '12월',
  ],
  firstDayOfWeek: 0,
  dateFormat: 'yy.mm.dd',
  today: '오늘',
  clear: '지우기',
  accept: '확인',
  reject: '취소',
  emptyMessage: '결과가 없습니다',
  emptySearchMessage: '검색 결과가 없습니다',
}

const app = createApp(App)

app.use(createPinia())
app.use(PrimeVue, {
  theme: { preset: PmsPreset, options: { darkModeSelector: false } },
  locale: KOREAN,
})
app.use(ToastService)
app.use(ConfirmationService)
app.directive('tooltip', Tooltip)

installHttpErrorHandling({
  onUnauthorized() {
    useAuthStore().clear()
    const current = router.currentRoute.value
    if (current.path !== '/login') {
      router.push({ path: '/login', query: { redirect: current.fullPath } })
    }
  },
  onForbidden() {
    router.push(useAuthStore().firstPage)
  },
})

app.use(router)
app.mount('#app')
