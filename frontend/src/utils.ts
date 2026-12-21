export const money = (v: any) => '¥' + Number(v || 0).toFixed(2)
export const listOf = <T = any>(d: any): T[] => Array.isArray(d) ? d : (d?.records || d?.list || d?.items || [])
export const arrOf = (v: any): string[] => Array.isArray(v) ? v : (typeof v === 'string' && v ? v.split(/[,，、]/).map((s: string) => s.trim()).filter(Boolean) : [])
export const diningMap: Record<string, string> = { DINE_IN: '堂食', TAKEAWAY: '到店自提' }
export const roomStatusMap: Record<string, string> = { ORDERING: '拼单进行中', LOCKING: '结算锁定中', SUBMITTED: '已提交订单', CANCELLED: '已取消', EXPIRED: '已过期' }
export const proposalMap: Record<string, string> = { VOTING: '投票中', PASSED: '已通过', REJECTED: '未通过' }
export const splitMap: Record<string, string> = { PERSONAL: '按个人消费', EQUAL: '全员均摊', CUSTOM: '自定义金额' }
export const payMap: Record<string, string> = { UNPAID: '待支付', PARTIAL: '部分支付', PAID: '已支付', CLOSED: '已关闭', MERCHANT_TIMEOUT: '商家接单超时' }
export const fulfillMap: Record<string, string> = { WAITING: '待接单', COOKING: '制作中', COMPLETED: '已完成', REJECTED: '已拒绝' }
export const afterTypeMap: Record<string, string> = { MISSING: '少送', WRONG: '错送', QUALITY: '餐品质量', OTHER: '其他' }
export const afterStatusMap: Record<string, string> = { PENDING: '待处理', PROCESSING: '处理中', DONE: '已完成', REJECTED: '已拒绝' }
export const tasteMap: Record<string, string> = { LIGHT: '清淡', MILD: '微辣', MEDIUM: '中辣', HOT: '重辣', ANY: '不限' }
export const roleMap: Record<string, string> = { USER: '普通用户', MERCHANT: '商家', ADMIN: '管理员' }
export const tagType = (s: string): any => ({ PAID: 'success', COMPLETED: 'success', PASSED: 'success', DONE: 'success', ORDERING: 'success', UNPAID: 'warning', WAITING: 'warning', VOTING: 'warning', PENDING: 'warning', PARTIAL: 'warning', PROCESSING: 'primary', COOKING: 'primary', LOCKING: 'primary', SUBMITTED: 'primary', REJECTED: 'danger', CANCELLED: 'danger', CLOSED: 'danger', EXPIRED: 'info', MERCHANT_TIMEOUT: 'danger' } as any)[s] || 'info'
export function countdownText(target?: string, now = Date.now()): string {
  if (!target) return '—'
  const diff = new Date(String(target).replace(' ', 'T')).getTime() - now
  if (isNaN(diff)) return target
  if (diff <= 0) return '已截止'
  const s = Math.floor(diff / 1000), h = Math.floor(s / 3600), m = Math.floor(s % 3600 / 60), sec = s % 60
  return h > 0 ? `${h}小时${m}分${sec}秒` : `${m}分${sec}秒`
}
export const orderTotal = (o: any) => Number(o?.payableTotal ?? o?.totalAmount ?? o?.amount ?? 0)
export const copyText = async (t: string) => { try { await navigator.clipboard.writeText(t); return true } catch { const i = document.createElement('textarea'); i.value = t; document.body.appendChild(i); i.select(); document.execCommand('copy'); i.remove(); return true } }
