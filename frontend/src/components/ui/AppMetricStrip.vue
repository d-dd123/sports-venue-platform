<script setup lang="ts">
import AppSkeleton from './AppSkeleton.vue';

export interface MetricStripItem {
  key: string;
  label: string;
  value: string | number;
  hint?: string;
  tone?: 'default' | 'warning' | 'danger' | 'success' | 'info';
  clickable?: boolean;
}

defineProps<{
  items: MetricStripItem[];
  loading?: boolean;
}>();

const emit = defineEmits<{
  (e: 'select', key: string): void;
}>();

const valueToneClass: Record<NonNullable<MetricStripItem['tone']>, string> = {
  default: 'text-ink',
  warning: 'text-status-warning-text',
  danger: 'text-status-danger-text',
  success: 'text-status-success-text',
  info: 'text-status-info-text',
};
</script>

<template>
  <div
    class="grid grid-cols-4 rounded-card border border-border-subtle bg-surface overflow-hidden"
  >
    <component
      :is="item.clickable ? 'button' : 'div'"
      v-for="(item, idx) in items"
      :key="item.key"
      :type="item.clickable ? 'button' : undefined"
      :class="[
        'flex flex-col items-start justify-between gap-1 px-4 py-3 text-left transition-colors duration-120 border-border-subtle',
        idx > 0 ? 'border-l' : '',
        item.clickable ? 'hover:bg-surface-hover cursor-pointer' : '',
      ]"
      @click="item.clickable ? emit('select', item.key) : undefined"
    >
      <span class="text-xs font-medium text-ink-muted leading-snug">{{ item.label }}</span>
      <AppSkeleton v-if="loading" height="24px" width="56px" rounded="sm" class="mt-0.5" />
      <div v-else class="flex items-baseline gap-2 w-full">
        <span
          :class="[
            'text-[22px] font-semibold leading-tight tracking-tight num-tabular',
            valueToneClass[item.tone ?? 'default'],
          ]"
        >
          {{ item.value }}
        </span>
        <span v-if="item.hint" class="text-[11px] text-ink-muted truncate">{{ item.hint }}</span>
      </div>
    </component>
  </div>
</template>
