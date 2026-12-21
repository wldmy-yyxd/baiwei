<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { adminApi } from '../api'
import { listOf, money, roleMap, afterTypeMap, afterStatusMap, tagType } from '../utils'

const tab = ref('stats')
const stats = ref<any>({}); const users = ref<any[]>([]); const merchants = ref<any[]>([])
const announcements = ref<any[]>([]); const helpDocs = ref<any[]>([]); const auditLogs = ref<any[]>([]); const afterSales = ref<any[]>([])
const keyword = ref('')
const merchantVisible = ref(false)
const merchantForm = reactive<any>({ username: '', password: '', merchantName: '', intro: '', phone: '' })
const docVisible = ref(false); const docKind = ref<'announcement' | 'help'>('announcement')
const docForm = reactive<any>({ id: undefined, title: '', content: '' })

async function loadAll() {
  const rs = await Promise.allSettled([adminApi.stats(), adminApi.users(keyword.value), adminApi.merchants(), adminApi.announcements(), adminApi.helpDocs(), adminApi.auditLogs(), adminApi.afterSales()])
  const [s, u, m, a, h, l, as] = rs
  if (s.status === 'fulfilled') stats.value = s.value
  if (u.status === 'fulfilled') users.value = listOf(u.value)
  if (m.status === 'fulfilled') merchants.value = listOf(m.value)
  if (a.status === 'fulfilled') announcements.value = listOf(a.value)
  if (h.status === 'fulfilled') helpDocs.value = listOf(h.value)
  if (l.status === 'fulfilled') auditLogs.value = listOf(l.value)
  if (as.status === 'fulfilled') afterSales.value = listOf(as.value)
}
onMounted(loadAll)
const isEnabled = (r: any) => r.enabled !== undefined ? r.enabled : (r.status === undefined || r.status === 'ENABLED' || r.status === 1 || r.status === true)
async function toggleUser(u: any) { await adminApi.toggleUser(u.id); ElMessage.success('已切换用户状态'); loadAll() }
async function toggleMerchant(m: any) { await adminApi.toggleMerchant(m.id); ElMessage.success('已切换商家状态'); loadAll() }
async function createMerchant() {
  if (!/^[A-Za-z0-9_]{4,20}$/.test(merchantForm.username)) return ElMessage.warning('商家账号 4-20 位字母/数字/下划线')
  if (!/^(?=.*[A-Za-z])(?=.*\d).{8,20}$/.test(merchantForm.password)) return ElMessage.warning('密码 8-20 位且含字母和数字')
  if (!merchantForm.merchantName.trim()) return ElMessage.warning('请输入商家名称')
  await adminApi.createMerchant({ ...merchantForm }); merchantVisible.value = false
  Object.assign(merchantForm, { username: '', password: '', merchantName: '', intro: '', phone: '' })
  ElMessage.success('商家账号已创建'); loadAll()
}
function editDoc(kind: 'announcement' | 'help', d?: any) { docKind.value = kind; Object.assign(docForm, d ? { ...d } : { id: undefined, title: '', content: '' }); docVisible.value = true }
async function saveDoc() {
  if (!docForm.title.trim() || !docForm.content.trim()) return ElMessage.warning('标题和内容必填')
  const body = { title: docForm.title, content: docForm.content }
  if (docKind.value === 'announcement') docForm.id ? await adminApi.updateAnnouncement(docForm.id, body) : await adminApi.createAnnouncement(body)
  else docForm.id ? await adminApi.updateHelpDoc(docForm.id, body) : await adminApi.createHelpDoc(body)
  docVisible.value = false; ElMessage.success('已保存'); loadAll()
}
async function delDoc(kind: string, d: any) {
  await ElMessageBox.confirm(`删除「${d.title}」？`, '确认', { type: 'warning' })
  kind === 'announcement' ? await adminApi.deleteAnnouncement(d.id) : await adminApi.deleteHelpDoc(d.id); loadAll()
}
async function handleAs(a: any, action: string) {
  const { value } = await ElMessageBox.prompt('介入处理意见（选填）', '售后介入')
  await adminApi.handleAfterSale(a.id, { action, opinion: value || '' }); ElMessage.success('已处理'); loadAll()
}
</script>
<template>
  <main class="page">
    <h1>管理员后台</h1>
    <el-tabs v-model="tab" type="border-card" style="border-radius:14px;margin-top:12px">
      <el-tab-pane label="数据统计" name="stats">
        <div class="grid" style="grid-template-columns:repeat(auto-fill,minmax(200px,1fr))">
          <div class="card"><div class="muted">注册用户</div><div class="stat-num">{{ stats.userCount ?? '—' }}</div></div>
          <div class="card"><div class="muted">入驻商家</div><div class="stat-num">{{ stats.merchantCount ?? '—' }}</div></div>
          <div class="card"><div class="muted">聚餐房间</div><div class="stat-num">{{ stats.roomCount ?? '—' }}</div></div>
          <div class="card"><div class="muted">订单总数</div><div class="stat-num">{{ stats.orderCount ?? '—' }}</div></div>
          <div class="card"><div class="muted">订单总金额</div><div class="stat-num">{{ money(stats.orderAmount) }}</div></div>
        </div>
        <el-button style="margin-top:16px" @click="loadAll">刷新统计</el-button>
      </el-tab-pane>

      <el-tab-pane label="用户管理" name="users">
        <div class="row"><el-input v-model="keyword" placeholder="搜索用户名/昵称" style="width:240px" clearable @keyup.enter="loadAll" />
          <el-button type="primary" @click="loadAll">搜索</el-button></div>
        <el-table :data="users" style="margin-top:12px">
          <el-table-column prop="id" label="ID" width="70" /><el-table-column prop="username" label="用户名" />
          <el-table-column prop="nickname" label="昵称" />
          <el-table-column label="角色"><template #default="{ row }"><el-tag type="warning">{{ roleMap[row.role] || row.role }}</el-tag></template></el-table-column>
          <el-table-column prop="phone" label="手机号" />
          <el-table-column label="状态"><template #default="{ row }"><el-tag :type="isEnabled(row) ? 'success' : 'danger'">{{ isEnabled(row) ? '启用' : '停用' }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="140"><template #default="{ row }">
            <el-button size="small" :type="isEnabled(row) ? 'danger' : 'success'" plain @click="toggleUser(row)">{{ isEnabled(row) ? '停用' : '启用' }}</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="商家管理" name="merchants">
        <div class="spread"><span class="muted">共 {{ merchants.length }} 个商家</span>
          <el-button type="primary" @click="merchantVisible = true">＋ 创建商家账号</el-button></div>
        <el-table :data="merchants" style="margin-top:12px">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column label="商家名称"><template #default="{ row }">{{ row.name || row.merchantName }}</template></el-table-column>
          <el-table-column prop="username" label="商家账号" /><el-table-column prop="phone" label="电话" />
          <el-table-column label="营业"><template #default="{ row }"><el-tag :type="row.open ? 'success' : 'info'">{{ row.open ? '营业中' : '已打烊' }}</el-tag></template></el-table-column>
          <el-table-column label="状态"><template #default="{ row }"><el-tag :type="isEnabled(row) ? 'success' : 'danger'">{{ isEnabled(row) ? '启用' : '停用' }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="140"><template #default="{ row }">
            <el-button size="small" :type="isEnabled(row) ? 'danger' : 'success'" plain @click="toggleMerchant(row)">{{ isEnabled(row) ? '停用' : '启用' }}</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="公告管理" name="ann">
        <div class="spread"><span class="muted">公告展示在首页</span><el-button type="primary" @click="editDoc('announcement')">＋ 发布公告</el-button></div>
        <el-table :data="announcements" style="margin-top:12px">
          <el-table-column prop="title" label="标题" width="240" /><el-table-column prop="content" label="内容" />
          <el-table-column prop="createdAt" label="时间" width="170" />
          <el-table-column label="操作" width="170"><template #default="{ row }">
            <el-button size="small" @click="editDoc('announcement', row)">编辑</el-button>
            <el-button size="small" type="danger" plain @click="delDoc('announcement', row)">删除</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="帮助文档(AI知识库)" name="help">
        <div class="spread"><span class="muted">帮助文档作为 AI 助手知识库</span><el-button type="primary" @click="editDoc('help')">＋ 新增文档</el-button></div>
        <el-table :data="helpDocs" style="margin-top:12px">
          <el-table-column prop="title" label="标题" width="240" /><el-table-column prop="content" label="内容" />
          <el-table-column label="操作" width="170"><template #default="{ row }">
            <el-button size="small" @click="editDoc('help', row)">编辑</el-button>
            <el-button size="small" type="danger" plain @click="delDoc('help', row)">删除</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="售后介入" name="after">
        <el-table :data="afterSales">
          <el-table-column label="订单"><template #default="{ row }">#{{ row.orderId }} {{ row.dishName || '' }}</template></el-table-column>
          <el-table-column label="类型"><template #default="{ row }"><el-tag type="warning">{{ afterTypeMap[row.type] || row.type }}</el-tag></template></el-table-column>
          <el-table-column prop="description" label="描述" /><el-table-column prop="createdAt" label="申请时间" />
          <el-table-column label="状态"><template #default="{ row }"><el-tag :type="tagType(row.status)">{{ afterStatusMap[row.status] || row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="260"><template #default="{ row }">
            <el-button v-if="row.status === 'PENDING'" size="small" type="primary" @click="handleAs(row, 'START')">介入处理</el-button>
            <el-button v-if="row.status !== 'DONE' && row.status !== 'REJECTED'" size="small" type="success" @click="handleAs(row, 'DONE')">处理完成</el-button>
            <el-button v-if="row.status !== 'DONE' && row.status !== 'REJECTED'" size="small" type="danger" plain @click="handleAs(row, 'REJECT')">驳回</el-button>
          </template></el-table-column>
        </el-table>
        <el-empty v-if="!afterSales.length" description="暂无售后" />
      </el-tab-pane>

      <el-tab-pane label="审计日志" name="audit">
        <el-table :data="auditLogs">
          <el-table-column prop="id" label="ID" width="70" />
          <el-table-column label="操作人"><template #default="{ row }">{{ row.username || row.operatorName || row.userId || '—' }}</template></el-table-column>
          <el-table-column label="动作"><template #default="{ row }">{{ row.action || row.operation || '—' }}</template></el-table-column>
          <el-table-column label="详情"><template #default="{ row }">{{ row.detail || row.description || row.content || '—' }}</template></el-table-column>
          <el-table-column prop="createdAt" label="时间" width="180" />
        </el-table>
        <el-empty v-if="!auditLogs.length" description="暂无审计日志" />
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="merchantVisible" title="创建商家账号" width="460px">
      <el-form label-width="92px">
        <el-form-item label="商家账号"><el-input v-model="merchantForm.username" placeholder="4-20 位字母/数字/下划线" /></el-form-item>
        <el-form-item label="初始密码"><el-input v-model="merchantForm.password" type="password" show-password placeholder="8-20 位含字母数字" /></el-form-item>
        <el-form-item label="商家名称"><el-input v-model="merchantForm.merchantName" /></el-form-item>
        <el-form-item label="商家介绍"><el-input v-model="merchantForm.intro" type="textarea" :rows="2" /></el-form-item>
        <el-form-item label="联系电话"><el-input v-model="merchantForm.phone" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="merchantVisible = false">取消</el-button><el-button type="primary" @click="createMerchant">创建商家</el-button></template>
    </el-dialog>

    <el-dialog v-model="docVisible" :title="(docForm.id ? '编辑' : '新增') + (docKind === 'announcement' ? '公告' : '帮助文档')" width="520px">
      <el-form label-width="64px">
        <el-form-item label="标题"><el-input v-model="docForm.title" /></el-form-item>
        <el-form-item label="内容"><el-input v-model="docForm.content" type="textarea" :rows="6" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="docVisible = false">取消</el-button><el-button type="primary" @click="saveDoc">保存</el-button></template>
    </el-dialog>
  </main>
</template>
