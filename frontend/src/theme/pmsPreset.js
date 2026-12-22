import { definePreset } from '@primeuix/themes'
import Aura from '@primeuix/themes/aura'

export default definePreset(Aura, {
  semantic: {
    primary: {
      50: '#f1f4f8',
      100: '#dde5ee',
      200: '#bccbdc',
      300: '#92a9c4',
      400: '#5e7da3',
      500: '#1f3b63',
      600: '#1a3355',
      700: '#152a46',
      800: '#112238',
      900: '#0d1a2b',
      950: '#08111c',
    },
    formField: { borderRadius: '6px' },
  },
  components: {
    datatable: {
      headerCell: {
        background: 'transparent',
        color: '#6b7480',
        borderColor: '#d0d5dc',
        padding: '0.5rem 0.75rem',
      },
      columnTitle: { fontWeight: '500' },
      bodyCell: { borderColor: '#eef0f3', padding: '0.5rem 0.75rem' },
    },
    card: { root: { borderRadius: '6px', shadow: 'none' } },
    dialog: { root: { borderRadius: '8px' } },
  },
  extend: {
    pms: {
      text: '#374151',
      strong: '#111827',
      muted: '#5b6573',
      head: '#6b7480',
      warn: '#9a4a07',
      danger: '#c8312b',
      subtle: '#f8f9fb',
      line: {
        head: '#d0d5dc',
        row: '#eef0f3',
        section: '#e3e6ea',
      },
    },
  },
})
