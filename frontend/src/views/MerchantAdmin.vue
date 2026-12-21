<script setup lang="ts">
import { ref, reactive, onMounted } from 'vue'
import { ElMessage, ElMessageBox } from 'element-plus'
import { merchantApi } from '../api'
import { listOf, money, diningMap, payMap, fulfillMap, afterTypeMap, afterStatusMap, tagType, orderTotal, arrOf } from '../utils'

const tab = ref('orders')
const profile = reactive<any>({ name: '', intro: '', phone: '', open: true, diningTypes: ['DINE_IN'], packagingFee: 2 })
const categories = ref<any[]>([]); const dishes = ref<any[]>([]); const orders = ref<any[]>([]); const afterSales = ref<any[]>([])
const catForm = reactive<any>({ id: undefined, name: '' }); const catVisible = ref(false)
const dishVisible = ref(false)
const dishForm = reactive<any>({ id: undefined, name: '', categoryId: undefined, description: '', tags: [], onSale: true, stockEnabled: false, stock: 0, specs: [{ name: '标准份', price: 10 }] })
const orderDetail = ref<any>(null); const orderVisible = ref(false)

async function loadAll() {
  const [p, c, d, o, a] = await Promise.allSettled([merchantApi.profile(), merchantApi.categories(), merchantApi.dishes(), merchantApi.orders(), merchantApi.afterSales()])
  if (p.status === 'fulfilled') Object.assign(profile, p.value, { diningTypes: arrOf((p.value as any).diningTypes) })
  if (c.status === 'fulfilled') categories.value = listOf(c.value)
  if (d.status === 'fulfilled') dishes.value = listOf(d.value)
  if (o.status === 'fulfilled') orders.value = listOf(o.value)
  if (a.status === 'fulfilled') afterSales.value = listOf(a.value)
}
onMounted(loadAll)
async function saveProfile() { await merchantApi.updateProfile({ ...profile, packagingFee: Number(profile.packagingFee) }); ElMessage.success('商家资料已保存') }
function editCat(c?: any) { Object.assign(catForm, c ? { ...c } : { id: undefined, name: '' }); catVisible.value = true }
async function saveCat() {
  if (!catForm.name.trim()) return ElMessage.warning('请输入分类名称')
  catForm.id ? await merchantApi.updateCategory(catForm.id, { name: catForm.name }) : await merchantApi.createCategory({ name: catForm.name })
  catVisible.value = false; ElMessage.success('已保存'); loadAll()
}
async function delCat(c: any) { await ElMessageBox.confirm(`删除分类「${c.name}」？`, '确认', { type: 'warning' }); await merchantApi.deleteCategory(c.id); loadAll() }
function editDish(d?: any) {
  Object.assign(dishForm, d ? { ...d, tags: arrOf(d.tags), specs: (d.specs?.length ? d.specs : [{ name: '标准份', price: 10 }]).map((s: any) => ({ ...s })) }
    : { id: undefined, name: '', categoryId: categories.value[0]?.id, description: '', tags: [], onSale: true, stockEnabled: false, stock: 0, specs: [{ name: '标准份', price: 10 }] })
  dishVisible.value = true
}
async function saveDish() {
  if (!dishForm.name.trim() || !dishForm.categoryId) return ElMessage.warning('请填写菜品名称并选择分类')
  if (!dishForm.specs.length || dishForm.specs.some((s: any) => !s.name || !(s.price > 0))) return ElMessage.warning('规格名称必填且价格大于 0')
  const body = { ...dishForm, specs: dishForm.specs.map((s: any) => ({ ...(s.id ? { id: s.id } : {}), name: s.name, price: Number(s.price) })) }
  dishForm.id ? await merchantApi.updateDish(dishForm.id, body) : await merchantApi.createDish(body)
  dishVisible.value = false; ElMessage.success('菜品已保存'); loadAll()
}
async function delDish(d: any) { await ElMessageBox.confirm(`删除菜品「${d.name}」？`, '确认', { type: 'warning' }); await merchantApi.deleteDish(d.id); loadAll() }
async function toggleSale(d: any) { await merchantApi.toggleSale(d.id); ElMessage.success(d.onSale ? '已下架' : '已上架'); loadAll() }
async function viewOrder(o: any) { orderDetail.value = await merchantApi.order(o.id); orderVisible.value = true }
async function accept(o: any) { await merchantApi.accept(o.id); ElMessage.success('已接单，开始制作'); loadAll() }
async function complete(o: any) { await merchantApi.complete(o.id); ElMessage.success('订单已完成'); loadAll() }
async function reject(o: any) {
  const { value } = await ElMessageBox.prompt('请输入拒单原因', '拒单', { inputValidator: v => !!v?.trim() || '原因必填' })
  await merchantApi.reject(o.id, value); ElMessage.success('已拒单'); loadAll()
}
async function handleAs(a: any, action: string) {
  const { value } = await ElMessageBox.prompt('处理意见（选填）', '售后处理')
  await merchantApi.handleAfterSale(a.id, { action, opinion: value || '' }); ElMessage.success('已处理'); loadAll()
}
const catName = (id: number) => categories.value.find(c => c.id === id)?.name || ('#' + id)
</script>
<template>
  <main class="page">
    <h1>商家后台 <span class="muted" style="font-size:15px">{{ profile.name }}</span></h1>
    <el-tabs v-model="tab" type="border-card" style="border-radius:14px;margin-top:12px">
      <el-tab-pane label="订单看板" name="orders">
        <p class="muted">仅展示全员已支付的订单：待接单 → 接单制作 → 完成；也可拒单（填原因）。</p>
        <el-table :data="orders">
          <el-table-column label="订单号"><template #default="{ row }">{{ row.orderNo || row.id }}</template></el-table-column>
          <el-table-column prop="createdAt" label="下单时间" />
          <el-table-column label="用餐方式"><template #default="{ row }">{{ diningMap[row.diningType] || row.diningType || '—' }}</template></el-table-column>
          <el-table-column label="金额"><template #default="{ row }"><b>{{ money(orderTotal(row)) }}</b></template></el-table-column>
          <el-table-column label="支付状态"><template #default="{ row }"><el-tag :type="tagType(row.payStatus)">{{ payMap[row.payStatus] || row.payStatus }}</el-tag></template></el-table-column>
          <el-table-column label="履约状态"><template #default="{ row }"><el-tag :type="tagType(row.fulfillStatus)">{{ fulfillMap[row.fulfillStatus] || row.fulfillStatus }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="300">
            <template #default="{ row }">
              <el-button size="small" @click="viewOrder(row)">详情</el-button>
              <template v-if="row.fulfillStatus === 'WAITING'">
                <el-button size="small" type="primary" @click="accept(row)">接单</el-button>
                <el-button size="small" type="danger" plain @click="reject(row)">拒单</el-button>
              </template>
              <el-button v-if="row.fulfillStatus === 'COOKING'" size="small" type="success" @click="complete(row)">制作完成</el-button>
            </template>
          </el-table-column>
        </el-table>
        <el-empty v-if="!orders.length" description="暂无待处理订单" />
      </el-tab-pane>

      <el-tab-pane label="菜品管理" name="dishes">
        <div class="spread"><span class="muted">共 {{ dishes.length }} 道菜品</span><el-button type="primary" @click="editDish()">＋ 新增菜品</el-button></div>
        <el-table :data="dishes" style="margin-top:12px">
          <el-table-column prop="name" label="菜品" />
          <el-table-column label="分类"><template #default="{ row }">{{ catName(row.categoryId) }}</template></el-table-column>
          <el-table-column label="规格/价格"><template #default="{ row }">{{ (row.specs || []).map((s: any) => `${s.name} ${money(s.price)}`).join('；') }}</template></el-table-column>
          <el-table-column label="库存"><template #default="{ row }">{{ row.stockEnabled ? row.stock : '不限' }}</template></el-table-column>
          <el-table-column label="状态"><template #default="{ row }"><el-tag :type="row.onSale ? 'success' : 'info'">{{ row.onSale ? '在售' : '已下架' }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="240">
            <template #default="{ row }">
              <el-button size="small" @click="editDish(row)">编辑</el-button>
              <el-button size="small" @click="toggleSale(row)">{{ row.onSale ? '下架' : '上架' }}</el-button>
              <el-button size="small" type="danger" plain @click="delDish(row)">删除</el-button>
            </template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="分类管理" name="cats">
        <div class="spread"><span class="muted">共 {{ categories.length }} 个分类</span><el-button type="primary" @click="editCat()">＋ 新增分类</el-button></div>
        <el-table :data="categories" style="margin-top:12px">
          <el-table-column prop="id" label="ID" width="80" /><el-table-column prop="name" label="分类名称" />
          <el-table-column label="操作" width="180"><template #default="{ row }">
            <el-button size="small" @click="editCat(row)">编辑</el-button>
            <el-button size="small" type="danger" plain @click="delCat(row)">删除</el-button></template>
          </el-table-column>
        </el-table>
      </el-tab-pane>

      <el-tab-pane label="售后处理" name="after">
        <el-table :data="afterSales">
          <el-table-column label="订单"><template #default="{ row }">#{{ row.orderId }} {{ row.dishName || '' }}</template></el-table-column>
          <el-table-column label="类型"><template #default="{ row }"><el-tag type="warning">{{ afterTypeMap[row.type] || row.type }}</el-tag></template></el-table-column>
          <el-table-column prop="description" label="描述" />
          <el-table-column prop="createdAt" label="申请时间" />
          <el-table-column label="状态"><template #default="{ row }"><el-tag :type="tagType(row.status)">{{ afterStatusMap[row.status] || row.status }}</el-tag></template></el-table-column>
          <el-table-column label="操作" width="260"><template #default="{ row }">
            <el-button v-if="row.status === 'PENDING'" size="small" type="primary" @click="handleAs(row, 'START')">开始处理</el-button>
            <el-button v-if="row.status === 'PROCESSING' || row.status === 'PENDING'" size="small" type="success" @click="handleAs(row, 'DONE')">处理完成</el-button>
            <el-button v-if="row.status === 'PENDING' || row.status === 'PROCESSING'" size="small" type="danger" plain @click="handleAs(row, 'REJECT')">驳回</el-button>
          </template></el-table-column>
        </el-table>
        <el-empty v-if="!afterSales.length" description="暂无售后申请" />
      </el-tab-pane>

      <el-tab-pane label="商家资料" name="profile">
        <el-form label-width="100px" style="max-width:560px">
          <el-form-item label="商家名称"><el-input v-model="profile.name" /></el-form-item>
          <el-form-item label="商家介绍"><el-input v-model="profile.intro" type="textarea" :rows="3" /></el-form-item>
          <el-form-item label="联系电话"><el-input v-model="profile.phone" /></el-form-item>
          <el-form-item label="营业状态"><el-switch v-model="profile.open" active-text="营业中" inactive-text="已打烊" /></el-form-item>
          <el-form-item label="用餐方式">
            <el-checkbox-group v-model="profile.diningTypes">
              <el-checkbox value="DINE_IN">{{ diningMap.DINE_IN }}</el-checkbox>
              <el-checkbox value="TAKEAWAY">{{ diningMap.TAKEAWAY }}</el-checkbox>
            </el-checkbox-group>
          </el-form-item>
          <el-form-item label="包装费(元)"><el-input-number v-model="profile.packagingFee" :min="0" :precision="2" /></el-form-item>
          <el-form-item><el-button type="primary" @click="saveProfile">保存资料</el-button></el-form-item>
        </el-form>
      </el-tab-pane>
    </el-tabs>

    <el-dialog v-model="catVisible" :title="catForm.id ? '编辑分类' : '新增分类'" width="400px">
      <el-input v-model="catForm.name" placeholder="分类名称，如：热菜" />
      <template #footer><el-button @click="catVisible = false">取消</el-button><el-button type="primary" @click="saveCat">保存</el-button></template>
    </el-dialog>

    <el-dialog v-model="dishVisible" :title="dishForm.id ? '编辑菜品' : '新增菜品'" width="560px">
      <el-form label-width="92px">
        <el-form-item label="菜品名称"><el-input v-model="dishForm.name" /></el-form-item>
        <el-form-item label="所属分类"><el-select v-model="dishForm.categoryId" style="width:100%">
          <el-option v-for="c in categories" :key="c.id" :label="c.name" :value="c.id" /></el-select></el-form-item>
        <el-form-item label="菜品描述"><el-input v-model="dishForm.description" type="textarea" :rows="2" /></el-form-item>
        <el-form-item label="标签"><el-select v-model="dishForm.tags" multiple filterable allow-create default-first-option style="width:100%" placeholder="如：招牌、微辣，回车添加" /></el-form-item>
        <el-form-item label="规格">
          <div style="width:100%">
            <div v-for="(s, i) in dishForm.specs" :key="i" class="row" style="margin-bottom:8px">
              <el-input v-model="s.name" placeholder="规格名" style="width:140px" />
              <el-input-number v-model="s.price" :min="0.01" :precision="2" />
              <el-button size="small" text type="danger" :disabled="dishForm.specs.length <= 1" @click="dishForm.specs.splice(i, 1)">删除</el-button>
            </div>
            <el-button size="small" @click="dishForm.specs.push({ name: '', price: 10 })">＋ 添加规格</el-button>
          </div>
        </el-form-item>
        <el-form-item label="上下架"><el-switch v-model="dishForm.onSale" active-text="上架在售" inactive-text="下架" /></el-form-item>
        <el-form-item label="库存管理"><el-switch v-model="dishForm.stockEnabled" active-text="启用库存" />
          <el-input-number v-if="dishForm.stockEnabled" v-model="dishForm.stock" :min="0" style="margin-left:12px" /></el-form-item>
      </el-form>
      <template #footer><el-button @click="dishVisible = false">取消</el-button><el-button type="primary" @click="saveDish">保存菜品</el-button></template>
    </el-dialog>

    <el-dialog v-model="orderVisible" title="订单详情" width="620px">
      <template v-if="orderDetail">
        <p class="muted">订单号 {{ (orderDetail.order || orderDetail).orderNo || (orderDetail.order || orderDetail).id }} · 金额 {{ money(orderTotal(orderDetail.order || orderDetail)) }}</p>
        <el-table :data="orderDetail.items || []">
          <el-table-column prop="dishName" label="菜品" /><el-table-column prop="specName" label="规格" />
          <el-table-column prop="quantity" label="数量" width="70" />
          <el-table-column label="小计"><template #default="{ row }">{{ money(row.subtotal ?? row.price * row.quantity) }}</template></el-table-column>
          <el-table-column prop="remark" label="备注" />
        </el-table>
      </template>
    </el-dialog>
  </main>
</template>
