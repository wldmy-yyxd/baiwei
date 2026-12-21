<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { Search } from '@element-plus/icons-vue'
import { publicApi } from '../api'
import { listOf, money, diningMap, arrOf } from '../utils'

const router = useRouter()
const keyword = ref(''); const merchants = ref<any[]>([]); const announcements = ref<any[]>([]); const loading = ref(false)
const aiRequirement = ref('')
function goAi() {
  const m = merchants.value.find((x: any) => x.open) || merchants.value[0]
  if (!m) return
  const req = aiRequirement.value.trim().slice(0, 200)
  router.push(`/merchants/${m.id}?ai=1${req ? '&requirement=' + encodeURIComponent(req) : ''}`)
}
async function load() {
  loading.value = true
  try { merchants.value = listOf(await publicApi.merchants(keyword.value.trim())) } finally { loading.value = false }
}
onMounted(async () => { load(); try { announcements.value = listOf(await publicApi.announcements()) } catch {} })
</script>
<template>
  <main class="page">
    <section class="hero">
      <h1>百味成席</h1>
      <p style="font-size:19px">百人有百味，智选成一席</p>
      <p style="margin-top:10px">多人协同点餐：建房间、邀好友、投票选公共菜、智能分摊，一桌好饭一起凑。</p>
      <div class="row" style="margin-top:22px;max-width:560px">
        <el-input v-model="keyword" size="large" placeholder="搜索商家，如：川香小馆" :prefix-icon="Search" clearable @keyup.enter="load" @clear="load" />
        <el-button size="large" color="#FFF3E0" style="color:#C0392B;font-weight:700" @click="load">搜索</el-button>
      </div>
    </section>

    <el-alert v-for="a in announcements" :key="a.id" :title="a.title" type="warning" show-icon :closable="false" style="margin-top:16px">
      {{ a.content }}<span class="muted" v-if="a.createdAt">（{{ a.createdAt }}）</span>
    </el-alert>

    <div class="card ai-entry">
      <div style="flex:1;min-width:260px">
        <h3 style="margin:0">🤖 不知道吃什么？让 AI 帮你配一桌</h3>
        <p class="muted" style="margin:6px 0 10px">选人数、预算和口味偏好，AI 按忌口/过敏生成搭配，一键加入购物车；有特别要求也可以先写在这里。</p>
        <el-input v-model="aiRequirement" placeholder="补充要求（可选）：如我对花生过敏、不要香菜、有人过生日想隆重点"
          maxlength="200" show-word-limit clearable @keyup.enter="goAi" />
      </div>
      <el-button type="primary" size="large" :disabled="!merchants.length" @click="goAi">AI 帮我配菜 →</el-button>
    </div>

    <div class="spread" style="margin:24px 0 14px"><h2>商家列表</h2><span class="muted">游客可浏览，登录后可创建聚餐房间</span></div>
    <div v-loading="loading" class="grid grid-3">
      <div v-for="m in merchants" :key="m.id" class="card shop" @click="router.push(`/merchants/${m.id}`)">
        <div class="spread"><h3 style="font-size:20px">{{ m.name }}</h3>
          <el-tag :type="m.open ? 'success' : 'info'">{{ m.open ? '营业中' : '已打烊' }}</el-tag></div>
        <p class="muted intro">{{ m.intro || '暂无介绍' }}</p>
        <div class="row">
          <el-tag v-for="d in arrOf(m.diningTypes)" :key="d" type="warning" effect="plain">{{ diningMap[d] || d }}</el-tag>
          <span class="muted">包装费 {{ money(m.packagingFee) }}</span>
          <span class="muted" v-if="m.phone">☎ {{ m.phone }}</span>
        </div>
        <el-button type="primary" plain style="margin-top:14px;width:100%">{{ m.open ? '进店看看 / 创建房间' : '查看菜单' }}</el-button>
      </div>
    </div>
    <el-empty v-if="!loading && !merchants.length" description="没有找到商家，换个关键词试试" />
  </main>
</template>
<style scoped>
.shop{cursor:pointer;transition:transform .15s}
.shop:hover{transform:translateY(-3px)}
.intro{min-height:38px;line-height:1.5}
.ai-entry{display:flex;align-items:center;justify-content:space-between;gap:16px;flex-wrap:wrap;margin-top:18px;background:linear-gradient(120deg,#FFF3E0,#FFFDF8);border-color:#F3D9B8}
</style>
