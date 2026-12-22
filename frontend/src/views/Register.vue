<script setup lang="ts">
import { reactive, ref } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { authApi } from '../api'
import { useUserStore } from '../stores/user'

const router = useRouter(); const store = useUserStore()
const form = reactive({ username: '', password: '', confirm: '', nickname: '' })
const loading = ref(false); const formRef = ref()
const rules = {
  username: [{ required: true, message: '请输入用户名', trigger: 'blur' }, { pattern: /^[A-Za-z0-9_]{4,20}$/, message: '用户名 4-20 位字母/数字/下划线', trigger: 'blur' }],
  password: [{ required: true, message: '请输入密码', trigger: 'blur' }, { pattern: /^(?=.*[A-Za-z])(?=.*\d).{8,20}$/, message: '密码 8-20 位且含字母和数字', trigger: 'blur' }],
  confirm: [{ validator: (_: any, v: string, cb: any) => v === form.password ? cb() : cb(new Error('两次密码不一致')), trigger: 'blur' }],
}
async function submit() {
  if (loading.value) return
  loading.value = true
  try { await formRef.value.validate() } catch { loading.value = false; return }
  try {
    await authApi.register({ username: form.username, password: form.password, nickname: form.nickname || undefined })
    await store.login(form.username, form.password)
    ElMessage.success('注册成功，已自动登录'); router.push('/')
  } finally { loading.value = false }
}
</script>
<template>
  <main class="auth-wrap"><div class="card auth-card">
    <h1 style="text-align:center;color:#C0392B">加入百味成席</h1>
    <p class="muted" style="text-align:center;margin-bottom:20px">注册后即可创建聚餐房间、与好友协同点餐</p>
    <el-form ref="formRef" :model="form" :rules="rules" label-position="top" @keyup.enter="submit">
      <el-form-item label="用户名（4-20 位）" prop="username"><el-input v-model="form.username" size="large" placeholder="字母/数字/下划线" /></el-form-item>
      <el-form-item label="昵称（可选）"><el-input v-model="form.nickname" size="large" placeholder="如：小明" /></el-form-item>
      <el-form-item label="密码（8-20 位，含字母和数字）" prop="password"><el-input v-model="form.password" type="password" show-password size="large" /></el-form-item>
      <el-form-item label="确认密码" prop="confirm"><el-input v-model="form.confirm" type="password" show-password size="large" /></el-form-item>
      <el-button type="primary" size="large" style="width:100%" :loading="loading" @click="submit">注册并登录</el-button>
    </el-form>
    <p class="muted" style="text-align:center;margin-top:16px">已有账号？<router-link to="/login">去登录</router-link></p>
  </div></main>
</template>
