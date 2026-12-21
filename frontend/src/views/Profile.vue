<script setup lang="ts">
import { reactive, ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage, ElMessageBox } from 'element-plus'
import { authApi } from '../api'
import { arrOf, tasteMap, roleMap } from '../utils'
import { useUserStore } from '../stores/user'

const router = useRouter(); const store = useUserStore()
const form = reactive<any>({ nickname: '', phone: '', avatar: '', taste: 'ANY', avoidTags: [], allergyTags: [], prefRemark: '' })
const avoidOptions = ['不吃香菜', '不吃葱', '不吃蒜', '不吃姜', '忌辣', '忌油腻', '不吃内脏', '素食']
const allergyOptions = ['花生过敏', '海鲜过敏', '牛奶过敏', '鸡蛋过敏', '大豆过敏', '麸质过敏', '坚果过敏']
const loading = ref(false)
async function load() {
  const u: any = await store.fetchMe()
  Object.assign(form, { nickname: u.nickname || '', phone: u.phone || '', avatar: u.avatar || '', taste: u.taste || 'ANY', avoidTags: arrOf(u.avoidTags), allergyTags: arrOf(u.allergyTags), prefRemark: u.prefRemark || '' })
}
async function save() {
  loading.value = true
  try { const u: any = await authApi.updateProfile({ ...form }); if (u?.id) store.setUser({ ...store.user, ...u }); else await load(); ElMessage.success('资料已保存') }
  finally { loading.value = false }
}
async function cancelAccount() {
  await ElMessageBox.confirm('注销后账号将无法登录（有待支付账单或处理中售后时会被拒绝）。确定注销吗？', '注销账号', { type: 'warning', confirmButtonText: '确认注销' })
  await authApi.cancel(); await store.logout(); ElMessage.success('账号已注销'); router.push('/')
}
onMounted(load)
</script>
<template>
  <main class="page" style="max-width:820px">
    <h1>个人中心</h1>
    <div class="card" style="margin-bottom:16px">
      <div class="row">
        <el-avatar :size="56" :src="form.avatar || undefined" style="background:#C0392B;font-size:22px">{{ (store.displayName || '百')[0] }}</el-avatar>
        <div><b style="font-size:19px">{{ store.displayName }}</b>
          <div class="muted">账号 {{ store.user?.username }} · <el-tag size="small" type="warning">{{ roleMap[store.role] }}</el-tag></div></div>
        <span style="flex:1" />
        <el-button type="primary" plain @click="router.push('/orders')">我的订单</el-button>
        <el-button plain @click="router.push('/rooms')">我的房间</el-button>
      </div>
    </div>
    <div class="card">
      <h3>资料与饮食偏好</h3>
      <p class="muted">偏好会用于 AI 推荐与协同点餐提醒（如过敏、忌口）。</p>
      <el-form label-width="96px" style="margin-top:14px">
        <el-form-item label="昵称"><el-input v-model="form.nickname" /></el-form-item>
        <el-form-item label="手机号"><el-input v-model="form.phone" placeholder="选填" /></el-form-item>
        <el-form-item label="头像 URL"><el-input v-model="form.avatar" placeholder="选填，图片链接" /></el-form-item>
        <el-form-item label="口味偏好">
          <el-radio-group v-model="form.taste">
            <el-radio-button v-for="(label, v) in tasteMap" :key="v" :value="v">{{ label }}</el-radio-button>
          </el-radio-group>
        </el-form-item>
        <el-form-item label="忌口标签">
          <el-select v-model="form.avoidTags" multiple filterable allow-create default-first-option style="width:100%" placeholder="选择或输入后回车">
            <el-option v-for="o in avoidOptions" :key="o" :label="o" :value="o" />
          </el-select>
        </el-form-item>
        <el-form-item label="过敏标签">
          <el-select v-model="form.allergyTags" multiple filterable allow-create default-first-option style="width:100%" placeholder="选择或输入后回车">
            <el-option v-for="o in allergyOptions" :key="o" :label="o" :value="o" />
          </el-select>
        </el-form-item>
        <el-form-item label="偏好备注"><el-input v-model="form.prefRemark" type="textarea" :rows="3" placeholder="如：喜欢少油少盐，主食偏好米饭" /></el-form-item>
        <el-form-item><el-button type="primary" :loading="loading" @click="save">保存资料</el-button></el-form-item>
      </el-form>
    </div>
    <div class="card" style="margin-top:16px;border-color:#F2C6C0">
      <div class="spread"><div><b>注销账号</b><div class="muted">逻辑注销，有待支付账单或处理中售后时无法注销。</div></div>
      <el-button type="danger" plain @click="cancelAccount">注销按钮</el-button></div>
    </div>
  </main>
</template>
