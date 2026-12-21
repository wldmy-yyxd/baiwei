<script setup lang="ts">
import AppHeader from './components/AppHeader.vue'
</script>
<template>
  <AppHeader />
  <router-view />
  <footer class="footer">百味成席 · 百人有百味，智选成一席 —— 协同点餐课程项目</footer>
</template>
<style scoped>
.footer{text-align:center;color:#B08968;font-size:13px;padding:26px 12px 34px}
</style>
