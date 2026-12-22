<script setup lang="ts">
import { reactive, ref, watch } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { publicApi, roomApi } from '../api'
import { listOf, diningMap, arrOf } from '../utils'

const props = defineProps<{ modelValue: boolean; merchantId?: number }>()
const emit = defineEmits(['update:modelValue'])
const router = useRouter()
const merchants = ref<any[]>([]); const loading = ref(false); const formRef = ref()
function defaultDeadline() { const d = new Date(Date.now() + 2 * 3600e3); const p = (n: number) => String(n).padStart(2, '0'); return `${d.getFullYear()}-${p(d.getMonth() + 1)}-${p(d.getDate())} ${p(d.getHours())}:${p(d.getMinutes())}:00` }
const form = reactive<any>({ name: '', merchantId: undefined, diningType: 'DINE_IN', plannedCount: 4, budget: 300, deadline: defaultDeadline() })
watch(() => props.modelValue, async v => {
  if (!v) return
  merchants.value = listOf(await publicApi.merchants())
  form.merchantId = props.merchantId || merchants.value.find(m => m.open)?.id || merchants.value[0]?.id
  form.deadline = defaultDeadline()
  if (!form.name) form.name = '周末聚餐'
})
const rules = { name: [{ required: true, message: '请输入房间名称', trigger: 'blur' }], merchantId: [{ required: true, message: '请选择商家', trigger: 'change' }], deadline: [{ required: true, message: '请选择截止时间', trigger: 'change' }] }
async function submit() {
  if (loading.value) return
  loading.value = true
  try { await formRef.value.validate() } catch { loading.value = false; return }
  try {
    const room: any = await roomApi.create({ ...form, budget: Number(form.budget) })
    ElMessage.success(`房间创建成功，邀请码 ${room.inviteCode}`)
    emit('update:modelValue', false); router.push(`/rooms/${room.id}`)
  } finally { loading.value = false }
}
</script>
<template>
  <el-dialog :model-value="modelValue" title="创建聚餐房间" width="480px" @update:model-value="emit('update:modelValue', $event)">
    <el-form ref="formRef" :model="form" :rules="rules" label-width="92px">
      <el-form-item label="房间名称" prop="name"><el-input v-model="form.name" placeholder="如：周五部门聚餐" /></el-form-item>
      <el-form-item label="选择商家" prop="merchantId">
        <el-select v-model="form.merchantId" style="width:100%" placeholder="请选择商家">
          <el-option v-for="m in merchants" :key="m.id" :label="`${m.name}${m.open ? '' : '（已打烊）'}`" :value="m.id" :disabled="!m.open" />
        </el-select>
      </el-form-item>
      <el-form-item label="用餐方式">
        <el-radio-group v-model="form.diningType">
          <el-radio-button value="DINE_IN">{{ diningMap.DINE_IN }}</el-radio-button>
          <el-radio-button value="TAKEAWAY">{{ diningMap.TAKEAWAY }}</el-radio-button>
        </el-radio-group>
        <span class="muted" style="margin-left:8px" v-if="merchants.find(m => m.id === form.merchantId)">支持：{{ arrOf(merchants.find(m => m.id === form.merchantId)?.diningTypes).map(d => diningMap[d] || d).join(' / ') }}</span>
      </el-form-item>
      <el-form-item label="计划人数"><el-input-number v-model="form.plannedCount" :min="2" :max="8" /> <span class="muted">2-8 人</span></el-form-item>
      <el-form-item label="总预算(元)"><el-input-number v-model="form.budget" :min="1" :precision="2" :step="50" /></el-form-item>
      <el-form-item label="点餐截止" prop="deadline">
        <el-date-picker v-model="form.deadline" type="datetime" value-format="YYYY-MM-DD HH:mm:ss" format="YYYY-MM-DD HH:mm" style="width:100%" />
      </el-form-item>
    </el-form>
    <template #footer>
      <el-button @click="emit('update:modelValue', false)">取消</el-button>
      <el-button type="primary" :loading="loading" @click="submit">创建并进入房间</el-button>
    </template>
  </el-dialog>
</template>
