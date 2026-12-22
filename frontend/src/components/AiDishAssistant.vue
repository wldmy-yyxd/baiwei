<script setup lang="ts">
import { ref, reactive, computed } from 'vue'
import { ElMessage } from 'element-plus'
import { aiApi } from '../api'
import { money } from '../utils'
import AiSourceTag from './AiSourceTag.vue'

/**
 * Embedded AI dish assistant: preset options + optional free-text
 * requirement (allergy/taboo in the text is a hard constraint server-side)
 * -> recommendation list -> one-click add / propose. Modes:
 *  merchant: merchant-page set menu (people/budget/preferences)
 *  table:    room whole-table recommendation
 *  public:   room public-dish recommendation (all members' taboos)
 */
const props = defineProps<{
  mode: 'merchant' | 'table' | 'public'
  merchantId?: number
  roomId?: number
  defaultPeople?: number
  defaultBudget?: number
  initialRequirement?: string
}>()
const emit = defineEmits(['add', 'propose', 'addAll', 'proposeAll'])

const visible = ref(false)
const loading = ref(false)
const acting = ref(false)
const result = ref<any>(null)
const error = ref('')
const form = reactive({ people: props.defaultPeople || 4, budget: props.defaultBudget || 240, preferences: [] as string[], extraRequirement: props.initialRequirement || '' })
const extraPlaceholder = computed(() => props.mode === 'merchant'
  ? '补充要求（可选）：如我对花生过敏、不要香菜、想吃清淡点、有人过生日想隆重点'
  : props.mode === 'public'
    ? '补充要求（可选）：如有人对海鲜过敏、大家想吃点下酒的、避开内脏'
    : '补充要求（可选）：如有人不能吃辣、想多点蔬菜、预算紧一点')
const prefOptions = ['清淡', '微辣', '重辣', '荤素搭配', '下饭', '想喝汤', '多吃蔬菜', '招牌菜']
const title = computed(() => props.mode === 'merchant' ? '🤖 AI 帮我配菜'
  : props.mode === 'public' ? '🤖 AI 推荐公共菜' : '🤖 AI 配一整桌')
const items = computed(() => result.value?.items || [])

