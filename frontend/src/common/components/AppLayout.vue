<!-- COM-01 공통 레이아웃 -->
<script setup>
import { computed, onBeforeUnmount, onMounted, ref, watch } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import Button from 'primevue/button'
import Menu from 'primevue/menu'
import { formatBusinessDate } from '../format'
import { ROLE_LABEL, useAuthStore } from '@/stores/auth'
import { useHotelStore } from '@/stores/hotel'
import { useProposalStore } from '@/stores/proposals'
import { fetchFrontSummary } from '@/api/frontdesk'
import { FRONT_TABS } from '@/views/frontdesk/frontDeskLinks'

const MENU = [
  {
    group: '프론트',
    items: [
      { label: '오늘 도착', to: '/front', tab: 'arrivals', badge: 'arrivals' },
      { label: '오늘 출발', to: '/front', tab: 'departures', badge: 'departures' },
      { label: '투숙 중', to: '/front', tab: 'inhouse', badge: 'inHouse' },
    ],
  },
  {
    group: '예약',
    items: [
      { label: '예약 목록', to: '/reservations' },
      { label: '게스트', to: '/guests' },
    ],
  },
  {
    group: '객실',
    items: [
      { label: '객실 상태', to: '/rooms/status' },
      { label: '청소 배정', to: '/housekeeping/tasks' },
      { label: '호실 관리', to: '/rooms', exact: true },
    ],
  },
  {
    group: '판매',
    items: [
      { label: '요금·재고', to: '/inventory' },
      { label: '객실 타입·요금제', to: '/products' },
    ],
  },
  {
    group: 'AI',
    items: [
      { label: '승인함', to: '/proposals', badge: 'proposals' },
      { label: '비서', to: '/assistant' },
    ],
  },
  {
    group: '관리',
    items: [
      { label: '일 마감', to: '/night-audit' },
      { label: '통계', to: '/stats' },
      { label: '설정', to: '/settings/hotel', match: '/settings' },
    ],
  },
]

const auth = useAuthStore()
const route = useRoute()
const router = useRouter()

const hotel = useHotelStore()
const businessDate = computed(() => hotel.setting?.currentBusinessDate ?? null)
const proposals = useProposalStore()
const frontSummary = ref(null)
const badges = computed(() => ({
  proposals: proposals.proposedCount,
  arrivals: frontSummary.value?.arrivals.remaining,
  departures: frontSummary.value?.departures.remaining,
  inHouse: frontSummary.value?.inHouse,
}))
const frontTab = computed(() =>
  FRONT_TABS.includes(route.query.tab) ? route.query.tab : 'arrivals',
)
const userMenu = ref(null)

const userMenuItems = computed(() => [
  {
    label: `${auth.user?.name} (${ROLE_LABEL[auth.user?.role] ?? ''})`,
    items: [{ label: '로그아웃', icon: 'pi pi-sign-out', command: logout }],
  },
])

function isActive(item) {
  if (item.tab) {
    return route.path === item.to && frontTab.value === item.tab
  }
  if (item.exact) {
    return route.path === item.to
  }
  const base = item.match ?? item.to
  return route.path === base || route.path.startsWith(`${base}/`)
}

function linkOf(item) {
  if (!item.tab) {
    return item.to
  }
  return { path: item.to, query: item.tab === 'arrivals' ? {} : { tab: item.tab } }
}

const BADGE_REFRESH_MS = 30_000
let badgeTimer = null

// 배지: 화면 전환과 30초 주기(D-42). 실패해도 화면은 그대로
function refreshBadges() {
  proposals.refresh().catch(() => {})
  fetchFrontSummary()
    .then((summary) => {
      frontSummary.value = summary
    })
    .catch(() => {})
}

function refresh() {
  hotel.load().catch(() => {})
  refreshBadges()
}

watch(() => route.path, refresh)

onMounted(() => {
  refresh()
  badgeTimer = setInterval(refresh, BADGE_REFRESH_MS)
})

onBeforeUnmount(() => clearInterval(badgeTimer))

async function logout() {
  auth.leaving = true
  try {
    await router.replace('/login')
  } finally {
    auth.leaving = false
  }
}
</script>

