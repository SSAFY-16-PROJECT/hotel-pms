import { defineStore } from 'pinia'
import { ref } from 'vue'
import { fetchHotelSetting } from '@/api/settings'

export const useHotelStore = defineStore('hotel', () => {
  const setting = ref(null)

  async function load() {
    setting.value = await fetchHotelSetting()
  }

  function set(value) {
    setting.value = value
  }

  return { setting, load, set }
})
