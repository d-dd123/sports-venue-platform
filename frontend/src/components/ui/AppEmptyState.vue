<script setup lang="ts">
import { Inbox } from 'lucide-vue-next';

withDefaults(
  defineProps<{
    title: string;
    description?: string;
    compact?: boolean;
  }>(),
  {
    description: '',
    compact: false,
  },
);
</script>

<template>
  <div
    :class="[
      'flex flex-col items-center justify-center text-center',
      compact ? 'py-8 px-4' : 'py-12 px-6',
    ]"
  >
    <div
      class="mb-3 flex h-10 w-10 items-center justify-center rounded-control border border-border-subtle bg-surface-subtle text-ink-muted"
      aria-hidden="true"
    >
      <slot name="icon">
        <Inbox class="h-5 w-5" :stroke-width="1.5" />
      </slot>
    </div>
    <h3 class="text-sm font-semibold text-ink">{{ title }}</h3>
    <p v-if="description" class="mt-1 max-w-md text-[13px] text-ink-muted leading-relaxed">
      {{ description }}
    </p>
    <div v-if="$slots.actions" class="mt-4 flex flex-wrap items-center justify-center gap-2">
      <slot name="actions" />
    </div>
  </div>
</template>
