<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'

const router = useRouter(); const route = useRoute(); const store = useUserStore()
const form = reactive({ username: '', password: '' }); const loading = ref(false); const formRef = ref()
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }, { min: 4, max: 20, message: '用户名 4-20 位', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }],
}
// Demo one-click fill: local demo only. Build with VITE_DEMO_ENABLED=false to strip it.
const demoEnabled = import.meta.env.VITE_DEMO_ENABLED !== 'false'
const demos = demoEnabled ? [
  { label: '普通用户 user1 / user123456', u: 'user1', p: 'user123456' },
  { label: '普通用户 user2 / user123456', u: 'user2', p: 'user123456' },
  { label: '商家 merchant1 / merchant123', u: 'merchant1', p: 'merchant123' },
  { label: '管理员 admin / admin123', u: 'admin', p: 'admin123' },
] : []
function fill(d: any) { form.username = d.u; form.password = d.p }
async function submit() {
  if (loading.value) return
  loading.value = true
  try { await formRef.value.validate() } catch { loading.value = false; return }
  try {
    const user = await store.login(form.username, form.password)
    ElMessage.success(`欢迎回来，${user.nickname || user.username}`)
    const redirect = route.query.redirect as string
    router.push(redirect || (user.role === 'MERCHANT' ? '/merchant' : user.role === 'ADMIN' ? '/admin' : '/'))
  } finally { loading.value = false }
}
</script>
<template>
  <main class="auth-wrap"><div class="card auth-card">
    <h1 style="text-align:center;color:#C0392B">🍲 百味成席</h1>
    <p class="muted" style="text-align:center;margin-bottom:20px">百人有百味，智选成一席</p>
    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
      <el-form-item label="用户名" prop="username"><el-input v-model="form.username" placeholder="请输入用户名" size="large" /></el-form-item>
      <el-form-item label="密码" prop="password"><el-input v-model="form.password" type="password" show-password placeholder="请输入密码" size="large" /></el-form-item>
      <el-button type="primary" size="large" style="width:100%" :loading="loading" @click="submit">登录</el-button>
    </el-form>
    <div v-if="demoEnabled" class="demo-box" style="margin-top:18px">
      <b>演示账号（点击填充）：</b><br />
      <template v-for="d in demos" :key="d.u"><el-link type="primary" @click="fill(d)">{{ d.label }}</el-link><br /></template>
    </div>
    <p class="muted" style="text-align:center;margin-top:16px">还没有账号？<router-link to="/register">立即注册</router-link></p>
  </div></main>
</template>
