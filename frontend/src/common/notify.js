import ToastEventBus from 'primevue/toasteventbus'

export function notifySuccess(text) {
  ToastEventBus.emit('add', { severity: 'success', summary: text, life: 3000 })
}

export function notifyWarn(text) {
  ToastEventBus.emit('add', { severity: 'warn', summary: text, life: 3000 })
}

export function notifyError(text) {
  ToastEventBus.emit('add', { severity: 'error', summary: text })
}
