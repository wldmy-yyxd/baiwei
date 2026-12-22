<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { roomApi, publicApi } from '../api'
import { money, diningMap, roomStatusMap, proposalMap, tagType, countdownText, copyText } from '../utils'
import { useUserStore } from '../stores/user'
import DishCard from '../components/DishCard.vue'
import AiDishAssistant from '../components/AiDishAssistant.vue'

const route = useRoute(); const router = useRouter(); const store = useUserStore()
const id = route.params.id as string
const detail = ref<any>(null); const categories = ref<any[]>([]); const dishes = ref<any[]>([])
const activeCat = ref<any>('all'); const now = ref(Date.now()); const wsState = ref('连接中')
const settingsVisible = ref(false); const settings = ref<any>({})
const aiPublicRef = ref<any>(null); const aiTableRef = ref<any>(null)
let ws: WebSocket | null = null; let timer: any = null; let reconnect: any = null; let closed = false

const room = computed(() => detail.value?.room)
const members = computed(() => detail.value?.members || [])
const isOwner = computed(() => room.value?.ownerId === store.user?.id || members.value.find((m: any) => m.userId === store.user?.id)?.owner)
const me = computed(() => members.value.find((m: any) => m.userId === store.user?.id))
const budget = computed(() => detail.value?.budget || { total: room.value?.budget || 0, used: 0, remaining: 0, overBudget: false, perCapita: 0 })
const budgetPct = computed(() => budget.value.total ? Math.min(100, Math.round(budget.value.used / budget.value.total * 100)) : 0)
const shownDishes = computed(() => activeCat.value === 'all' ? dishes.value : dishes.value.filter(d => d.categoryId === activeCat.value))
const myCartTotal = computed(() => (detail.value?.myCart || []).reduce((s: number, i: any) => s + i.price * i.quantity, 0))
const publicTotal = computed(() => (detail.value?.publicCart || []).reduce((s: number, i: any) => s + i.price * i.quantity, 0))
const ordering = computed(() => room.value?.status === 'ORDERING')

async function load() {
  detail.value = await roomApi.detail(id)
  if (!dishes.value.length && room.value?.merchantId) {
    const menu: any = await publicApi.menu(room.value.merchantId)
    categories.value = menu.categories || []; dishes.value = menu.dishes || []
  }
}
function connectWs() {
  const proto = location.protocol === 'https:' ? 'wss' : 'ws'
  ws = new WebSocket(`${proto}://${location.host}/ws/rooms/${id}?token=${encodeURIComponent(store.token)}`)
  ws.onopen = () => { wsState.value = '已连接'; load().catch(() => {}) }
  ws.onmessage = () => { load().catch(() => {}) }
  ws.onclose = () => { wsState.value = '已断开，重连中'; if (!closed) reconnect = setTimeout(connectWs, 3000) }
  ws.onerror = () => ws?.close()
}
onMounted(async () => { await load(); connectWs(); timer = setInterval(() => now.value = Date.now(), 1000) })
onBeforeUnmount(() => { closed = true; clearInterval(timer); clearTimeout(reconnect); ws?.close() })

