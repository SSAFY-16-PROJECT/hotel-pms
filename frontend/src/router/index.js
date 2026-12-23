import { createRouter, createWebHistory } from 'vue-router'
import { notifyWarn } from '@/common/notify'
import { useAuthStore } from '@/stores/auth'

const devRoutes = import.meta.env.DEV
  ? [{ path: 'styleguide', component: () => import('@/views/StyleguideView.vue') }]
  : []

const router = createRouter({
  history: createWebHistory(),
  routes: [
    {
      path: '/login',
      component: () => import('@/views/LoginView.vue'),
      meta: { public: true },
    },
    {
      path: '/hk',
      component: () => import('@/views/hk/HkTaskView.vue'),
      meta: { roles: ['HOUSEKEEPING'] },
    },
    {
      path: '/hk/:pathMatch(.*)*',
      redirect: '/hk',
    },
    {
      path: '/',
      component: () => import('@/common/components/AppLayout.vue'),
      meta: { roles: ['ADMIN'] },
      children: [
        { path: '', redirect: () => useAuthStore().firstPage },
        { path: 'front', component: () => import('@/views/frontdesk/FrontDeskView.vue') },
        { path: 'rooms/status', component: () => import('@/views/rooms/RoomStatusView.vue') },
        { path: 'rooms', component: () => import('@/views/rooms/RoomManageView.vue') },
        {
          path: 'housekeeping/tasks',
          component: () => import('@/views/housekeeping/HousekeepingTaskView.vue'),
        },
        { path: 'inventory', component: () => import('@/views/inventory/InventoryView.vue') },
        { path: 'products', component: () => import('@/views/products/ProductView.vue') },
        {
          path: 'reservations',
          component: () => import('@/views/reservations/ReservationListView.vue'),
        },
        {
          path: 'reservations/new',
          component: () => import('@/views/reservations/ReservationNewView.vue'),
        },
        {
          path: 'reservations/:key',
          component: () => import('@/views/reservations/ReservationDetailView.vue'),
        },
        { path: 'guests', component: () => import('@/views/guests/GuestListView.vue') },
        { path: 'guests/:id', component: () => import('@/views/guests/GuestDetailView.vue') },
        { path: 'proposals', component: () => import('@/views/proposals/ProposalInboxView.vue') },
        { path: 'assistant', component: () => import('@/views/assistant/AssistantView.vue') },
        { path: 'night-audit', component: () => import('@/views/nightaudit/NightAuditView.vue') },
        { path: 'stats', component: () => import('@/views/stats/StatsView.vue') },
        {
          path: 'settings',
          component: () => import('@/views/settings/SettingsView.vue'),
          children: [
            { path: '', redirect: '/settings/hotel' },
            { path: 'hotel', component: () => import('@/views/settings/SettingsHotelView.vue') },
            { path: 'users', component: () => import('@/views/settings/SettingsUsersView.vue') },
            { path: 'audit', component: () => import('@/views/settings/SettingsAuditView.vue') },
          ],
        },
        ...devRoutes,
        { path: ':pathMatch(.*)*', component: () => import('@/views/NotFoundView.vue') },
      ],
    },
  ],
})

router.beforeEach(async (to) => {
  const auth = useAuthStore()
  await auth.load()

  if (to.meta.public) {
    if (auth.user && auth.leaving) {
      await auth.logout().catch(() => {})
    }
    return auth.user ? auth.firstPage : true
  }
  if (!auth.user) {
    return { path: '/login', query: { redirect: to.fullPath } }
  }

  const roles = to.matched.flatMap((record) => record.meta.roles ?? [])
  if (auth.user.role !== 'ADMIN' && roles.length > 0 && !roles.includes(auth.user.role)) {
    notifyWarn('권한이 없는 화면입니다')
    return auth.firstPage
  }
  return true
})

export default router
