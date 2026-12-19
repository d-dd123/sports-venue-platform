<script setup lang="ts">
export interface TabItem<T extends string = string> {
  key: T;
  label: string;
  count?: number;
  countTone?: 'default' | 'warning' | 'danger';
  disabled?: boolean;
}

withDefaults(
  defineProps<{
    modelValue: string;
    items: TabItem[];
    variant?: 'pill' | 'solid' | 'underline';
    ariaLabel?: string;
  }>(),
  {
    variant: 'pill',
    ariaLabel: '标签切换',
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void;
  (e: 'change', value: string): void;
}>();

function selectTab(item: TabItem): void {
  if (item.disabled) return;
  emit('update:modelValue', item.key);
  emit('change', item.key);
}
</script>

<template>
  <div
    role="tablist"
    :aria-label="ariaLabel"
    :class="[
      'flex items-center',
      variant === 'underline' ? 'gap-5 border-b border-border-subtle' : 'gap-1',
    ]"
  >
    <button
      v-for="item in items"
      :key="item.key"
      type="button"
      role="tab"
      :disabled="item.disabled"
      :aria-selected="modelValue === item.key"
      :class="[
        'inline-flex items-center gap-1.5 text-xs font-medium whitespace-nowrap transition-colors duration-120',
        item.disabled ? 'opacity-45 cursor-not-allowed' : '',
        variant === 'underline'
          ? modelValue === item.key
            ? 'border-b-2 border-brand pb-2.5 text-brand font-semibold -mb-px'
            : 'border-b-2 border-transparent pb-2.5 text-ink-secondary hover:text-ink -mb-px'
          : variant === 'solid'
            ? modelValue === item.key
              ? 'h-8 rounded-control px-3 bg-brand text-white font-semibold'
              : 'h-8 rounded-control px-3 text-ink-secondary hover:bg-surface-hover hover:text-ink'
            : modelValue === item.key
              ? 'h-7 rounded-control px-2.5 bg-brand-soft text-brand font-semibold'
              : 'h-7 rounded-control px-2.5 text-ink-secondary hover:bg-surface-hover hover:text-ink',
      ]"
      @click="selectTab(item)"
    >
      <span>{{ item.label }}</span>
      <span
        v-if="item.count !== undefined"
        :class="[
          'rounded px-1.5 py-0.5 text-[11px] leading-none num-tabular',
          variant === 'solid' && modelValue === item.key
            ? 'bg-white/20 text-white'
            : item.countTone === 'danger' && item.count > 0
              ? 'bg-status-danger-bg text-status-danger-text'
              : item.countTone === 'warning' && item.count > 0
                ? 'bg-status-warning-bg text-status-warning-text'
                : 'bg-surface-muted text-ink-muted',
        ]"
      >
        {{ item.count }}
      </span>
    </button>
  </div>
</template>
