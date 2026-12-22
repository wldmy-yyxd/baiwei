import { createRouter, createWebHistory } from 'vue-router'

const router = createRouter({
  history: createWebHistory(),
  routes: [
    { path: '/', component: () => import('./views/Home.vue') },
    { path: '/merchants/:id', component: () => import('./views/MerchantDetail.vue') },
    { path: '/login', component: () => import('./views/Login.vue') },
    { path: '/register', component: () => import('./views/Register.vue') },
    { path: '/profile', component: () => import('./views/Profile.vue'), meta: { auth: true } },
    { path: '/rooms', component: () => import('./views/Rooms.vue'), meta: { auth: true } },
    { path: '/rooms/:id', component: () => import('./views/RoomDetail.vue'), meta: { auth: true } },
    { path: '/rooms/:id/checkout', component: () => import('./views/Checkout.vue'), meta: { auth: true } },
    { path: '/orders', component: () => import('./views/Orders.vue'), meta: { auth: true } },
    { path: '/orders/:id', component: () => import('./views/OrderDetail.vue'), meta: { auth: true } },
    { path: '/ai', component: () => import('./views/Ai.vue'), meta: { auth: true } },
    { path: '/merchant', component: () => import('./views/MerchantAdmin.vue'), meta: { auth: true, role: 'MERCHANT' } },
    { path: '/admin', component: () => import('./views/Admin.vue'), meta: { auth: true, role: 'ADMIN' } },
    { path: '/:pathMatch(.*)*', redirect: '/' },
  ],
  scrollBehavior: () => ({ top: 0 }),
})
router.beforeEach(to => {
  const token = localStorage.getItem('bw_token')
  let user: any = null
  try { user = JSON.parse(localStorage.getItem('bw_user') || 'null') }
  catch { localStorage.removeItem('bw_token'); localStorage.removeItem('bw_user') }
  if (to.meta.auth && !token) return { path: '/login', query: { redirect: to.fullPath } }
  if (to.meta.role && user?.role !== to.meta.role) return '/'
  if ((to.path === '/login' || to.path === '/register') && token) return '/'
})
export default router
