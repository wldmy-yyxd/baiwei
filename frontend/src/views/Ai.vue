<script setup lang="ts">
import { ref, onMounted, nextTick } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { aiApi, roomApi } from '../api'
import { listOf, money } from '../utils'
import AiSourceTag from '../components/AiSourceTag.vue'

interface Msg { role: 'user' | 'ai'; content: string; recommend?: any; source?: string }
const messages = ref<Msg[]>([{ role: 'ai', content: '你好，我是百味成席 AI 助手。可以帮你推荐菜品、查询订单、解释费用与分摊规则（只读，不会替你下单或支付）。' }])
const input = ref(''); const sending = ref(false); const rooms = ref<any[]>([]); const roomId = ref<number>()
const box = ref<HTMLElement>()
const quick = ['推荐菜品', '我的订单', '费用解释', '分摊规则怎么算', '投票规则是什么', '支付超时怎么办', '怎么申请售后', '邀请码怎么用']
async function scroll() { await nextTick(); if (box.value) box.value.scrollTop = box.value.scrollHeight }
onMounted(async () => {
  try { rooms.value = listOf(await roomApi.mine()).filter((r: any) => r.status === 'ORDERING'); roomId.value = rooms.value[0]?.id } catch {}
  try {
    const h: any = await aiApi.history()
    const list = listOf(h?.messages || h)
    if (list.length) messages.value = list.map((m: any) => ({ role: (m.role === 'user' || m.role === 'USER') ? 'user' : 'ai', content: m.content || m.message || m.reply || '' }))
  } catch {}
  scroll()
})
async function send(text?: string) {
  const msg = (text ?? input.value).trim()
  if (!msg || sending.value) return
  input.value = ''; messages.value.push({ role: 'user', content: msg }); sending.value = true; scroll()
  try {
    if (msg.includes('推荐') && roomId.value) {
      const rec: any = await aiApi.recommend(roomId.value, msg)
      messages.value.push({ role: 'ai', content: rec.note || '为你结合成员偏好与预算推荐如下：', recommend: rec, source: rec.source })
    } else {
      const r: any = await aiApi.chat(msg, roomId.value)
      messages.value.push({ role: 'ai', content: r.reply || JSON.stringify(r), source: r.source })
    }
  } catch { messages.value.push({ role: 'ai', content: '抱歉，AI 服务暂时不可用（限流 10 次/分钟），请稍后再试。' }) }
  finally { sending.value = false; scroll() }
}
async function clear() {
  await ElMessageBox.confirm('确定清空 AI 对话历史吗？', '清空历史', { type: 'warning' })
  await aiApi.clearHistory(); messages.value = [{ role: 'ai', content: '历史已清空，有什么可以帮你？' }]; ElMessage.success('已清空')
}
</script>
<template>
  <main class="page" style="max-width:900px">
    <div class="spread"><h1>🤖 AI 服务中心</h1><el-button text type="danger" @click="clear">清空历史</el-button></div>
    <el-alert type="success" :closable="false" show-icon style="margin-bottom:14px"
      title="AI 已嵌入各业务页面：商家页「AI 帮我配菜」、房间页「AI 推荐公共菜」、结算页分摊助手、订单页快捷问答，点按钮就有结果。这里是兜底入口，可点预设问题或打字咨询。" />
    <el-alert type="info" :closable="false" show-icon style="margin-bottom:14px"
      title="只读说明：AI 仅提供推荐与解释，不会修改购物车、订单或发起支付；加入/投票由你点击确认。每用户限流 10 次/分钟。" />
    <div class="card">
      <div class="row" style="margin-bottom:12px">
        <span class="muted">关联房间（推荐菜品时使用）：</span>
        <el-select v-model="roomId" clearable placeholder="选择进行中的房间" style="width:260px">
          <el-option v-for="r in rooms" :key="r.id" :label="`${r.name}（${r.merchantName || ''}）`" :value="r.id" />
        </el-select>
        <span class="muted" v-if="!rooms.length">暂无进行中的房间，可先创建房间再来推荐</span>
      </div>
      <div ref="box" class="chat">
        <div v-for="(m, i) in messages" :key="i" class="msg" :class="m.role">
          <div class="bubble">
            <div style="white-space:pre-wrap">{{ m.content }}</div>
            <AiSourceTag v-if="m.role === 'ai' && m.source" :source="m.source" style="margin-top:6px" />
            <template v-if="m.recommend">
              <div v-for="(it, j) in m.recommend.items || []" :key="j" class="rec">
                <div class="spread"><b>{{ it.dishName }} <span class="muted">{{ it.specName }} × {{ it.quantity }}</span></b>
                  <span class="price">{{ money(it.subtotal ?? it.price * it.quantity) }}</span></div>
                <div class="muted">{{ it.reason }}</div>
              </div>
              <div class="spread" style="margin-top:8px"><span>预估总价</span><span class="price">{{ money(m.recommend.totalEstimate) }}</span></div>
            </template>
          </div>
        </div>
        <div v-if="sending" class="msg ai"><div class="bubble muted">AI 思考中…</div></div>
      </div>
      <div class="row" style="margin:14px 0 10px">
        <el-button v-for="q in quick" :key="q" round size="small" @click="send(q)">{{ q }}</el-button>
      </div>
      <div class="row">
        <el-input v-model="input" size="large" maxlength="200" show-word-limit clearable
          placeholder="问问 AI：如「帮我推荐适合 4 人、预算 300 的菜，我对花生过敏」" style="flex:1;min-width:220px" @keyup.enter="send()" />
        <el-button type="primary" size="large" :loading="sending" @click="send()">发送</el-button>
      </div>
    </div>
  </main>
</template>
<style scoped>
.chat{height:460px;overflow-y:auto;background:#FFF8EE;border:1px solid #F0E2D0;border-radius:14px;padding:16px}
.msg{display:flex;margin-bottom:12px}.msg.user{justify-content:flex-end}
.bubble{max-width:78%;padding:12px 16px;border-radius:16px;line-height:1.65;background:#fff;border:1px solid #F0E2D0}
.msg.user .bubble{background:#C0392B;color:#fff;border-color:#C0392B}
.rec{background:#FFF6EC;border-radius:10px;padding:10px 12px;margin-top:8px}
@media(max-width:768px){.bubble{max-width:92%}.chat{height:380px}}
</style>
