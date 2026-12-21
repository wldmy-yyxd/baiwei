<script setup lang="ts">
defineProps<{ source?: string }>()
</script>
<template>
  <el-tag v-if="source" size="small" :type="source === 'llm' ? 'success' : 'info'" effect="plain">
    {{ source === 'llm' ? '✨ 大模型生成' : '规则引擎' }}
  </el-tag>
</template>
