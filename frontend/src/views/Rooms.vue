<script setup lang="ts">
import { ref, onMounted } from 'vue'
import { useRouter } from 'vue-router'
import { ElMessage } from 'element-plus'
import { roomApi } from '../api'
import { listOf, money, diningMap, roomStatusMap, tagType, copyText } from '../utils'
import CreateRoomDialog from '../components/CreateRoomDialog.vue'

const router = useRouter()
const rooms = ref<any[]>([]); const loading = ref(false); const showCreate = ref(false); const inviteCode = ref('')
async function load() { loading.value = true; try { rooms.value = listOf(await roomApi.mine()) } finally { loading.value = false } }
async function join() {
  if (!inviteCode.value.trim()) return ElMessage.warning('请输入邀请码')
  const room: any = await roomApi.join(inviteCode.value.trim())
  ElMessage.success('加入成功'); router.push(`/rooms/${room.id}`)
}
async function copy(code: string) { await copyText(code); ElMessage.success('邀请码已复制') }
onMounted(load)
</script>
<template>
  <main class="page">
    <div class="spread"><h1>我的房间</h1>
      <div class="row">
        <el-input v-model="inviteCode" placeholder="输入邀请码加入" style="width:190px" clearable @keyup.enter="join" />
        <el-button @click="join">邀请码加入</el-button>
        <el-button type="primary" @click="showCreate = true">＋ 创建房间</el-button>
      </div>
    </div>
    <div v-loading="loading" class="grid grid-3" style="margin-top:16px">
      <div v-for="r in rooms" :key="r.id" class="card room" @click="router.push(`/rooms/${r.id}`)">
        <div class="spread"><h3>{{ r.name }}</h3><el-tag :type="tagType(r.status)">{{ roomStatusMap[r.status] || r.status }}</el-tag></div>
        <p class="muted">{{ r.merchantName || ('商家 #' + r.merchantId) }} · {{ diningMap[r.diningType] || r.diningType }} · 计划 {{ r.plannedCount }} 人</p>
        <p class="muted">预算 {{ money(r.budget) }} · 截止 {{ r.deadline }}</p>
        <div class="spread">
          <span>邀请码 <b style="letter-spacing:2px;color:#C0392B">{{ r.inviteCode }}</b></span>
          <el-button size="small" text type="primary" @click.stop="copy(r.inviteCode)">复制</el-button>
        </div>
        <el-button type="primary" plain style="width:100%;margin-top:10px">{{ r.status === 'ORDERING' ? '进入协同点餐' : '查看房间' }}</el-button>
      </div>
    </div>
    <el-empty v-if="!loading && !rooms.length" description="还没有房间，创建一个邀请好友一起点餐吧">
      <el-button type="primary" @click="showCreate = true">创建房间</el-button>
    </el-empty>
    <CreateRoomDialog v-model="showCreate" />
  </main>
</template>
<style scoped>.room{cursor:pointer}</style>
