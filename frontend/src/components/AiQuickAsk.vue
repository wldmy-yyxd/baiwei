<script setup lang="ts">
import { ref } from 'vue'
import AiSourceTag from './AiSourceTag.vue'

/** Preset-question AI card + optional free-text question. Chips stay primary. */
const props = defineProps<{
  title?: string
  questions: { label: string; key: string }[]
  ask: (key: string, extraRequirement?: string) => Promise<any>
  autoKey?: string
  placeholder?: string
}>()
const loading = ref(false)
const active = ref('')
const answer = ref<any>(null)
const error = ref('')
const extra = ref('')

async function run(key: string) {
  if (loading.value) return
  if (key === 'free' && !extra.value.trim()) return
  active.value = key; loading.value = true; error.value = ''
  try { answer.value = await props.ask(key, extra.value.trim().slice(0, 200)) }
  catch (e: any) { error.value = e?.message || 'AI 暂时不可用（每分钟限 10 次），请稍后再试'; answer.value = null }
  finally { loading.value = false }
}
if (props.autoKey) run(props.autoKey)
defineExpose({ run })
</script>
<template>
  <div class="card ai-card">
    <div class="spread">
      <h3 style="margin:0">🤖 {{ title || 'AI 助手' }}</h3>
      <AiSourceTag :source="answer?.source" />
    </div>
    <div class="row" style="margin-top:12px">
      <el-button v-for="q in questions" :key="q.key" round
        :type="active === q.key ? 'primary' : ''" :loading="loading && active === q.key"
        @click="run(q.key)">{{ q.label }}</el-button>
    </div>
    <div class="row" style="margin-top:12px;align-items:flex-start">
      <el-input v-model="extra" :placeholder="placeholder || '也可以直接写你的要求或问题（可选）'"
        maxlength="200" show-word-limit clearable style="flex:1;min-width:220px" @keyup.enter="run('free')" />
      <el-button type="primary" plain :disabled="!extra.trim()" :loading="loading && active === 'free'"
        @click="run('free')">按我的要求问</el-button>
    </div>
    <div v-loading="loading" style="min-height:24px">
      <el-alert v-if="error" type="warning" :closable="false" show-icon :title="error" style="margin-top:12px" />
      <template v-else-if="answer">
        <p class="answer">{{ answer.reply || answer.advice }}</p>
        <ul v-if="answer.suggestions?.length" class="suggestions">
          <li v-for="(s, i) in answer.suggestions" :key="i">{{ s }}</li>
        </ul>
        <slot :answer="answer" />
      </template>
      <p v-else-if="!loading" class="muted" style="margin-top:10px">点上面的预设问题立刻出答案；要求比较特别时，也可以在输入框里自己写。</p>
    </div>
  </div>
</template>
<style scoped>
.ai-card{background:linear-gradient(180deg,#FFF6EC,#FFFDF8);border-color:#F3D9B8}
.answer{white-space:pre-wrap;line-height:1.75;margin:12px 0 0}
.suggestions{margin:8px 0 0;padding-left:20px;line-height:1.8;color:#8D6E63;font-size:14px}
</style>
