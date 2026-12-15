import { formatCountry } from '@/common/format'

const LETTERS = 'ABCDEFGHIJKLMNOPQRSTUVWXYZ'
const NOT_COUNTRY = new Set(['EU', 'EZ', 'QO', 'UN', 'XA', 'XB', 'ZZ'])

// 국적 선택지: 브라우저가 이름을 아는 ISO 두 글자 코드
export const COUNTRY_OPTIONS = [...LETTERS]
  .flatMap((first) => [...LETTERS].map((second) => first + second))
  .filter((code) => !NOT_COUNTRY.has(code))
  .map((code) => ({ code, label: formatCountry(code) }))
  .filter((option) => option.label !== option.code)
  .sort((a, b) => a.label.localeCompare(b.label, 'ko'))
