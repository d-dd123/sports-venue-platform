<script setup lang="ts">
import { nextTick, onBeforeUnmount, ref, watch } from 'vue';
import { X } from 'lucide-vue-next';
import { usePortalTheme } from '@/domain/portalTheme';

const props = withDefaults(
  defineProps<{
    open: boolean;
    title: string;
    subtitle?: string;
    size?: 'md' | 'lg';
    busy?: boolean;
  }>(),
  {
    subtitle: '',
    size: 'md',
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
      class="ui-v2 bg-transparent fixed inset-0 flex justify-end"
      :data-portal="portal"
      :style="{ zIndex: 'var(--z-drawer)' }"
    >
      <div
        class="fixed inset-0"
        :style="{ backgroundColor: 'var(--overlay-scrim-drawer)' }"
        aria-hidden="true"
        @click="requestClose"
      />
      <aside
        ref="panelRef"
        role="dialog"
        aria-modal="true"
        :aria-label="title"
        tabindex="-1"
        :class="[
          'relative flex h-full flex-col bg-surface border-l border-border-default outline-none',
          size === 'lg' ? 'w-[560px]' : 'w-[520px]',
        ]"
        :style="{ boxShadow: 'var(--shadow-overlay)' }"
      >
        <header class="flex items-start justify-between gap-4 border-b border-border-subtle px-5 py-4 shrink-0">
          <div class="min-w-0">
            <h2 class="text-base font-semibold text-ink leading-snug truncate">{{ title }}</h2>
            <p v-if="subtitle" class="mt-0.5 text-xs text-ink-muted truncate">{{ subtitle }}</p>
          </div>
          <div class="flex items-center gap-2 shrink-0">
            <slot name="header-actions" />
            <button
              type="button"
              class="flex h-7 w-7 items-center justify-center rounded-control text-ink-muted hover:bg-surface-hover hover:text-ink transition-colors disabled:opacity-40"
              :disabled="busy"
              aria-label="关闭抽屉"
              @click="requestClose"
            >
              <X class="h-4 w-4" :stroke-width="1.5" aria-hidden="true" />
            </button>
          </div>
        </header>

        <div class="flex-1 overflow-y-auto px-5 py-4 min-h-[240px]">
          <slot />
        </div>

        <footer
          v-if="$slots.footer"
          class="flex items-center justify-end gap-2 border-t border-border-subtle bg-surface-subtle px-5 py-3.5 shrink-0"
        >
          <slot name="footer" />
        </footer>
      </aside>
    </div>
  </Teleport>
</template>
