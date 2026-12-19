<script setup lang="ts">
import { Loader2 } from 'lucide-vue-next';
import AppSkeleton from './AppSkeleton.vue';

withDefaults(
  defineProps<{
    variant?: 'skeleton-table' | 'skeleton-cards' | 'inline' | 'overlay';
    rows?: number;
    label?: string;
  }>(),
  {
    variant: 'skeleton-table',
    rows: 5,
    label: '正在加载数据...',
  },
);
</script>

<template>
  <div v-if="variant === 'skeleton-table'" class="p-4 space-y-2.5" role="status" :aria-label="label">
    <AppSkeleton v-for="i in rows" :key="`st-${i}`" height="44px" rounded="sm" />
  </div>

  <div
    v-else-if="variant === 'skeleton-cards'"
    class="grid grid-cols-3 gap-5"
    role="status"
    :aria-label="label"
  >
    <div
      v-for="i in rows"
      :key="`sc-${i}`"
      class="rounded-card border border-border-subtle bg-surface p-4 space-y-3"
    >
      <AppSkeleton height="160px" rounded="md" />
      <AppSkeleton width="72%" height="18px" />
      <AppSkeleton width="90%" height="14px" />
      <AppSkeleton width="45%" height="14px" />
    </div>
  </div>

  <div
    v-else-if="variant === 'overlay'"
    class="absolute inset-0 flex items-center justify-center bg-surface/75"
    :style="{ zIndex: 'var(--z-sticky)' }"
    role="status"
    :aria-label="label"
  >
    <div class="inline-flex items-center gap-2 rounded-control border border-border-default bg-surface px-3.5 py-2 text-xs font-medium text-ink-secondary">
      <Loader2 class="h-3.5 w-3.5 animate-spin text-brand" :stroke-width="1.75" aria-hidden="true" />
      <span>{{ label }}</span>
    </div>
  </div>

  <div
    v-else
    class="inline-flex items-center gap-2 py-2 text-xs text-ink-muted"
    role="status"
    :aria-label="label"
  >
    <Loader2 class="h-3.5 w-3.5 animate-spin text-brand" :stroke-width="1.75" aria-hidden="true" />
    <span>{{ label }}</span>
  </div>
</template>