async function act(fn: () => Promise<any>, msg?: string) { await fn(); if (msg) ElMessage.success(msg); await load() }
const copyInvite = async () => { await copyText(room.value.inviteCode); ElMessage.success('邀请码已复制，快发给好友') }
const addCart = (dish: any, spec: any) => act(() => roomApi.addCart(id, { dishId: dish.id, specId: spec.id, quantity: 1 }), `已加入：${dish.name}`)
const propose = (dish: any, spec: any) => act(() => roomApi.propose(id, { dishId: dish.id, specId: spec.id, quantity: 1 }), '公共提议已发起，等待成员投票')
const changeQty = (item: any, q: number) => q < 1 ? removeItem(item) : act(() => roomApi.updateCart(id, item.id, { quantity: q, remark: item.remark || '', version: item.version }))
const saveRemark = (item: any) => act(() => roomApi.updateCart(id, item.id, { quantity: item.quantity, remark: item.remark || '', version: item.version }), '备注已保存')
const removeItem = (item: any) => act(() => roomApi.deleteCart(id, item.id, item.version), '已删除')
const vote = (p: any, support: boolean | null) => act(() => roomApi.vote(id, p.id, support), support === null ? '已撤票' : support ? '已支持' : '已反对')
const toggleShare = (v: boolean) => act(() => roomApi.publicShare(id, v), v ? '已参与公共菜分摊' : '已退出公共菜分摊')
async function confirmDo(text: string, fn: () => Promise<any>, after?: () => void) {
  await ElMessageBox.confirm(text, '请确认', { type: 'warning' }); await fn(); ElMessage.success('操作成功')
  if (after) after(); else await load()
}
const leave = () => confirmDo('确定退出该房间吗？你的个人购物车将被清空。', () => roomApi.leave(id), () => router.push('/rooms'))
const cancelRoom = () => confirmDo('确定取消该房间吗？所有成员将无法继续点餐。', () => roomApi.cancel(id), () => router.push('/rooms'))
const resetInvite = () => confirmDo('重置后旧邀请码失效（仅可重置一次），确定吗？', () => roomApi.resetInvite(id))
const removeMember = (m: any) => confirmDo(`确定移除成员「${m.nickname || m.username}」吗？`, () => roomApi.removeMember(id, m.userId))
const transfer = (m: any) => confirmDo(`确定将发起人转交给「${m.nickname || m.username}」吗？`, () => roomApi.transferOwner(id, m.userId))
function openSettings() { settings.value = { budget: room.value.budget, deadline: room.value.deadline }; settingsVisible.value = true }
async function saveSettings() { await roomApi.settings(id, settings.value); settingsVisible.value = false; ElMessage.success('房间设置已更新'); await load() }
const aiAdd = async (it: any, done?: () => void) => { try { await act(() => roomApi.addCart(id, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 }), `已加入：${it.dishName}`) } catch {} finally { done?.() } }
const aiPropose = async (it: any, done?: () => void) => { try { await act(() => roomApi.propose(id, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 }), '公共提议已发起，等待成员投票') } catch {} finally { done?.() } }
async function aiAddAll(items: any[], done?: () => void) {
  try {
    for (const it of items) await roomApi.addCart(id, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 })
    ElMessage.success('整桌已加入我的购物车'); await load()
  } catch {} finally { done?.() }
}
async function aiProposeAll(items: any[], done?: () => void) {
  try {
    for (const it of items) await roomApi.propose(id, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 })
    ElMessage.success('已全部发起公共投票'); await load()
  } catch {} finally { done?.() }
}
</script>
<template>
  <main class="page" v-if="room">
    <!-- 房间信息头 -->
    <section class="card head">
      <div class="spread">
        <div>
          <h1 style="font-size:26px">{{ room.name }}
            <el-tag :type="tagType(room.status)">{{ roomStatusMap[room.status] || room.status }}</el-tag>
            <el-tag size="small" :type="wsState === '已连接' ? 'success' : 'warning'" effect="plain">实时同步：{{ wsState }}</el-tag>
          </h1>
          <div class="muted">{{ room.merchantName || ('商家 #' + room.merchantId) }} · {{ diningMap[room.diningType] }} · 计划 {{ room.plannedCount }} 人 · 当前 {{ members.length }} 人</div>
          <div style="margin-top:8px">邀请码 <b class="code">{{ room.inviteCode }}</b>
            <el-button size="small" type="primary" plain @click="copyInvite">复制邀请码</el-button>
            <span class="muted" style="margin-left:12px">点餐截止：{{ room.deadline }}（剩余 <b style="color:#C0392B">{{ countdownText(room.deadline, now) }}</b>）</span>
          </div>
        </div>
        <div class="row">
          <el-button type="primary" :disabled="!ordering" @click="aiPublicRef?.open()">🤖 AI 推荐公共菜</el-button>
          <el-button :disabled="!ordering" @click="aiTableRef?.open()">🤖 AI 配一整桌</el-button>
          <el-button v-if="detail.orderId" type="success" @click="router.push(`/orders/${detail.orderId}`)">查看订单</el-button>
          <el-button v-if="isOwner && ordering" type="primary" size="large" @click="router.push(`/rooms/${id}/checkout`)">锁定结算 →</el-button>
        </div>
      </div>
      <div style="margin-top:16px">
        <div class="spread"><span>预算进度：已用 <b>{{ money(budget.used) }}</b> / 总预算 {{ money(budget.total) }}（人均 {{ money(budget.perCapita) }}）</span>
          <span :style="{ color: budget.overBudget ? '#C0392B' : '#67C23A', fontWeight: 700 }">{{ budget.overBudget ? '⚠ 已超预算 ' + money(-budget.remaining) : '剩余 ' + money(budget.remaining) }}</span></div>
        <el-progress :percentage="budgetPct" :status="budget.overBudget ? 'exception' : budgetPct > 85 ? 'warning' : 'success'" :stroke-width="14" style="margin-top:6px" />
        <el-alert v-if="budget.overBudget" type="error" :closable="false" show-icon style="margin-top:10px" title="当前点餐金额已超过房间预算，结算时需发起人确认超预算。" />
      </div>
      <div class="row" style="margin-top:14px">
        <template v-if="isOwner && ordering">
          <el-button size="small" @click="openSettings">修改预算/截止</el-button>
          <el-button size="small" @click="resetInvite">重置邀请码</el-button>
          <el-button size="small" type="danger" plain @click="cancelRoom">取消房间</el-button>
        </template>
        <el-button v-if="!isOwner && ordering" size="small" type="danger" plain @click="leave">退出房间</el-button>
        <span class="muted">公共菜分摊：</span>
        <el-switch :model-value="!!me?.publicShare" :disabled="!ordering" active-text="参与分摊" inactive-text="不参与" @change="toggleShare" />
      </div>
      <!-- 成员 -->
      <div class="members">
        <div v-for="m in members" :key="m.userId" class="member">
          <el-avatar :size="36" style="background:#D35400">{{ (m.nickname || m.username || '?')[0] }}</el-avatar>
          <div style="flex:1;min-width:0">
            <div><b>{{ m.nickname || m.username }}</b> <el-tag v-if="m.owner" size="small" type="warning">发起人</el-tag>
              <el-tag v-if="m.userId === store.user?.id" size="small">我</el-tag></div>
            <div class="muted">个人消费 {{ money(m.personalTotal) }} · {{ m.hasOrdered ? '✅ 已点餐' : '⏳ 未点餐' }} · {{ m.publicShare ? '参与公共分摊' : '不参与公共分摊' }}</div>
          </div>
          <template v-if="isOwner && ordering && m.userId !== store.user?.id">
            <el-button size="small" text type="primary" @click="transfer(m)">转交发起人</el-button>
            <el-button size="small" text type="danger" @click="removeMember(m)">移除</el-button>
          </template>
        </div>
      </div>
    </section>

    <div class="layout">
      <!-- 左侧菜单 -->
      <section>
        <div class="row" style="margin-bottom:12px">
          <el-button :type="activeCat === 'all' ? 'primary' : ''" round @click="activeCat = 'all'">全部</el-button>
          <el-button v-for="c in categories" :key="c.id" :type="activeCat === c.id ? 'primary' : ''" round @click="activeCat = c.id">{{ c.name }}</el-button>
        </div>
        <div class="grid" style="grid-template-columns:repeat(auto-fill,minmax(250px,1fr))">
          <DishCard v-for="d in shownDishes" :key="d.id" :dish="d" :actions="ordering" @add="addCart" @propose="propose" />
        </div>
        <el-empty v-if="!shownDishes.length" description="菜单加载中或暂无菜品" />
      </section>

      <!-- 右侧：购物车 + 提议 -->
      <aside class="side">
        <div class="card">
          <div class="spread"><h3>🛒 我的购物车</h3><span class="price">{{ money(myCartTotal) }}</span></div>
          <el-empty v-if="!detail.myCart?.length" description="还没点菜，从左侧菜单加入吧" :image-size="60" />
          <div v-for="i in detail.myCart" :key="i.id" class="cart-item">
            <div class="spread"><b>{{ i.dishName }}</b><span class="muted">{{ i.specName }} · {{ money(i.price) }}</span></div>
            <el-alert v-if="i.priceChanged" type="warning" :closable="false" title="该菜品价格已变更，请确认最新价格" style="margin:6px 0" />
            <div class="row" style="margin-top:6px">
              <el-input-number :model-value="i.quantity" size="small" :min="0" :max="99" :disabled="!ordering" @change="(q: number) => changeQty(i, q)" />
              <el-input v-model="i.remark" size="small" placeholder="备注：少辣" style="flex:1;min-width:90px" :disabled="!ordering" @change="saveRemark(i)" />
              <el-button size="small" text type="danger" :disabled="!ordering" @click="removeItem(i)">删除</el-button>
            </div>
            <div class="muted" style="text-align:right">小计 {{ money(i.price * i.quantity) }}</div>
          </div>
        </div>

        <div class="card">
          <div class="spread"><h3>🍲 公共购物车</h3><span class="price">{{ money(publicTotal) }}</span></div>
          <p class="muted">投票通过的公共菜，由参与分摊的成员共同承担。</p>
          <el-empty v-if="!detail.publicCart?.length" description="暂无公共菜，发起提议投票吧" :image-size="60" />
          <div v-for="i in detail.publicCart" :key="i.id" class="spread cart-item">
            <span><b>{{ i.dishName }}</b> <span class="muted">{{ i.specName }} × {{ i.quantity }}</span>
              <el-tag v-if="i.priceChanged" size="small" type="warning">价格已变更</el-tag></span>
            <span>{{ money(i.price * i.quantity) }}</span>
          </div>
        </div>

        <div class="card">
          <h3>🗳 公共提议投票</h3>
          <el-empty v-if="!detail.proposals?.length" description="暂无提议" :image-size="60" />
          <div v-for="p in detail.proposals" :key="p.id" class="proposal">
            <div class="spread"><b>{{ p.dishName }} <span class="muted">{{ p.specName }} × {{ p.quantity }} · {{ money(p.price * p.quantity) }}</span></b>
              <el-tag :type="tagType(p.status)">{{ proposalMap[p.status] || p.status }}</el-tag></div>
            <div class="muted">{{ p.proposerName }} 提议 · 投票截止 {{ p.deadline }}（剩余 {{ countdownText(p.deadline, now) }}）</div>
            <el-progress :percentage="p.voterCount ? Math.round(p.supportCount / p.voterCount * 100) : 0" :stroke-width="10" style="margin:8px 0" />
            <div class="spread">
              <span class="muted">支持 {{ p.supportCount }} / 反对 {{ p.opposeCount }} / 共 {{ p.voterCount }} 人可投票</span>
              <span class="row" v-if="p.status === 'VOTING' && ordering">
                <el-button size="small" :type="p.myVote === true ? 'success' : ''" @click="vote(p, true)">支持</el-button>
                <el-button size="small" :type="p.myVote === false ? 'danger' : ''" @click="vote(p, false)">反对</el-button>
                <el-button size="small" text :disabled="p.myVote === null || p.myVote === undefined" @click="vote(p, null)">撤票</el-button>
              </span>
            </div>
          </div>
        </div>
      </aside>
    </div>

    <el-dialog v-model="settingsVisible" title="修改房间设置" width="420px">
      <el-form label-width="90px">
        <el-form-item label="总预算"><el-input-number v-model="settings.budget" :min="1" :precision="2" /></el-form-item>
        <el-form-item label="截止时间"><el-date-picker v-model="settings.deadline" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" format="YYYY-MM-DD HH:mm" style="width:100%" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="settingsVisible = false">取消</el-button><el-button type="primary" @click="saveSettings">保存</el-button></template>
    </el-dialog>

    <AiDishAssistant ref="aiPublicRef" mode="public" :room-id="Number(id)" @propose="aiPropose" @propose-all="aiProposeAll" />
    <AiDishAssistant ref="aiTableRef" mode="table" :room-id="Number(id)" @add="aiAdd" @propose="aiPropose" @add-all="aiAddAll" />
  </main>
  <main class="page" v-else v-loading="true" style="min-height:300px" />
</template>
<style scoped>
.head{margin-bottom:16px}.code{letter-spacing:3px;color:#C0392B;font-size:19px}
.members{display:grid;grid-template-columns:repeat(auto-fill,minmax(320px,1fr));gap:10px;margin-top:16px}
.member{display:flex;gap:10px;align-items:center;background:#FFF6EC;border:1px solid #F0E2D0;border-radius:12px;padding:10px 12px}
.layout{display:grid;grid-template-columns:1fr 390px;gap:16px;align-items:start}
.side{display:flex;flex-direction:column;gap:16px;position:sticky;top:76px}
.cart-item,.proposal{border-bottom:1px dashed #EBD9C3;padding:10px 0}
.cart-item:last-child,.proposal:last-child{border-bottom:none}
@media(max-width:900px){.layout{grid-template-columns:1fr}.side{position:static}.members{grid-template-columns:1fr}}
</style>
