<script setup lang="ts">
import { ref } from 'vue';
import AdminMerchantView from '@/views/admin/AdminMerchantView.vue';
import AdminVenueView from '@/views/admin/AdminVenueView.vue';

const activeTab = ref<'merchants' | 'venues'>('merchants');
</script>

<template>
  <div class="admin-hub-page">
    <el-tabs v-model="activeTab" class="admin-tabs">
      <el-tab-pane label="商家入驻管理" name="merchants">
        <AdminMerchantView />
      </el-tab-pane>
      <el-tab-pane label="场馆审核与监管" name="venues" lazy>
        <AdminVenueView />
      </el-tab-pane>
    </el-tabs>
  </div>
</template>

<style scoped>
.admin-hub-page {
  display: flex;
  flex-direction: column;
}

.admin-tabs :deep(.el-tabs__header) {
  margin-bottom: 18px;
}
</style>
