<script setup lang="ts">
import { appEnv } from '@/config/env';

withDefaults(
  defineProps<{
    subtitle?: string;
    collapsed?: boolean;
  }>(),
  {
    subtitle: '',
    collapsed: false,
  },
);

const brandName = appEnv.appTitle === '运动场馆预约与运营管理系统' ? '星动场' : appEnv.appTitle;
</script>

<template>
  <span class="inline-flex items-center gap-2.5 min-w-0 select-none">
    <span
      class="flex h-7 w-7 shrink-0 items-center justify-center rounded-[7px] bg-brand text-white"
      aria-hidden="true"
    >
      <svg viewBox="0 0 24 24" class="h-4 w-4" fill="none">
        <rect x="3" y="4.5" width="18" height="15" rx="2" stroke="currentColor" stroke-width="1.75" />
        <line x1="12" y1="4.5" x2="12" y2="19.5" stroke="currentColor" stroke-width="1.5" />
        <circle cx="12" cy="12" r="2.75" stroke="currentColor" stroke-width="1.5" />
      </svg>
    </span>
    <span v-if="!collapsed" class="flex flex-col min-w-0 leading-none">
      <span class="text-[15px] font-semibold tracking-tight text-ink truncate">
        {{ brandName }}
      </span>
      <span v-if="subtitle" class="mt-0.5 text-[11px] font-medium text-ink-muted truncate">
        {{ subtitle }}
      </span>
    </span>
  </span>
</template>
