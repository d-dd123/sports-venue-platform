<script setup lang="ts">
import { computed } from 'vue';
import { Loader2 } from 'lucide-vue-next';

export type ButtonVariant = 'primary' | 'secondary' | 'ghost' | 'danger' | 'danger-outline';
export type ButtonSize = 'sm' | 'md' | 'lg';

const props = withDefaults(
  defineProps<{
    variant?: ButtonVariant;
    size?: ButtonSize;
    type?: 'button' | 'submit' | 'reset';
    loading?: boolean;
    disabled?: boolean;
    block?: boolean;
    iconOnly?: boolean;
  }>(),
  {
    variant: 'secondary',
    size: 'md',
    type: 'button',
    loading: false,
    disabled: false,
    block: false,
    iconOnly: false,
  },
);

const isDisabled = computed(() => props.disabled || props.loading);

const variantClasses: Record<ButtonVariant, string> = {
  primary:
    'bg-brand text-white border border-transparent hover:bg-brand-hover active:bg-brand-active',
  secondary:
    'bg-surface text-ink border border-border-control hover:bg-surface-hover hover:border-ink-secondary active:bg-surface-muted',
  ghost:
    'bg-transparent text-ink-secondary border border-transparent hover:bg-surface-hover hover:text-ink active:bg-surface-muted',
  danger:
    'bg-status-danger-solid text-white border border-transparent hover:bg-status-danger-solid-hover active:bg-status-danger-solid-active',
  'danger-outline':
    'bg-surface text-status-danger-text border border-status-danger-border hover:bg-status-danger-bg active:bg-status-danger-bg-active',
};

const sizeStyle = computed(() => {
  if (props.size === 'sm') {
    return {
      height: 'var(--control-height-sm)',
      paddingInline: props.iconOnly ? '0px' : '10px',
      width: props.iconOnly ? 'var(--control-height-sm)' : undefined,
      fontSize: '12px',
    };
  }
  if (props.size === 'lg') {
    return {
      height: 'var(--control-height-lg)',
      paddingInline: props.iconOnly ? '0px' : '18px',
      width: props.iconOnly ? 'var(--control-height-lg)' : undefined,
      fontSize: '15px',
    };
  }
  return {
    height: 'var(--control-height-md)',
    paddingInline: props.iconOnly ? '0px' : '14px',
    width: props.iconOnly ? 'var(--control-height-md)' : undefined,
    fontSize: '13.5px',
  };
});
</script>

<template>
  <button
    :type="type"
    :disabled="isDisabled"
    :aria-busy="loading || undefined"
    :style="sizeStyle"
    :class="[
      'inline-flex items-center justify-center gap-1.5 rounded-control font-medium whitespace-nowrap select-none transition-colors duration-150',
      variantClasses[variant],
      block ? 'w-full' : '',
      isDisabled ? 'opacity-48 pointer-events-none' : '',
    ]"
  >
    <Loader2
      v-if="loading"
      class="h-3.5 w-3.5 shrink-0 animate-spin"
      :stroke-width="1.75"
      aria-hidden="true"
    />
    <slot v-else name="icon" />
    <slot />
  </button>
</template>
