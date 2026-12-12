import { definePreset } from '@primeuix/themes'
import Aura from '@primeuix/themes/aura'

export default definePreset(Aura, {
  semantic: {
    primary: {
      50: '{blue.50}',
      100: '{blue.100}',
      200: '{blue.200}',
      300: '{blue.300}',
      400: '{blue.400}',
      500: '{blue.500}',
      600: '{blue.600}',
      700: '{blue.700}',
      800: '{blue.800}',
      900: '{blue.900}',
      950: '{blue.950}',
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
