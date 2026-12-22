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

const MENU = [
  {
    group: '운영',
    items: [
      { label: '프론트', to: '/front' },
      { label: '예약', to: '/reservations', match: ['/reservations', '/guests'] },
      { label: '객실·청소', to: '/rooms/status', match: ['/rooms', '/housekeeping'] },
    ],
  },
  {
    group: '판매',
    items: [{ label: '요금·재고', to: '/inventory', match: ['/inventory', '/products'] }],
  },
  {
    group: '제안·비서',
    items: [
      { label: '승인함', to: '/proposals', badge: 'proposals' },
      { label: '비서', to: '/assistant' },
    ],
  },
  {
    group: '마감·설정',
    items: [
      { label: '일 마감', to: '/night-audit' },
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
const badges = computed(() => ({ proposals: proposals.proposedCount }))
const userMenu = ref(null)

const userMenuItems = computed(() => [
  {
    label: `${auth.user?.name} (${ROLE_LABEL[auth.user?.role] ?? ''})`,
    items: [{ label: '로그아웃', icon: 'pi pi-sign-out', command: logout }],
  },
])

function isActive(item) {
  return [item.match ?? item.to]
    .flat()
    .some((base) => route.path === base || route.path.startsWith(`${base}/`))
}

const BADGE_REFRESH_MS = 30_000
let badgeTimer = null

// 배지: 화면 전환과 30초 주기(D-42). 실패해도 화면은 그대로
function refreshBadges() {
  proposals.refresh().catch(() => {})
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
        v-tooltip.bottom="'영업일은 일 마감을 실행해야 넘어갑니다'"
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
    <nav class="app-sidebar">
      <section v-for="section in MENU" :key="section.group" class="app-menu-group">
        <h2 class="app-menu-label">{{ section.group }}</h2>
        <RouterLink
          v-for="item in section.items"
          :key="item.to"
          :to="item.to"
          :class="['app-menu-item', { 'is-active': isActive(item) }]"
        >
          <span>{{ item.label }}</span>
          <span v-if="item.badge && badges[item.badge]" class="app-menu-badge tabular-nums">
            {{ badges[item.badge] }}
          </span>
        </RouterLink>
      </section>
    </nav>
    <main class="app-main">
      <RouterView />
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
  font-size: 13px;
  color: var(--p-pms-text);
}

.app-user {
  margin-left: auto;
}

.app-sidebar {
  display: flex;
  flex-direction: column;
  gap: 16px;
  padding: 16px 12px;
  border-right: 1px solid var(--p-pms-line-section);
}

.app-menu-group {
  display: flex;
  flex-direction: column;
  gap: 2px;
}

.app-menu-label {
  margin: 0 0 4px;
  padding: 0 8px;
  font-size: 12px;
  font-weight: 600;
  color: var(--p-pms-muted);
}

.app-menu-item {
  display: flex;
  align-items: center;
  justify-content: space-between;
  height: 32px;
  padding: 0 8px;
  border-radius: 4px;
  font-size: 14px;
  color: var(--p-pms-text);
  text-decoration: none;
}

.app-menu-item:hover {
  background: var(--p-pms-subtle);
}

.app-menu-item.is-active {
  background: var(--p-pms-line-row);
  color: var(--p-pms-strong);
  font-weight: 600;
}

.app-menu-badge {
  font-size: 12px;
  color: var(--p-pms-muted);
}

.app-main {
  padding: 24px 28px;
  min-width: 0;
}
</style>
