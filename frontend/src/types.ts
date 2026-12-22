export type Role = 'USER' | 'MERCHANT' | 'ADMIN'
export type DiningType = 'DINE_IN' | 'TAKEAWAY'
export type RoomStatus = 'ORDERING' | 'LOCKING' | 'SUBMITTED' | 'CANCELLED' | 'EXPIRED'
export type ProposalStatus = 'VOTING' | 'PASSED' | 'REJECTED'
export type SplitType = 'PERSONAL' | 'EQUAL' | 'CUSTOM'
export type PayStatus = 'UNPAID' | 'PARTIAL' | 'PAID' | 'CLOSED' | 'MERCHANT_TIMEOUT'
export type FulfillStatus = 'WAITING' | 'COOKING' | 'COMPLETED' | 'REJECTED'
export type Taste = 'LIGHT' | 'MILD' | 'MEDIUM' | 'HOT' | 'ANY'

export interface User { id: number; username: string; nickname?: string; role: Role; phone?: string; avatar?: string; taste?: Taste; avoidTags?: string[] | string; allergyTags?: string[] | string; prefRemark?: string; enabled?: boolean; status?: any; merchantId?: number }
export interface Merchant { id: number; name: string; intro?: string; phone?: string; open: boolean; packagingFee: number; diningTypes: DiningType[] | string; address?: string; ownerId?: number; enabled?: boolean }
export interface Category { id: number; name: string; sort?: number }
export interface Spec { id?: number; name: string; price: number }
export interface Dish { id: number; categoryId: number; name: string; description?: string; tags?: string[] | string; onSale: boolean; stockEnabled?: boolean; stock?: number; specs: Spec[]; image?: string }
export interface Menu { categories: Category[]; dishes: Dish[] }
export interface Announcement { id: number; title: string; content: string; createdAt?: string }
export interface Room { id: number; name: string; merchantId: number; merchantName?: string; diningType: DiningType; plannedCount: number; budget: number; deadline: string; status: RoomStatus; inviteCode: string; ownerId: number; createdAt?: string; orderId?: number }
export interface Member { userId: number; username: string; nickname?: string; owner: boolean; joinTime?: string; personalTotal: number; hasOrdered: boolean; publicShare: boolean }
export interface CartItem { id: number; dishId: number; dishName: string; specId: number; specName: string; price: number; priceChanged?: boolean; quantity: number; remark?: string; version: number; ownerId?: number; publicItem?: boolean }
export interface Proposal { id: number; proposerId: number; proposerName: string; dishId: number; dishName: string; specId: number; specName: string; price: number; quantity: number; status: ProposalStatus; deadline: string; voterCount: number; supportCount: number; opposeCount: number; myVote: boolean | null }
export interface RoomDetail { room: Room; members: Member[]; myCart: CartItem[]; publicCart: CartItem[]; proposals: Proposal[]; budget: { total: number; used: number; remaining: number; overBudget: boolean; perCapita: number }; orderId?: number }
export interface CheckoutMember { userId: number; nickname: string; personalTotal: number; publicShareAmount: number; packagingShare: number; estimatedPay: number }
export interface CheckoutPreview { itemsTotal: number; publicTotal: number; packagingFee: number; discount: number; payableTotal: number; budget: number; overBudget: boolean; priceChanges: { dishName: string; oldPrice: number; newPrice: number }[]; members: CheckoutMember[] }
export interface Order { id: number; orderNo?: string; roomId?: number; merchantId?: number; merchantName?: string; diningType?: DiningType; splitType?: SplitType; totalAmount?: number; payableTotal?: number; itemsTotal?: number; packagingFee?: number; discount?: number; payStatus: PayStatus; fulfillStatus: FulfillStatus; createdAt?: string; payDeadline?: string; rejectReason?: string }
export interface OrderItem { id: number; dishId?: number; dishName: string; specName?: string; price: number; quantity: number; subtotal?: number; ownerId?: number; ownerName?: string; nickname?: string; publicItem?: boolean; remark?: string }
export interface Share { userId: number; nickname: string; amount: number; discountAmount?: number; tailAmount?: number; payStatus: 'UNPAID' | 'PAID'; payerId?: number | null; payerNickname?: string | null; paidByOther?: boolean }
export interface OrderDetail { order: Order; items: OrderItem[]; shares: Share[]; myShare?: Share | null }
export interface AfterSale { id: number; orderId: number; orderItemId?: number; dishName?: string; type: string; description: string; status: string; opinion?: string; createdAt?: string; images?: string[] }
export interface NotificationItem { id: number; title: string; content: string; read?: boolean; isRead?: boolean; createdAt?: string }
export interface Page<T> { records: T[]; total: number; page: number; size: number }
export interface RoomNameResult { names: string[]; source: 'llm' | 'rule'; extraRequirement?: string }
