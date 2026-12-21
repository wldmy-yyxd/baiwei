<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { orderApi, aiApi } from '../api'
import AiQuickAsk from '../components/AiQuickAsk.vue'
import { listOf, money, payMap, fulfillMap, splitMap, diningMap, tagType, orderTotal } from '../utils'

const router = useRouter(); const orders = ref<any[]>([]); const loading = ref(false); const aiOrderId = ref<number>()
onMounted(async () => { loading.value = true; try { orders.value = listOf(await orderApi.mine()) } finally { loading.value = false } })
</script>
<template>
  <main class="page">
    <h1>我的订单</h1>
    <div v-loading="loading" class="grid grid-3" style="margin-top:16px">
      <div v-for="o in orders" :key="o.id" class="card order" @click="router.push(`/orders/${o.id}`)">
        <div class="spread"><h3>{{ o.merchantName || '订单' }}</h3><span class="price">{{ money(orderTotal(o)) }}</span></div>
        <p class="muted">订单号 {{ o.orderNo || o.id }} · {{ o.createdAt || '' }}</p>
        <p class="muted">{{ diningMap[o.diningType] || '' }} · {{ splitMap[o.splitType] || '' }}</p>
        <div class="row">
          <span class="muted">支付</span><el-tag :type="tagType(o.payStatus)">{{ payMap[o.payStatus] || o.payStatus }}</el-tag>
          <span class="muted">履约</span><el-tag :type="tagType(o.fulfillStatus)">{{ fulfillMap[o.fulfillStatus] || o.fulfillStatus }}</el-tag>
        </div>
        <div class="row" style="margin-top:12px" @click.stop>
          <el-button type="primary" plain style="flex:1" @click="router.push(`/orders/${o.id}`)">查看详情 / 支付</el-button>
          <el-button plain @click="aiOrderId = o.id">🤖 问 AI</el-button>
        </div>
      </div>
    </div>
    <AiQuickAsk v-if="aiOrderId" :key="aiOrderId" title="AI 订单助手" style="margin-top:16px" auto-key="status"
      placeholder="输入你想问的（可选）：如能改地址吗、我对花生过敏备注来得及吗"
      :questions="[{ label: '📦 订单到哪了', key: 'status' }, { label: '💰 为什么是这个价', key: 'price' }, { label: '👉 下一步做什么', key: 'next' }]"
      :ask="(k: string, extra?: string) => aiApi.orderAdvice(aiOrderId!, k, extra)" />
    <el-empty v-if="!loading && !orders.length" description="暂无订单，去创建房间点餐吧">
      <el-button type="primary" @click="router.push('/rooms')">我的房间</el-button>
    </el-empty>
  </main>
</template>
<style scoped>.order{cursor:pointer}</style>
