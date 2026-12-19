<script setup lang="ts">
import { computed } from 'vue';
import type { SemanticTone, StatusDisplaySpec } from '@/domain/statusRegistry';

const props = withDefaults(
  defineProps<{
    tone?: SemanticTone;
    label?: string;
    spec?: StatusDisplaySpec | null;
    showDot?: boolean;
    compact?: boolean;
  }>(),
  {
    tone: undefined,
    label: '',
    spec: null,
    showDot: undefined,
    compact: false,
  },
);

const resolvedTone = computed<SemanticTone>(() => props.tone ?? props.spec?.tone ?? 'neutral');
const resolvedLabel = computed<string>(() => props.label || props.spec?.label || '—');
const resolvedShowDot = computed<boolean>(() =>
  props.showDot !== undefined ? props.showDot : (props.spec?.showDot ?? true),
);

const toneClasses: Record<SemanticTone, { badge: string; dot: string }> = {
  success: {
    badge: 'bg-status-success-bg text-status-success-text border-status-success-border',
    dot: 'bg-status-success-dot',
  },
  warning: {
    badge: 'bg-status-warning-bg text-status-warning-text border-status-warning-border',
    dot: 'bg-status-warning-dot',
  },
  danger: {
    badge: 'bg-status-danger-bg text-status-danger-text border-status-danger-border',
    dot: 'bg-status-danger-dot',
  },
  info: {
    badge: 'bg-status-info-bg text-status-info-text border-status-info-border',
    dot: 'bg-status-info-dot',
  },
  neutral: {
    badge: 'bg-status-neutral-bg text-status-neutral-text border-status-neutral-border',
    dot: 'bg-status-neutral-dot',
  },
};
</script>

<template>
  <span
    :class="[
      'inline-flex items-center gap-1.5 rounded-badge border font-medium whitespace-nowrap leading-none shrink-0',
      compact ? 'h-5 px-1.5 text-[11px]' : 'h-[22px] px-2 text-xs',
      toneClasses[resolvedTone].badge,
    ]"
  >
    <span
      v-if="resolvedShowDot"
      :class="['h-1.5 w-1.5 rounded-full shrink-0', toneClasses[resolvedTone].dot]"
      aria-hidden="true"
    />
    <span>{{ resolvedLabel }}</span>
  </span>
</template>