<template>
  <div class="app-layout">
    <header class="app-topbar">
      <RouterLink :to="auth.firstPage" class="app-brand">호텔 싸피 PMS</RouterLink>
      <span
        v-tooltip.bottom="{
          value: '영업일은 일 마감을 실행해야 넘어갑니다',
          pt: { root: { style: 'max-width: none' }, text: { style: 'white-space: nowrap' } },
        }"
        class="app-business-date tabular-nums"
      >
        {{ formatBusinessDate(businessDate) }}
      </span>
      <div class="app-user">
        <Button
          :label="auth.user?.name"
          icon="pi pi-angle-down"
          icon-pos="right"
          text
          severity="secondary"
          aria-haspopup="true"
          aria-controls="app-user-menu"
          @click="userMenu.toggle($event)"
        />
        <Menu id="app-user-menu" ref="userMenu" :model="userMenuItems" popup />
      </div>
    </header>
    <nav class="app-sidebar" aria-label="메뉴">
      <section v-for="section in MENU" :key="section.group" class="app-menu-group">
        <h2 class="app-menu-label">{{ section.group }}</h2>
        <div class="app-menu-items">
          <RouterLink
            v-for="item in section.items"
            :key="item.label"
            :to="linkOf(item)"
            :class="['app-menu-item', { 'is-active': isActive(item) }]"
          >
            <span>{{ item.label }}</span>
            <span v-if="item.badge && badges[item.badge]" class="app-menu-badge tabular-nums">
              {{ badges[item.badge] }}
            </span>
          </RouterLink>
        </div>
      </section>
    </nav>
    <main class="app-main">
      <div class="app-content">
        <RouterView />
      </div>
    </main>
  </div>
</template>

<style scoped>
.app-layout {
  display: grid;
  grid-template-columns: 240px 1fr;
  grid-template-rows: 52px 1fr;
  min-width: 1280px;
  min-height: 100vh;
}

.app-topbar {
  grid-column: 1 / -1;
  display: flex;
  align-items: center;
  gap: 24px;
  padding: 0 28px 0 20px;
  border-bottom: 1px solid var(--p-pms-line-section);
}

.app-brand {
  font-size: 15px;
  font-weight: 600;
  color: var(--p-pms-strong);
  text-decoration: none;
}

.app-business-date {
  padding: 4px 10px;
  border: 1px solid var(--p-pms-line-section);
  border-radius: 4px;
  background: var(--p-pms-subtle);
  font-size: 13px;
  color: var(--p-pms-text);
}

.app-user {
  margin-left: auto;
}

.app-sidebar {
  display: flex;
  flex-direction: column;
  gap: 18px;
  padding: 16px 12px;
  border-right: 1px solid var(--p-pms-line-section);
  background: var(--p-pms-subtle);
}

.app-menu-label {
  display: flex;
  align-items: center;
  gap: 8px;
  height: 22px;
  margin: 0 0 6px;
  padding: 0 4px;
  font-size: 12px;
  font-weight: 700;
  color: var(--p-pms-strong);
}

.app-menu-label::after {
  content: '';
  flex: 1;
  height: 1px;
  background: var(--p-pms-line-head);
}

.app-menu-items {
  display: flex;
  flex-direction: column;
  gap: 2px;
  margin-left: 8px;
  padding-left: 8px;
  border-left: 1px solid var(--p-pms-line-head);
}

.app-menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 30px;
  padding: 0 10px;
  border-radius: 5px;
  font-size: 14px;
  color: var(--p-pms-text);
  text-decoration: none;
}

.app-menu-item:hover {
  background: var(--p-pms-line-row);
}

.app-menu-item.is-active {
  background: var(--p-primary-color);
  color: var(--p-primary-contrast-color);
  font-weight: 600;
}

.app-menu-badge {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.app-menu-item.is-active .app-menu-badge {
  color: inherit;
  font-weight: 600;
}

.app-main {
  padding: 24px 28px;
  min-width: 0;
}

.app-content {
  max-width: 1480px;
  margin: 0 auto;
}
</style>
