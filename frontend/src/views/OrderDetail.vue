<script setup lang="ts">
import { ref, computed, onMounted, onBeforeUnmount } from 'vue'
import { useRoute, useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { orderApi, aiApi } from '../api'
import AiQuickAsk from '../components/AiQuickAsk.vue'
import { listOf, money, payMap, fulfillMap, splitMap, diningMap, afterTypeMap, afterStatusMap, tagType, orderTotal, countdownText } from '../utils'
import { useUserStore } from '../stores/user'

const route = useRoute(); const router = useRouter(); const store = useUserStore(); const id = route.params.id as string
const data = ref<any>(null); const afterSales = ref<any[]>([]); const now = ref(Date.now()); const paying = ref(false)
const asVisible = ref(false); const asForm = ref<any>({ orderItemId: undefined, type: 'MISSING', description: '' })
const files = ref<File[]>([]); const asSubmitting = ref(false)
let timer: any = null
const order = computed(() => data.value?.order)
const myShare = computed(() => data.value?.myShare || (data.value?.shares || []).find((s: any) => s.userId === store.user?.id))
const unpaidShares = computed(() => (data.value?.shares || []).filter((s: any) => s.payStatus !== 'PAID'))
const unpaidTotal = computed(() => unpaidShares.value.reduce((sum: number, s: any) => sum + Number(s.amount || 0), 0))
const canPay = computed(() => !!myShare.value && ['UNPAID', 'PARTIAL'].includes(order.value?.payStatus))
const payDeadline = computed(() => order.value?.payDeadline || (order.value?.createdAt ? new Date(new Date(String(order.value.createdAt).replace(' ', 'T')).getTime() + 15 * 60e3).toISOString() : ''))
async function load() {
  data.value = await orderApi.detail(id)
  try { afterSales.value = listOf(await orderApi.myAfterSales()).filter((a: any) => String(a.orderId) === String(id)) } catch {}
}
onMounted(async () => { await load(); timer = setInterval(() => now.value = Date.now(), 1000) })
onBeforeUnmount(() => clearInterval(timer))
async function pay() {
  try {
    await ElMessageBox.confirm(`确认支付我的账单 ${money(myShare.value.amount)} 吗？`, '在线支付', { confirmButtonText: '确认支付' })
  } catch { return }
  paying.value = true
  try {
    const r: any = await orderApi.pay(id, 'pay-' + id + '-' + store.user?.id)
    ElMessage.success(`支付成功，支付单号 ${r.paymentNo || ''}，金额 ${money(r.amount)}`)
    await load()
  } catch { await load() } finally { paying.value = false }
}
async function payFor(row: any) {
  try {
    await ElMessageBox.confirm(
      `确认替 ${row.nickname} 支付账单 ${money(row.amount)} 吗？支付后该账单标记为已由你代付。`,
      '帮他付', { confirmButtonText: '确认代付' })
  } catch { return }
  paying.value = true
  try {
    const r: any = await orderApi.payFor(id, row.userId, 'payfor-' + id + '-' + store.user?.id + '-' + row.userId)
    ElMessage.success(`已替 ${row.nickname} 支付 ${money(r.amount)}`)
    await load()
  } catch { await load() } finally { paying.value = false }
}
async function payAll() {
  const lines = unpaidShares.value
    .map((s: any) => `${s.userId === store.user?.id ? '我' : s.nickname} ${money(s.amount)}`)
    .join('、')
  try {
    await ElMessageBox.confirm(
      `一次付清全桌未付账单：${lines}，合计 ${money(unpaidTotal.value)}。已付成员不会重复扣款，确认支付吗？`,
      '一次付清全桌', { confirmButtonText: '确认付清' })
  } catch { return }
  paying.value = true
  try {
    const r: any = await orderApi.payAll(id, 'payall-' + id + '-' + store.user?.id + '-' + Date.now())
    ElMessage.success(`已付清全桌 ${r.count} 份账单，合计 ${money(r.totalAmount)}`)
    await load()
  } catch { await load() } finally { paying.value = false }
}
function paidLabel(row: any) {
  if (row.payStatus !== 'PAID') return '待支付'
  if (row.paidByOther) return `已支付（${row.payerId === store.user?.id ? '我' : row.payerNickname || '他人'}代付）`
  return '已支付'
}
function onFiles(_f: any, list: any[]) {
  const raw = list.map(x => x.raw).filter(Boolean)
  for (const f of raw) {
    if (!['image/jpeg', 'image/png'].includes(f.type)) { ElMessage.error('仅支持 JPG/PNG 图片'); return }
    if (f.size > 5 * 1024 * 1024) { ElMessage.error('单张图片不能超过 5MB'); return }
  }
  files.value = raw.slice(0, 3)
}
async function submitAfterSale() {
  if (!asForm.value.orderItemId) return ElMessage.warning('请选择订单项')
  if (!asForm.value.description.trim()) return ElMessage.warning('请填写问题描述')
  const form = new FormData()
  form.append('orderItemId', String(asForm.value.orderItemId))
  form.append('type', asForm.value.type); form.append('description', asForm.value.description)
  files.value.forEach(f => form.append('images', f))
  asSubmitting.value = true
  try { await orderApi.afterSale(id, form); ElMessage.success('售后申请已提交'); asVisible.value = false; files.value = []; await load() }
  finally { asSubmitting.value = false }
}
</script>
<template>
  <main class="page" style="max-width:960px" v-if="order">
    <el-button text @click="router.push('/orders')">← 我的订单</el-button>
    <div class="card" style="margin-top:8px">
      <div class="spread"><h1 style="font-size:25px">{{ order.merchantName || '订单详情' }}</h1><span class="price" style="font-size:25px">{{ money(orderTotal(order)) }}</span></div>
      <p class="muted">订单号 {{ order.orderNo || order.id }} · 下单 {{ order.createdAt }} · {{ diningMap[order.diningType] || '' }} · {{ splitMap[order.splitType] || '' }}
        <span v-if="order.packagingFee !== undefined"> · 包装费 {{ money(order.packagingFee) }}</span></p>
      <div class="status-grid">
        <div class="status-box"><div class="muted">支付状态</div><el-tag size="large" :type="tagType(order.payStatus)">{{ payMap[order.payStatus] || order.payStatus }}</el-tag></div>
        <div class="status-box"><div class="muted">履约状态</div><el-tag size="large" :type="tagType(order.fulfillStatus)">{{ fulfillMap[order.fulfillStatus] || order.fulfillStatus }}</el-tag>
          <div class="muted" v-if="order.rejectReason">拒单原因：{{ order.rejectReason }}</div></div>
      </div>
      <el-alert v-if="myShare && myShare.payStatus === 'UNPAID'" type="warning" show-icon :closable="false" style="margin-top:14px"
        :title="`我的账单 ${money(myShare.amount)} 待支付，剩余时间 ${countdownText(payDeadline, now)}（15 分钟内支付）`" />
      <div class="row" style="margin-top:16px">
        <el-button v-if="myShare && myShare.payStatus === 'UNPAID'" type="primary" size="large" :loading="paying" @click="pay">支付我的账单 {{ money(myShare.amount) }}</el-button>
        <el-tag v-else-if="myShare" type="success" size="large">{{ myShare.paidByOther ? `我的账单已由${myShare.payerNickname || '他人'}代付 ✓` : '我的账单已支付 ✓' }}</el-tag>
        <el-button v-if="canPay && unpaidShares.length > 1" type="warning" size="large" :loading="paying" @click="payAll">
          一次付清全桌 {{ money(unpaidTotal) }}（{{ unpaidShares.length }} 人未付）
        </el-button>
        <el-button size="large" @click="asVisible = true">申请售后</el-button>
        <el-button size="large" text @click="load">刷新</el-button>
      </div>
    </div>

    <AiQuickAsk title="AI 订单助手" style="margin-top:16px"
      placeholder="输入你想问的（可选）：如能改地址吗、我对花生过敏备注来得及吗"
      :questions="[{ label: '📦 订单到哪了', key: 'status' }, { label: '💰 为什么是这个价', key: 'price' }, { label: '👉 下一步做什么', key: 'next' }]"
      :ask="(k: string, extra?: string) => aiApi.orderAdvice(Number(id), k, extra)" />

    <div class="card" style="margin-top:16px">
      <h3>订单项（下单快照）</h3>
      <el-table :data="data.items || []">
        <el-table-column label="菜品"><template #default="{ row }">{{ row.dishName }} <el-tag v-if="row.publicItem" size="small" type="warning">公共菜</el-tag></template></el-table-column>
        <el-table-column prop="specName" label="规格" />
        <el-table-column label="归属"><template #default="{ row }">{{ row.publicItem ? '公共' : (row.ownerName || row.nickname || (row.ownerId ? '#' + row.ownerId : '—')) }}</template></el-table-column>
        <el-table-column label="单价"><template #default="{ row }">{{ money(row.price) }}</template></el-table-column>
        <el-table-column prop="quantity" label="数量" width="70" />
        <el-table-column label="小计"><template #default="{ row }">{{ money(row.subtotal ?? row.price * row.quantity) }}</template></el-table-column>
        <el-table-column prop="remark" label="备注" />
      </el-table>
    </div>

    <div class="card" style="margin-top:16px">
      <h3>成员账单与支付状态</h3>
      <el-table :data="data.shares || []">
        <el-table-column label="成员"><template #default="{ row }">{{ row.nickname }} <el-tag v-if="row.userId === store.user?.id" size="small">我</el-tag></template></el-table-column>
        <el-table-column label="应付金额"><template #default="{ row }"><b>{{ money(row.amount) }}</b></template></el-table-column>
        <el-table-column label="优惠"><template #default="{ row }">{{ money(row.discountAmount) }}</template></el-table-column>
        <el-table-column label="尾差"><template #default="{ row }">{{ money(row.tailAmount) }}</template></el-table-column>
        <el-table-column label="支付状态" min-width="150">
          <template #default="{ row }">
            <el-tag :type="row.payStatus === 'PAID' ? 'success' : 'warning'">{{ paidLabel(row) }}</el-tag>
          </template>
        </el-table-column>
        <el-table-column v-if="canPay" label="操作" width="110">
          <template #default="{ row }">
            <el-button v-if="row.payStatus !== 'PAID' && row.userId !== store.user?.id"
              type="primary" plain size="small" :loading="paying" @click="payFor(row)">帮他付</el-button>
            <el-button v-else-if="row.payStatus !== 'PAID'"
              type="primary" plain size="small" :loading="paying" @click="pay">付款</el-button>
          </template>
        </el-table-column>
      </el-table>
    </div>

    <div class="card" style="margin-top:16px">
      <h3>我的售后（本订单）</h3>
      <el-empty v-if="!afterSales.length" description="暂无售后记录" :image-size="60" />
      <div v-for="a in afterSales" :key="a.id" class="spread line">
        <span><el-tag type="warning">{{ afterTypeMap[a.type] || a.type }}</el-tag> {{ a.dishName || '' }} {{ a.description }}
          <span class="muted">{{ a.createdAt }} <span v-if="a.opinion">· 处理意见：{{ a.opinion }}</span></span></span>
        <el-tag :type="tagType(a.status)">{{ afterStatusMap[a.status] || a.status }}</el-tag>
      </div>
    </div>

    <el-dialog v-model="asVisible" title="申请售后" width="500px">
      <el-form label-width="88px">
        <el-form-item label="订单项" required>
          <el-select v-model="asForm.orderItemId" style="width:100%" placeholder="选择有问题的菜品">
            <el-option v-for="i in data.items || []" :key="i.id" :label="`${i.dishName} ${i.specName || ''} ×${i.quantity}`" :value="i.id" />
          </el-select>
        </el-form-item>
        <el-form-item label="售后类型">
          <el-radio-group v-model="asForm.type">
            <el-radio-button v-for="(label, v) in afterTypeMap" :key="v" :value="v">{{ label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="问题描述" required><el-input v-model="asForm.description" type="textarea" :rows="3" placeholder="请描述少送/错送/质量问题" /></el-form-item>
        <el-form-item label="上传图片">
          <el-upload :auto-upload="false" :limit="3" accept=".jpg,.jpeg,.png" list-type="picture-card" :on-change="onFiles">
            <span style="font-size:22px">＋</span>
          </el-upload>
          <div class="muted">最多 3 张，JPG/PNG，单张 ≤5MB</div>
        </el-form-item>
      </el-form>
      <template #footer><el-button @click="asVisible = false">取消</el-button>
        <el-button type="primary" :loading="asSubmitting" @click="submitAfterSale">提交售后申请</el-button></template>
    </el-dialog>
  </main>
  <main class="page" v-else v-loading="true" style="min-height:300px" />
</template>
<style scoped>
.status-grid{display:grid;grid-template-columns:1fr 1fr;gap:14px;margin-top:12px}
.status-box{background:#FFF6EC;border:1px solid #F0E2D0;border-radius:14px;padding:16px;text-align:center}
.status-box .el-tag{margin-top:8px;font-size:16px}
.line{border-bottom:1px dashed #EBD9C3;padding:10px 0}
@media(max-width:768px){.status-grid{grid-template-columns:1fr}}
</style>
