<script setup lang="ts">
import { ref, computed } from 'vue'
import { money, arrOf } from '../utils'
const props = defineProps<{ dish: any; actions?: boolean }>()
const emit = defineEmits(['add', 'propose'])
const specId = ref(props.dish.specs?.[0]?.id)
const spec = computed(() => props.dish.specs?.find((s: any) => s.id === specId.value) || props.dish.specs?.[0])
const soldOut = computed(() => !props.dish.onSale || (props.dish.stockEnabled && (props.dish.stock ?? 0) <= 0))
</script>
<template>
  <div class="card dish" :class="{ off: soldOut }">
    <div class="spread"><h3>{{ dish.name }}</h3>
      <el-tag v-if="!dish.onSale" type="info">已下架</el-tag>
      <el-tag v-else-if="soldOut" type="danger">已售罄</el-tag>
      <el-tag v-else type="success">可售</el-tag>
    </div>
    <p class="muted desc">{{ dish.description || '—' }}</p>
    <div class="row" v-if="arrOf(dish.tags).length">
      <el-tag v-for="t in arrOf(dish.tags)" :key="t" size="small" type="warning" effect="plain">{{ t }}</el-tag>
    </div>
    <div class="row" style="margin-top:10px">
      <el-radio-group v-model="specId" size="small">
        <el-radio-button v-for="s in dish.specs" :key="s.id" :value="s.id">{{ s.name }} {{ money(s.price) }}</el-radio-button>
      </el-radio-group>
    </div>
    <div class="spread" style="margin-top:12px">
      <span class="price">{{ money(spec?.price) }}</span>
      <span class="muted" v-if="dish.stockEnabled">库存 {{ dish.stock ?? 0 }}</span>
    </div>
    <div v-if="actions" class="row" style="margin-top:10px">
      <el-button type="primary" size="small" :disabled="soldOut" @click="emit('add', dish, spec)">加入我的购物车</el-button>
      <el-button size="small" :disabled="soldOut" @click="emit('propose', dish, spec)">发起公共提议</el-button>
    </div>
  </div>
</template>
<style scoped>
.dish.off{opacity:.62}.desc{min-height:34px;line-height:1.5;margin:4px 0}
</style>
