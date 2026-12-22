<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { publicApi, roomApi } from '../api'
import { money, diningMap, arrOf } from '../utils'
import { useUserStore } from '../stores/user'
import DishCard from '../components/DishCard.vue'
import CreateRoomDialog from '../components/CreateRoomDialog.vue'
import AiDishAssistant from '../components/AiDishAssistant.vue'
import { ElMessage } from 'element-plus'

const route = useRoute(); const router = useRouter(); const store = useUserStore()
const merchant = ref<any>(null); const categories = ref<any[]>([]); const dishes = ref<any[]>([])
const activeCat = ref<any>('all'); const loading = ref(true); const showCreate = ref(false)
const aiRef = ref<any>(null); const aiRoomId = ref<number>()
const shown = computed(() => activeCat.value === 'all' ? dishes.value : dishes.value.filter(d => d.categoryId === activeCat.value))
onMounted(async () => {
  try {
    merchant.value = await publicApi.merchant(route.params.id)
    const menu: any = await publicApi.menu(route.params.id)
    categories.value = menu.categories || []; dishes.value = menu.dishes || []
  } finally { loading.value = false }
  if (route.query.ai && store.isLogin) aiRef.value?.open()
})
function openAi() {
  if (!store.isLogin) return router.push('/login?redirect=' + encodeURIComponent(route.fullPath + '?ai=1'))
  aiRef.value?.open()
}
// 购物车在房间里：首次加入时自动建一个 AI 配菜房间，之后复用
let ensureRoomPromise: Promise<number> | null = null
async function ensureRoom(people = 4, budget = 300) {
  if (aiRoomId.value) return aiRoomId.value
  if (ensureRoomPromise) return ensureRoomPromise
  ensureRoomPromise = doEnsureRoom(people, budget)
  try { return await ensureRoomPromise } finally { ensureRoomPromise = null }
}
async function doEnsureRoom(people = 4, budget = 300) {
  const types = merchant.value?.diningTypes || []
  const diningType = (Array.isArray(types) ? types : String(types).split(/[,，、]/)).includes('TAKEAWAY') && !(Array.isArray(types) ? types : String(types).split(/[,，、]/)).includes('DINE_IN') ? 'TAKEAWAY' : 'DINE_IN'
  const d = new Date(Date.now() + 2 * 3600e3); const pad = (n: number) => String(n).padStart(2, '0')
  const room: any = await roomApi.create({
    name: 'AI配菜聚餐', merchantId: Number(route.params.id), diningType,
    plannedCount: people, budget,
    deadline: `${d.getFullYear()}-${pad(d.getMonth() + 1)}-${pad(d.getDate())} ${pad(d.getHours())}:${pad(d.getMinutes())}:00`,
  })
  aiRoomId.value = room.id
  return room.id
}
async function aiAdd(it: any, done?: () => void) {
  try {
    const roomId = await ensureRoom()
    await roomApi.addCart(roomId, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 })
    ElMessage.success(`已加入购物车：${it.dishName}（房间邀请码可邀好友一起点）`)
  } catch { aiRoomId.value = null /* stale room: rebuild next time */ }
  finally { done?.() }
}
async function aiAddAll(items: any[], done?: () => void) {
  try {
    const roomId = await ensureRoom()
    for (const it of items) await roomApi.addCart(roomId, { dishId: it.dishId, specId: it.specId, quantity: it.quantity || 1 })
    ElMessage.success('整桌已加入购物车，正在进入房间')
    router.push(`/rooms/${roomId}`)
  } catch { /* http 拦截器已提示；已加入的菜品保留在房间购物车 */ }
  finally { done?.() }
}
</script>
<template>
  <main class="page" v-loading="loading">
    <el-button text @click="router.push('/')">← 返回首页</el-button>
    <section v-if="merchant" class="hero" style="padding:30px 32px;margin-top:8px">
      <div class="spread">
        <div>
          <h1 style="font-size:32px">{{ merchant.name }}
            <el-tag :type="merchant.open ? 'success' : 'info'" style="vertical-align:middle">{{ merchant.open ? '营业中' : '已打烊' }}</el-tag></h1>
          <p>{{ merchant.intro || '暂无介绍' }}</p>
          <p style="margin-top:8px" class="row">
            <el-tag v-for="d in arrOf(merchant.diningTypes)" :key="d" type="warning">{{ diningMap[d] || d }}</el-tag>
            <span>包装费 {{ money(merchant.packagingFee) }}</span><span v-if="merchant.phone">☎ {{ merchant.phone }}</span>
          </p>
        </div>
        <div class="row">
          <el-button size="large" type="primary" :disabled="!merchant.open" @click="openAi">🤖 AI 帮我配菜</el-button>
          <el-button v-if="store.isLogin && store.role === 'USER'" size="large" color="#FFF3E0" style="color:#C0392B;font-weight:700" :disabled="!merchant.open" @click="showCreate = true">＋ 创建聚餐房间</el-button>
        </div>
        <el-button v-if="!store.isLogin" size="large" color="#FFF3E0" style="color:#C0392B;font-weight:700" @click="router.push('/login?redirect=' + route.fullPath)">登录后创建聚餐房间</el-button>
      </div>
    </section>

    <div class="layout" style="margin-top:20px">
      <aside class="card cats">
        <h3>菜品分类</h3>
        <div class="cat" :class="{ active: activeCat === 'all' }" @click="activeCat = 'all'">全部菜品（{{ dishes.length }}）</div>
        <div v-for="c in categories" :key="c.id" class="cat" :class="{ active: activeCat === c.id }" @click="activeCat = c.id">
          {{ c.name }}（{{ dishes.filter(d => d.categoryId === c.id).length }}）
        </div>
      </aside>
      <section>
        <div class="grid grid-3">
          <DishCard v-for="d in shown" :key="d.id" :dish="d" />
        </div>
        <el-empty v-if="!loading && !shown.length" description="该分类暂无菜品" />
        <el-alert type="info" :closable="false" style="margin-top:16px" title="点餐方式：登录后创建聚餐房间，在房间内与好友协同点餐、投票选公共菜并分摊结算。" />
      </section>
    </div>
    <CreateRoomDialog v-model="showCreate" :merchant-id="Number(route.params.id)" />
    <AiDishAssistant ref="aiRef" mode="merchant" :merchant-id="Number(route.params.id)"
      :initial-requirement="String(route.query.requirement || '').slice(0, 200)" @add="aiAdd" @add-all="aiAddAll" />
  </main>
</template>
<style scoped>
.layout{display:grid;grid-template-columns:200px 1fr;gap:16px;align-items:start}
.cats{position:sticky;top:80px}
.cat{padding:10px 12px;border-radius:10px;cursor:pointer}
.cat:hover{background:#FFF3E0}.cat.active{background:#C0392B;color:#fff;font-weight:700}
@media(max-width:768px){.layout{grid-template-columns:1fr}.cats{position:static;display:flex;flex-wrap:wrap;gap:6px}.cats h3{width:100%}}
</style>