function open() {
  visible.value = true
  result.value = null; error.value = ''
  if (props.mode !== 'merchant') generate()
}
let genSeq = 0
async function generate() {
  if (loading.value) return
  const seq = ++genSeq
  loading.value = true; error.value = ''
  try {
    const extra = form.extraRequirement.trim().slice(0, 200)
    if (props.mode === 'merchant')
      result.value = await aiApi.recommendMerchant({
        merchantId: props.merchantId!, people: form.people,
        budget: Number(form.budget), preferences: form.preferences, extraRequirement: extra,
      })
    else if (props.mode === 'public') result.value = await aiApi.recommendPublic(props.roomId!, extra)
    else result.value = await aiApi.recommend(props.roomId!, extra)
    if (seq !== genSeq) return // stale response, a newer request superseded it
  } catch (e: any) {
    if (seq !== genSeq) return
    error.value = e?.message || 'AI 暂时不可用（每分钟限 10 次），请稍后再试'
    result.value = null
  } finally { loading.value = false }
}
// Parent handlers are async; emit carries a done callback so `acting`
// actually covers the whole operation (prevents double-add / double-room).
async function run(event: string, payload: any) {
  if (acting.value) return
  acting.value = true
  try { await new Promise<void>(resolve => emit(event as any, payload, resolve)) }
  catch { /* 页面层已提示 */ } finally { acting.value = false }
}
const onAdd = (it: any) => run('add', it)
const onPropose = (it: any) => run('propose', it)
const onAddAll = () => run('addAll', items.value)
const onProposeAll = () => run('proposeAll', items.value)
defineExpose({ open })
</script>
<template>
  <el-dialog v-model="visible" :title="title" width="600px" class="ai-dialog">
    <!-- 商家配菜：预设选项点选 + 可选自由文本补充要求 -->
    <template v-if="mode === 'merchant'">
      <div class="opt-row"><span class="opt-label">人数</span>
        <el-radio-group v-model="form.people">
          <el-radio-button v-for="n in [2, 3, 4, 5, 6, 8]" :key="n" :value="n">{{ n }}人</el-radio-button>
        </el-radio-group>
      </div>
      <div class="opt-row"><span class="opt-label">预算</span>
        <el-radio-group v-model="form.budget">
          <el-radio-button v-for="b in [100, 160, 240, 320, 500]" :key="b" :value="b">¥{{ b }}</el-radio-button>
        </el-radio-group>
        <el-input-number v-model="form.budget" :min="30" :step="20" size="small" style="width:120px" />
      </div>
      <div class="opt-row"><span class="opt-label">偏好</span>
        <el-check-tag v-for="p in prefOptions" :key="p" :checked="form.preferences.includes(p)"
          @change="(v: boolean) => form.preferences = v ? [...form.preferences, p] : form.preferences.filter(x => x !== p)">{{ p }}</el-check-tag>
      </div>
      <el-input v-model="form.extraRequirement" :placeholder="extraPlaceholder" maxlength="200"
        show-word-limit clearable style="margin:2px 0 10px" @keyup.enter="generate" />
      <el-button type="primary" size="large" style="width:100%;margin:6px 0 4px" :loading="loading" @click="generate">
        {{ result ? '🔄 换一桌' : '✨ 生成搭配' }}
      </el-button>
    </template>
    <!-- 房间公共菜/整桌：补充要求输入 + 按要求重新推荐 -->
    <template v-else>
      <div class="row" style="align-items:flex-start">
        <el-input v-model="form.extraRequirement" :placeholder="extraPlaceholder" maxlength="200"
          show-word-limit clearable style="flex:1;min-width:220px" @keyup.enter="generate" />
        <el-button type="primary" :loading="loading" @click="generate">按要求推荐</el-button>
      </div>
      <p class="muted" style="margin:6px 0 0">写了过敏/忌口（如「有人对花生过敏」）会按硬约束排除含该食材的菜。</p>
    </template>

    <div v-loading="loading" style="min-height:80px">
      <el-alert v-if="error" type="warning" :closable="false" show-icon :title="error">
        <el-button size="small" type="primary" plain style="margin-top:8px" @click="generate">重试</el-button>
      </el-alert>
      <template v-else-if="result">
        <div class="spread" style="margin:8px 0">
          <span class="muted">{{ mode === 'public' ? `已结合 ${result.memberCount || ''} 位成员忌口/过敏，并避开已点菜品` : '已避开你的忌口/过敏，价格为商家真实售价' }}</span>
          <AiSourceTag :source="result.source" />
        </div>
        <el-empty v-if="!items.length" description="暂无合适搭配，换个预算或偏好试试" :image-size="60" />
        <div v-for="(it, i) in items" :key="i" class="ai-item">
          <div class="spread">
            <b>{{ it.dishName }} <span class="muted">{{ it.specName }} × {{ it.quantity }}</span>
              <el-tag size="small" type="warning" effect="plain">{{ it.category }}</el-tag></b>
            <span class="price">{{ money(it.subtotal ?? it.price * it.quantity) }}</span>
          </div>
          <div class="muted">{{ it.reason }}</div>
          <div class="row" style="margin-top:8px">
            <el-button v-if="mode !== 'public'" size="small" type="primary" plain :loading="acting" @click="onAdd(it)">加入购物车</el-button>
            <el-button v-if="mode !== 'merchant'" size="small" :loading="acting" @click="onPropose(it)">发起公共投票</el-button>
          </div>
        </div>
        <template v-if="items.length">
          <div class="spread" style="margin-top:12px"><span>预估总价</span><span class="price" style="font-size:22px">{{ money(result.totalEstimate) }}</span></div>
          <p class="muted">{{ result.note }}</p>
          <div class="row">
            <el-button v-if="mode !== 'public'" type="primary" size="large" :loading="acting" @click="onAddAll">一键全部加入购物车</el-button>
            <el-button v-if="mode === 'public'" type="primary" size="large" :loading="acting" @click="onProposeAll">全部发起公共投票</el-button>
            <el-button size="large" :loading="loading" @click="generate">🔄 换一批</el-button>
          </div>
          <p class="muted" style="margin-top:8px">AI 只做推荐，加入/投票由你点击确认，不会自动下单。</p>
        </template>
      </template>
      <div v-else-if="loading" class="muted" style="text-align:center;padding:24px">AI 正在按人数、预算和忌口搭配…</div>
    </div>
  </el-dialog>
</template>
<style scoped>
.opt-row{display:flex;align-items:center;gap:10px;flex-wrap:wrap;margin-bottom:12px}
.opt-label{font-weight:700;width:40px}
.ai-item{background:#FFF6EC;border:1px solid #F0E2D0;border-radius:12px;padding:12px 14px;margin-bottom:10px}
@media(max-width:640px){.ai-dialog{width:94vw !important}}
</style>
