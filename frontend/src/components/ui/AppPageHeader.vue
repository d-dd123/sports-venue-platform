<script setup lang="ts">
withDefaults(
  defineProps<{
    title: string;
    subtitle?: string;
    size?: 'md' | 'lg';
  }>(),
  {
    subtitle: '',
    size: 'md',
  },
);
</script>

<template>
  <div class="flex items-start justify-between gap-6">
    <div class="min-w-0">
      <div class="flex items-center gap-2.5">
        <h1
          :class="[
            'font-semibold tracking-tight text-ink leading-tight',
            size === 'lg' ? 'text-[26px]' : 'text-[20px]',
          ]"
        >
          {{ title }}
        </h1>
        <slot name="badge" />
      </div>
      <p v-if="subtitle" class="mt-1 text-xs text-ink-muted leading-relaxed">
        {{ subtitle }}
      </p>
    </div>

    <div v-if="$slots.actions" class="flex shrink-0 items-center gap-2">
      <slot name="actions" />
    </div>
  </div>
</template>
