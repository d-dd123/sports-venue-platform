<script setup lang="ts">
import { AlertCircle, RefreshCw } from 'lucide-vue-next';
import AppButton from './AppButton.vue';
import AppInlineAlert from './AppInlineAlert.vue';

withDefaults(
  defineProps<{
    title?: string;
    description: string;
    variant?: 'inline' | 'card' | 'page';
    retryText?: string;
    showRetry?: boolean;
    retrying?: boolean;
  }>(),
  {
    title: '加载失败',
    variant: 'inline',
    retryText: '重试',
    showRetry: true,
    retrying: false,
  },
);

const emit = defineEmits<{
  (e: 'retry'): void;
}>();
</script>

<template>
  <div v-if="variant === 'inline'" class="p-4">
    <AppInlineAlert tone="danger" :title="title" :description="description">
      <template #actions>
        <AppButton
          v-if="showRetry"
          size="sm"
          variant="secondary"
          :loading="retrying"
          @click="emit('retry')"
        >
          <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
          {{ retryText }}
        </AppButton>
        <slot name="actions" />
      </template>
    </AppInlineAlert>
  </div>

  <div
    v-else
    :class="[
      'flex flex-col items-center justify-center text-center',
      variant === 'page' ? 'py-20 px-6 max-w-lg mx-auto' : 'py-12 px-6',
    ]"
    role="alert"
  >
    <div
      class="mb-3 flex h-11 w-11 items-center justify-center rounded-card border border-status-danger-border bg-status-danger-bg text-status-danger-text"
    >
      <AlertCircle class="h-5 w-5" :stroke-width="1.5" aria-hidden="true" />
    </div>
    <h3 class="text-sm font-semibold text-ink">{{ title }}</h3>
    <p class="mt-1.5 max-w-md text-xs text-ink-secondary leading-relaxed">{{ description }}</p>
    <div class="mt-4 flex items-center justify-center gap-2">
      <AppButton
        v-if="showRetry"
        size="sm"
        variant="secondary"
        :loading="retrying"
        @click="emit('retry')"
      >
        <template #icon><RefreshCw class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
        {{ retryText }}
      </AppButton>
      <slot name="actions" />
    </div>
  </div>
</template>
