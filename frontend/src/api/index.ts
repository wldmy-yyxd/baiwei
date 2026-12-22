import http from './http'
export { default as http } from './http'

// 账户
export const authApi = {
  register: (d: any) => http.post('/auth/register', d),
  login: (d: any) => http.post('/auth/login', d),
  logout: () => http.post('/auth/logout'),
  me: () => http.get('/auth/me'),
  updateProfile: (d: any) => http.put('/users/me/profile', d),
  cancel: () => http.post('/users/me/cancel'),
}
// 公开浏览
export const publicApi = {
  merchants: (keyword = '') => http.get('/merchants', { params: keyword ? { keyword } : {} }),
  merchant: (id: any) => http.get(`/merchants/${id}`),
  menu: (id: any) => http.get(`/merchants/${id}/menu`),
  announcements: () => http.get('/announcements'),
}
// 房间 / 购物车 / 投票 / 结算
export const roomApi = {
  create: (d: any) => http.post('/rooms', d),
  mine: () => http.get('/rooms/mine'),
  join: (inviteCode: string) => http.post('/rooms/join', { inviteCode }),
  detail: (id: any) => http.get(`/rooms/${id}`),
  settings: (id: any, d: any) => http.put(`/rooms/${id}/settings`, d),
  resetInvite: (id: any) => http.post(`/rooms/${id}/reset-invite`),
  leave: (id: any) => http.post(`/rooms/${id}/leave`),
  removeMember: (id: any, userId: number) => http.post(`/rooms/${id}/remove-member`, { userId }),
  transferOwner: (id: any, userId: number) => http.post(`/rooms/${id}/transfer-owner`, { userId }),
  cancel: (id: any) => http.post(`/rooms/${id}/cancel`),
  publicShare: (id: any, participate: boolean) => http.post(`/rooms/${id}/public-share`, { participate }),
  addCart: (id: any, d: any) => http.post(`/rooms/${id}/cart/items`, d),
  updateCart: (id: any, itemId: number, d: any) => http.put(`/rooms/${id}/cart/items/${itemId}`, d),
  deleteCart: (id: any, itemId: number, version: number) => http.delete(`/rooms/${id}/cart/items/${itemId}`, { params: { version } }),
  propose: (id: any, d: any) => http.post(`/rooms/${id}/proposals`, d),
  vote: (id: any, pid: number, support: boolean | null) => http.post(`/rooms/${id}/proposals/${pid}/vote`, { support }),
  checkoutPreview: (id: any) => http.get(`/rooms/${id}/checkout-preview`),
  lock: (id: any, d: any) => http.post(`/rooms/${id}/lock`, d),
}
// 订单 / 售后
export const orderApi = {
  mine: () => http.get('/orders/mine'),
  detail: (id: any) => http.get(`/orders/${id}`),
  pay: (id: any, idempotencyKey: string) => http.post(`/orders/${id}/pay`, { idempotencyKey }),
  payFor: (id: any, targetUserId: number, idempotencyKey: string) =>
    http.post(`/orders/${id}/pay-for`, { targetUserId, idempotencyKey }),
  payAll: (id: any, idempotencyKey: string) => http.post(`/orders/${id}/pay-all`, { idempotencyKey }),
  afterSale: (id: any, form: FormData) => http.post(`/orders/${id}/after-sales`, form, { headers: { 'Content-Type': 'multipart/form-data' } }),
  myAfterSales: () => http.get('/after-sales/mine'),
}
// AI / 通知
export const aiApi = {
  chat: (message: string, roomId?: number) => http.post('/ai/chat', roomId ? { message, roomId } : { message }),
  recommend: (roomId: number, extraRequirement = '') => http.post('/ai/recommend', { roomId, extraRequirement }),
  recommendMerchant: (d: { merchantId: number; people: number; budget: number; preferences: string[]; extraRequirement?: string }) => http.post('/ai/recommend-merchant', d),
  roomNames: (d: { merchantId: number; plannedCount: number; diningType: string; extraRequirement?: string }) => http.post('/ai/room-names', d),
  recommendPublic: (roomId: number, extraRequirement = '') => http.post('/ai/recommend-public', { roomId, extraRequirement }),
  checkoutAdvice: (roomId: number, splitType: string, extraRequirement = '') => http.post('/ai/checkout-advice', { roomId, splitType, extraRequirement }),
  orderAdvice: (orderId: number, question: string, extraRequirement = '') => http.post('/ai/order-advice', { orderId, question, extraRequirement }),
  history: () => http.get('/ai/history'),
  clearHistory: () => http.delete('/ai/history'),
}
export const notifyApi = {
  list: () => http.get('/notifications'),
  read: (id: number) => http.post(`/notifications/${id}/read`),
}
// 商家后台
export const merchantApi = {
  profile: () => http.get('/merchant/profile'),
  updateProfile: (d: any) => http.put('/merchant/profile', d),
  categories: () => http.get('/merchant/categories'),
  createCategory: (d: any) => http.post('/merchant/categories', d),
  updateCategory: (id: number, d: any) => http.put(`/merchant/categories/${id}`, d),
  deleteCategory: (id: number) => http.delete(`/merchant/categories/${id}`),
  dishes: () => http.get('/merchant/dishes'),
  createDish: (d: any) => http.post('/merchant/dishes', d),
  updateDish: (id: number, d: any) => http.put(`/merchant/dishes/${id}`, d),
  deleteDish: (id: number) => http.delete(`/merchant/dishes/${id}`),
  toggleSale: (id: number) => http.post(`/merchant/dishes/${id}/toggle-sale`),
  orders: () => http.get('/merchant/orders'),
  order: (id: number) => http.get(`/merchant/orders/${id}`),
  accept: (id: number) => http.post(`/merchant/orders/${id}/accept`),
  reject: (id: number, reason: string) => http.post(`/merchant/orders/${id}/reject`, { reason }),
  complete: (id: number) => http.post(`/merchant/orders/${id}/complete`),
  afterSales: () => http.get('/merchant/after-sales'),
  handleAfterSale: (id: number, d: any) => http.post(`/merchant/after-sales/${id}/handle`, d),
}
// 管理员
export const adminApi = {
  stats: () => http.get('/admin/stats'),
  users: (keyword = '') => http.get('/admin/users', { params: keyword ? { keyword } : {} }),
  toggleUser: (id: number) => http.post(`/admin/users/${id}/toggle`),
  merchants: () => http.get('/admin/merchants'),
  createMerchant: (d: any) => http.post('/admin/merchants', d),
  toggleMerchant: (id: number) => http.post(`/admin/merchants/${id}/toggle`),
  announcements: () => http.get('/admin/announcements'),
  createAnnouncement: (d: any) => http.post('/admin/announcements', d),
  updateAnnouncement: (id: number, d: any) => http.put(`/admin/announcements/${id}`, d),
  deleteAnnouncement: (id: number) => http.delete(`/admin/announcements/${id}`),
  helpDocs: () => http.get('/admin/help-docs'),
  createHelpDoc: (d: any) => http.post('/admin/help-docs', d),
  updateHelpDoc: (id: number, d: any) => http.put(`/admin/help-docs/${id}`, d),
  deleteHelpDoc: (id: number) => http.delete(`/admin/help-docs/${id}`),
  auditLogs: () => http.get('/admin/audit-logs'),
  afterSales: () => http.get('/admin/after-sales'),
  handleAfterSale: (id: number, d: any) => http.post(`/admin/after-sales/${id}/handle`, d),
}
