<script setup lang="ts">
import { ref, computed, onMounted } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { roomApi, aiApi } from '../api'
import AiQuickAsk from '../components/AiQuickAsk.vue'
import { money, splitMap } from '../utils'

const route = useRoute(); const router = useRouter(); const id = route.params.id as string
const preview = ref<any>(null); const detail = ref<any>(null); const loading = ref(true)
const splitType = ref<'PERSONAL' | 'EQUAL' | 'CUSTOM'>('PERSONAL')
const confirmOver = ref(false); const custom = ref<Record<number, number>>({}); const submitting = ref(false)
const idempotencyKey = 'lock-' + id + '-' + Math.random().toString(36).slice(2, 10)

const members = computed(() => preview.value?.members || [])
const customSum = computed(() => members.value.reduce((s: number, m: any) => s + Number(custom.value[m.userId] || 0), 0))
const customOk = computed(() => Math.abs(customSum.value - Number(preview.value?.payableTotal || 0)) < 0.005)
function payPreview(m: any) {
  if (!preview.value) return 0
  if (splitType.value === 'EQUAL') return preview.value.payableTotal / Math.max(1, members.value.length)
  if (splitType.value === 'CUSTOM') return Number(custom.value[m.userId] || 0)
  return m.estimatedPay
}
onMounted(async () => {
  try {
    preview.value = await roomApi.checkoutPreview(id)
    detail.value = await roomApi.detail(id)
    members.value.forEach((m: any) => custom.value[m.userId] = Number(m.estimatedPay || 0))
  } finally { loading.value = false }
})
async function lock() {
  if (preview.value.overBudget && !confirmOver.value) return ElMessage.warning('已超预算，请勾选确认超预算后再锁定')
  if (splitType.value === 'CUSTOM' && !customOk.value) return ElMessage.warning(`自定义金额合计 ${money(customSum.value)} 须等于应付总额 ${money(preview.value.payableTotal)}`)
  submitting.value = true
  try {
    const order: any = await roomApi.lock(id, {
      splitType: splitType.value, confirmOverBudget: confirmOver.value, idempotencyKey,
      customAmounts: splitType.value === 'CUSTOM' ? members.value.map((m: any) => ({ userId: m.userId, amount: Number(custom.value[m.userId]) })) : undefined,
    })
    ElMessage.success('锁定成功，订单已生成，请通知成员支付')
    router.push(`/orders/${order.id}`)
  } catch (e: any) {
    const errors = e.data?.errors
    if (Array.isArray(errors) && errors.length) ElMessage.error('锁定校验失败：' + errors.map((x: any) => typeof x === 'string' ? x : (x.dishName ? `${x.dishName}：${x.message || x.reason || ''}` : JSON.stringify(x))).join('；'))
    // 房间已恢复拼单状态
  } finally { submitting.value = false }
}
</script>
<template>
  <main class="page" style="max-width:920px" v-loading="loading">
    <el-button text @click="router.push(`/rooms/${id}`)">← 返回房间</el-button>
    <h1>结算锁定</h1>
    <template v-if="preview">
      <div class="card">
        <h3>订单明细</h3>
        <div v-if="detail">
          <div v-for="m in detail.members" :key="m.userId" class="muted" style="margin-bottom:4px">
            {{ m.nickname || m.username }}：个人消费 {{ money(m.personalTotal) }}{{ m.hasOrdered ? '' : '（未点餐）' }}
          </div>
          <div v-for="i in detail.publicCart" :key="'p' + i.id" class="spread line"><span>🍲 公共菜 · {{ i.dishName }} {{ i.specName }} × {{ i.quantity }}</span><span>{{ money(i.price * i.quantity) }}</span></div>
        </div>
        <div class="spread line"><span>菜品合计（含公共菜 {{ money(preview.publicTotal) }}）</span><span>{{ money(preview.itemsTotal) }}</span></div>
        <div class="spread line"><span>包装费</span><span>{{ money(preview.packagingFee) }}</span></div>
        <div class="spread line"><span>优惠</span><span>-{{ money(preview.discount) }}</span></div>
        <div class="spread" style="margin-top:10px"><b>应付总额</b><span class="price" style="font-size:24px">{{ money(preview.payableTotal) }}</span></div>
      </div>

      <el-alert v-if="preview.priceChanges?.length" type="warning" show-icon :closable="false" style="margin-top:14px" title="价格变更摘要">
        <div v-for="(c, i) in preview.priceChanges" :key="i">{{ c.dishName }}：{{ money(c.oldPrice) }} → {{ money(c.newPrice) }}</div>
      </el-alert>
      <el-alert v-if="preview.overBudget" type="error" show-icon :closable="false" style="margin-top:14px"
        :title="`已超预算：预算 ${money(preview.budget)}，应付 ${money(preview.payableTotal)}`" />

      <AiQuickAsk title="AI 预算/分摊助手" style="margin-top:16px" auto-key="advice"
        placeholder="补充要求（可选）：如能不能控制在人均50以内、想均摊、太贵了想省点"
        :questions="[{ label: '💰 帮我看看预算和分摊', key: 'advice' }, { label: '⚠ 超预算了怎么办', key: 'over' }, { label: '👥 每人付多少', key: 'members' }]"
        :ask="(_k: string, extra?: string) => aiApi.checkoutAdvice(Number(id), splitType, extra)">
        <template #default="{ answer }">
          <div v-if="answer.members?.length" style="margin-top:10px">
            <div v-for="m in answer.members" :key="m.userId" class="spread line">
              <span>{{ m.nickname }}<span class="muted">（个人消费 {{ money(m.personalTotal) }}{{ m.publicShare ? ' · 参与公共分摊' : '' }}）</span></span>
              <b class="price">{{ money(m.estimatedPay) }}</b>
            </div>
          </div>
        </template>
      </AiQuickAsk>

      <div class="card" style="margin-top:16px">
        <h3>分摊方式</h3>
        <el-radio-group v-model="splitType" size="large">
          <el-radio-button v-for="(label, v) in splitMap" :key="v" :value="v">{{ label }}</el-radio-button>
        </el-radio-group>
        <el-table :data="members" style="margin-top:16px">
          <el-table-column prop="nickname" label="成员" />
          <el-table-column label="个人消费"><template #default="{ row }">{{ money(row.personalTotal) }}</template></el-table-column>
          <el-table-column label="公共分摊"><template #default="{ row }">{{ money(row.publicShareAmount) }}</template></el-table-column>
          <el-table-column label="包装费分摊"><template #default="{ row }">{{ money(row.packagingShare) }}</template></el-table-column>
          <el-table-column v-if="splitType === 'CUSTOM'" label="自定义金额" width="190">
            <template #default="{ row }"><el-input-number v-model="custom[row.userId]" :min="0" :precision="2" size="small" /></template>
          </el-table-column>
          <el-table-column label="应付预览"><template #default="{ row }"><b class="price">{{ money(payPreview(row)) }}</b></template></el-table-column>
        </el-table>
        <p v-if="splitType === 'CUSTOM'" :style="{ color: customOk ? '#67C23A' : '#C0392B', fontWeight: 700 }">
          自定义合计 {{ money(customSum) }} / 应付总额 {{ money(preview.payableTotal) }} {{ customOk ? '✓ 合计正确' : '✗ 合计须等于应付总额' }}
        </p>
        <el-checkbox v-if="preview.overBudget" v-model="confirmOver" style="margin-top:8px">我已确认超预算，仍要锁定结算</el-checkbox>
        <div style="margin-top:18px" class="row">
          <el-button type="primary" size="large" :loading="submitting" @click="lock">确认锁定并生成订单</el-button>
          <span class="muted">锁定后房间不可再修改，成员在订单页支付自己的账单，也可帮他人代付或一次付清全桌（15 分钟内）。</span>
        </div>
      </div>
    </template>
  </main>
</template>
<style scoped>.line{border-bottom:1px dashed #EBD9C3;padding:8px 0}</style>
