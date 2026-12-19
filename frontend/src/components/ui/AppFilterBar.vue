<script setup lang="ts">
import { ref } from 'vue';
import { RefreshCw, RotateCcw, Search, SlidersHorizontal } from 'lucide-vue-next';
import AppButton from './AppButton.vue';

withDefaults(
  defineProps<{
    loading?: boolean;
    showSearch?: boolean;
    showReset?: boolean;
    showRefresh?: boolean;
    advancedCount?: number;
    defaultExpanded?: boolean;
  }>(),
  {
    loading: false,
    showSearch: true,
    showReset: true,
    showRefresh: false,
    advancedCount: 0,
    defaultExpanded: false,
  },
);

const emit = defineEmits<{
  (e: 'search'): void;
  (e: 'reset'): void;
  (e: 'refresh'): void;
}>();

const expanded = ref(false);
</script>

<template>
  <div class="rounded-card border border-border-subtle bg-surface px-4 py-3 space-y-3">
    <div class="flex items-center justify-between gap-3">
      <div class="flex flex-1 flex-wrap items-center gap-2.5 min-w-0">
        <slot />
      </div>

      <div class="flex shrink-0 items-center gap-2">
        <AppButton
          v-if="$slots.advanced"
          size="sm"
          variant="ghost"
          @click="expanded = !expanded"
        >
          <template #icon><SlidersHorizontal class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          <span>{{ expanded ? '收起高级筛选' : '高级筛选' }}</span>
          <span
            v-if="advancedCount > 0"
            class="ml-0.5 rounded bg-brand-soft px-1.5 py-0.5 text-[11px] leading-none text-brand num-tabular"
          >
            {{ advancedCount }}
          </span>
        </AppButton>

        <AppButton v-if="showReset" size="sm" variant="ghost" :disabled="loading" @click="emit('reset')">
          <template #icon><RotateCcw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          重置
        </AppButton>

        <AppButton v-if="showRefresh" size="sm" variant="secondary" :loading="loading" @click="emit('refresh')">
          <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          刷新
        </AppButton>

        <AppButton v-if="showSearch" size="sm" variant="primary" :loading="loading" @click="emit('search')">
          <template #icon><Search class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          查询
        </AppButton>
      </div>
    </div>

    <div
      v-if="$slots.advanced && expanded"
      class="flex flex-wrap items-center gap-2.5 border-t border-border-subtle pt-3"
    >
      <slot name="advanced" />
    </div>
  </div>
</template>
