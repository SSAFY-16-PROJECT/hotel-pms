import { useConfirm } from 'primevue/useconfirm'

export function useConfirmAction() {
  const confirm = useConfirm()

  function confirmAction({ header, message, acceptLabel, severity = 'danger' }) {
    return new Promise((resolve) => {
      confirm.require({
        header,
        message,
        acceptProps: { label: acceptLabel, severity },
        rejectProps: { label: '취소', text: true },
        accept: () => resolve(true),
        reject: () => resolve(false),
        onHide: () => resolve(false),
      })
    })
  }

  return { confirmAction }
}
