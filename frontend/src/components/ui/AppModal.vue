<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { X } from 'lucide-vue-next';
import { usePortalTheme } from '@/domain/portalTheme';

const props = withDefaults(
  defineProps<{
    open: boolean;
    title: string;
    subtitle?: string;
    width?: 'sm' | 'md' | 'lg';
    busy?: boolean;
  }>(),
  {
    subtitle: '',
    width: 'md',
    busy: false,
  },
);

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'close'): void;
}>();

const portal = usePortalTheme();
const panelRef = ref<HTMLElement | null>(null);
let previouslyFocused: HTMLElement | null = null;

const widthClass: Record<'sm' | 'md' | 'lg', string> = {
  sm: 'max-w-[440px]',
  md: 'max-w-[520px]',
  lg: 'max-w-[640px]',
};

function requestClose(): void {
  if (props.busy) {
    return;
  }
  emit('update:open', false);
  emit('close');
}

function handleKeydown(event: KeyboardEvent): void {
  if (!props.open) {
    return;
  }
  if (event.key === 'Escape') {
    event.preventDefault();
    requestClose();
    return;
  }
  if (event.key === 'Tab' && panelRef.value) {
    const focusables = panelRef.value.querySelectorAll<HTMLElement>(
      'button:not([disabled]), [href], input:not([disabled]), select:not([disabled]), textarea:not([disabled]), [tabindex]:not([tabindex="-1"])',
    );
    if (focusables.length === 0) {
      return;
    }
    const first = focusables[0];
    const last = focusables[focusables.length - 1];
    if (event.shiftKey && document.activeElement === first) {
      event.preventDefault();
      last?.focus();
    } else if (!event.shiftKey && document.activeElement === last) {
      event.preventDefault();
      first?.focus();
    }
  }
}

watch(
  () => props.open,
  async (isOpen) => {
    if (isOpen) {
      previouslyFocused = document.activeElement as HTMLElement | null;
      document.addEventListener('keydown', handleKeydown);
      await nextTick();
      panelRef.value?.focus();
    } else {
      document.removeEventListener('keydown', handleKeydown);
      previouslyFocused?.focus();
      previouslyFocused = null;
    }
  },
  { immediate: true },
);

onBeforeUnmount(() => {
  document.removeEventListener('keydown', handleKeydown);
});
</script>

<template>
  <Teleport to="body">
    <div
      v-if="open"
      class="ui-v2 bg-transparent fixed inset-0 flex items-center justify-center p-4"
      :data-portal="portal"
      :style="{ zIndex: 'var(--z-modal)' }"
    >
      <div
        class="fixed inset-0 transition-opacity duration-150"
        :style="{ backgroundColor: 'var(--overlay-scrim-modal)' }"
        aria-hidden="true"
        @click="requestClose"
      />
      <div
        ref="panelRef"
        role="dialog"
        aria-modal="true"
        :aria-label="title"
        tabindex="-1"
        :class="[
          'relative w-full rounded-overlay border border-border-default bg-surface flex flex-col max-h-[calc(100vh-32px)] overflow-hidden outline-none',
          widthClass[width],
        ]"
        :style="{ boxShadow: 'var(--shadow-overlay)' }"
      >
        <header class="flex items-start justify-between gap-4 border-b border-border-subtle px-5 py-4 shrink-0">
          <div class="min-w-0">
            <h2 class="text-base font-semibold text-ink leading-snug">{{ title }}</h2>
            <p v-if="subtitle" class="mt-0.5 text-xs text-ink-muted leading-relaxed">{{ subtitle }}</p>
          </div>
          <button
            type="button"
            class="flex h-7 w-7 shrink-0 items-center justify-center rounded-control text-ink-muted hover:bg-surface-hover hover:text-ink transition-colors disabled:opacity-40"
            :disabled="busy"
            aria-label="关闭弹窗"
            @click="requestClose"
          >
            <X class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
          </button>
        </header>

        <div class="flex-1 overflow-y-auto px-5 py-4">
          <slot />
        </div>

        <footer
          v-if="$slots.footer"
          class="flex items-center justify-end gap-2 border-t border-border-subtle bg-surface-subtle px-5 py-3.5 shrink-0"
        >
          <slot name="footer" />
        </footer>
      </div>
    </div>
  </Teleport>
</template>
