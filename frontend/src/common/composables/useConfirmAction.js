import { useConfirm } from 'primevue/useconfirm'

export function useConfirmAction() {
  const confirm = useConfirm()

  function confirmAction({ header, message, acceptLabel }) {
    return new Promise((resolve) => {
      confirm.require({
        header,
        message,
        acceptProps: { label: acceptLabel, severity: 'danger' },
        rejectProps: { label: '취소', text: true },
        accept: () => resolve(true),
        reject: () => resolve(false),
        onHide: () => resolve(false),
      })
    })
  }

  return { confirmAction }
}
