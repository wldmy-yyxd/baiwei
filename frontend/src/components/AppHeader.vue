<script setup lang="ts">
import { ref, computed, onMounted, watch } from 'vue'
import { useRouter, useRoute } from 'vue-router'
import { Bell } from '@element-plus/icons-vue'
import { ElMessage } from 'element-plus'
import { useUserStore } from '../stores/user'
import { notifyApi } from '../api'
import { listOf, roleMap } from '../utils'

const router = useRouter(); const route = useRoute(); const store = useUserStore()
const notes = ref<any[]>([]); const drawer = ref(false)
const unread = computed(() => notes.value.filter(n => !(n.read ?? n.isRead)).length)
async function loadNotes() { if (!store.isLogin) return; try { notes.value = listOf(await notifyApi.list()) } catch { /* 静默 */ } }
async function markRead(n: any) { if (n.read ?? n.isRead) return; try { await notifyApi.read(n.id); n.read = true; n.isRead = true } catch {} }
async function markAll() { for (const n of notes.value) await markRead(n); ElMessage.success('已全部标记已读') }
async function logout() { await store.logout(); notes.value = []; router.push('/'); ElMessage.success('已退出登录') }
onMounted(loadNotes); watch(() => route.path, loadNotes)
</script>
<template>
  <header class="header">
    <div class="inner">
      <router-link to="/" class="logo">🍲 百味成席</router-link>
      <nav class="nav">
        <router-link to="/">首页</router-link>
        <template v-if="store.isLogin">
          <router-link v-if="store.role === 'USER'" to="/rooms">我的房间</router-link>
          <router-link v-if="store.role === 'USER'" to="/orders">我的订单</router-link>
          <router-link to="/ai">AI 服务中心</router-link>
          <router-link v-if="store.role === 'MERCHANT'" to="/merchant">商家后台</router-link>
          <router-link v-if="store.role === 'ADMIN'" to="/admin">管理员后台</router-link>
          <router-link to="/profile">个人中心</router-link>
        </template>
      </nav>
      <div class="row">
        <template v-if="store.isLogin">
          <el-badge :value="unread" :hidden="!unread">
            <el-button circle :icon="Bell" @click="drawer = true; loadNotes()" />
          </el-badge>
          <span class="user">{{ store.displayName }}<el-tag size="small" type="warning" style="margin-left:6px">{{ roleMap[store.role] || store.role }}</el-tag></span>
          <el-button text @click="logout">退出登录</el-button>
        </template>
        <template v-else>
          <el-button text @click="router.push('/login')">登录</el-button>
          <el-button type="primary" @click="router.push('/register')">注册</el-button>
        </template>
      </div>
    </div>
    <el-drawer v-model="drawer" title="通知" size="360px">
      <div class="spread" style="margin-bottom:10px"><span class="muted">未读 {{ unread }} 条</span><el-button size="small" text type="primary" @click="markAll">全部已读</el-button></div>
      <el-empty v-if="!notes.length" description="暂无通知" />
      <div v-for="n in notes" :key="n.id" class="note" :class="{ unread: !(n.read ?? n.isRead) }" @click="markRead(n)">
        <div class="spread"><b>{{ n.title || '通知' }}</b><el-tag v-if="!(n.read ?? n.isRead)" size="small" type="danger">未读</el-tag></div>
        <p class="muted" style="margin:6px 0">{{ n.content }}</p>
        <span class="muted">{{ n.createdAt || '' }}</span>
      </div>
    </el-drawer>
  </header>
</template>
<style scoped>
.header{position:sticky;top:0;z-index:100;background:rgba(255,253,248,.95);backdrop-filter:blur(6px);border-bottom:1px solid #F0E2D0}
.inner{max-width:1240px;margin:0 auto;padding:10px 16px;display:flex;align-items:center;gap:22px;flex-wrap:wrap}
.logo{font-size:21px;font-weight:800;letter-spacing:2px;color:#C0392B}
.nav{display:flex;gap:18px;flex:1;flex-wrap:wrap}
.nav a{color:#3E2723;font-weight:500}
.nav a.router-link-exact-active{color:#C0392B}
.user{font-size:14px}
.note{border:1px solid #F0E2D0;border-radius:12px;padding:12px;margin-bottom:10px;cursor:pointer;background:#FFFDF8}
.note.unread{border-left:4px solid #C0392B;background:#FFF6EC}
@media(max-width:768px){.user{display:none}.nav{gap:12px;font-size:14px}}
</style>
