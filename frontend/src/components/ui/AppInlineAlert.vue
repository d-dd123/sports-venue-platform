<script setup lang="ts">
import { AlertCircle, AlertTriangle, CheckCircle2, Info } from 'lucide-vue-next';

export type AlertTone = 'info' | 'warning' | 'danger' | 'success';

withDefaults(
  defineProps<{
    tone?: AlertTone;
    title?: string;
    description?: string;
    compact?: boolean;
  }>(),
  {
    tone: 'info',
    title: '',
    description: '',
    compact: false,
  },
);

const toneMap: Record<AlertTone, { wrap: string; icon: string }> = {
  info: {
    wrap: 'bg-status-info-bg border-status-info-border text-status-info-text',
    icon: 'text-status-info-text',
  },
  warning: {
    wrap: 'bg-status-warning-bg border-status-warning-border text-status-warning-text',
    icon: 'text-status-warning-text',
  },
  danger: {
    wrap: 'bg-status-danger-bg border-status-danger-border text-status-danger-text',
    icon: 'text-status-danger-text',
  },
  success: {
    wrap: 'bg-status-success-bg border-status-success-border text-status-success-text',
    icon: 'text-status-success-text',
  },
};
</script>

<template>
  <div
    :role="tone === 'danger' || tone === 'warning' ? 'alert' : 'status'"
    :class="[
      'flex items-start justify-between gap-3 rounded-card border',
      compact ? 'px-3 py-2 text-xs' : 'px-4 py-3 text-[13px]',
      toneMap[tone].wrap,
    ]"
  >
    <div class="flex items-start gap-2.5 min-w-0 flex-1">
      <AlertCircle
        v-if="tone === 'danger'"
        :class="['h-4 w-4 shrink-0 mt-0.5', toneMap[tone].icon]"
        :stroke-width="1.75"
        aria-hidden="true"
      />
      <AlertTriangle
        v-else-if="tone === 'warning'"
        :class="['h-4 w-4 shrink-0 mt-0.5', toneMap[tone].icon]"
        :stroke-width="1.75"
        aria-hidden="true"
      />
      <CheckCircle2
        v-else-if="tone === 'success'"
        :class="['h-4 w-4 shrink-0 mt-0.5', toneMap[tone].icon]"
        :stroke-width="1.75"
        aria-hidden="true"
      />
      <Info
        v-else
        :class="['h-4 w-4 shrink-0 mt-0.5', toneMap[tone].icon]"
        :stroke-width="1.75"
        aria-hidden="true"
      />

      <div class="min-w-0 flex-1 space-y-0.5">
        <div v-if="title" class="font-semibold leading-snug">{{ title }}</div>
        <div v-if="description" class="leading-relaxed opacity-95 break-words">{{ description }}</div>
        <slot />
      </div>
    </div>

    <div v-if="$slots.actions" class="flex items-center gap-2 shrink-0">
      <slot name="actions" />
    </div>
  </div>
</template>
