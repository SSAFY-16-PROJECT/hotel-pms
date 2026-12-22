import axios from 'axios'
import { notifyError, notifyWarn } from '@/common/notify'

const NOT_MY_TASK = 'O053'

export const http = axios.create({ baseURL: '/api' })

export function installHttpErrorHandling({ onUnauthorized, onForbidden }) {
  http.interceptors.response.use(
    (response) => response,
    (error) => {
      const status = error.response?.status
      const isNotMyTask = error.response?.data?.code === NOT_MY_TASK
      if (status === 401 && error.config?.skipAuthRedirect) {
        return Promise.reject(error)
      }
      if (status === 401) {
        error.handled = true
        onUnauthorized()
      } else if (status === 403 && !isNotMyTask) {
        error.handled = true
        notifyWarn('권한이 없는 화면입니다')
        onForbidden()
      } else if (status >= 500 && error.config?.skipServerErrorNotify) {
        // 부르는 화면이 서버 문구를 직접 보임(비서 로그 등)
      } else if (!error.response && error.config?.skipNetworkErrorNotify) {
        return Promise.reject(error)
      } else if (!error.response || status >= 500) {
        error.handled = true
        const code = error.response?.data?.code
        notifyError(code ? `잠시 후 다시 시도하십시오 (${code})` : '잠시 후 다시 시도하십시오')
      }
      return Promise.reject(error)
    },
  )
}
