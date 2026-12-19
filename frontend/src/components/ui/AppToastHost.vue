<script setup lang="ts">
import { AlertCircle, AlertTriangle, CheckCircle2, Info, X } from 'lucide-vue-next';
import { useAppToast, usePortalTheme, type ToastTone } from '@/domain/portalTheme';

const { toasts, dismiss } = useAppToast();
const portal = usePortalTheme();

const toneClasses: Record<ToastTone, string> = {
  success: 'bg-surface border-status-success-border text-ink',
  warning: 'bg-surface border-status-warning-border text-ink',
  danger: 'bg-surface border-status-danger-border text-ink',
  info: 'bg-surface border-status-info-border text-ink',
};

const iconClasses: Record<ToastTone, string> = {
  success: 'text-status-success-text',
  warning: 'text-status-warning-text',
  danger: 'text-status-danger-text',
  info: 'text-status-info-text',
};
</script>

<template>
  <Teleport to="body">
    <div
      v-if="toasts.length > 0"
      class="ui-v2 bg-transparent fixed top-[72px] right-6 w-[360px] flex flex-col gap-2 pointer-events-none"
      :data-portal="portal"
      :style="{ zIndex: 'var(--z-toast)' }"
      aria-live="polite"
    >
      <div
        v-for="item in toasts"
        :key="item.id"
        role="status"
        :class="[
          'pointer-events-auto flex items-start gap-2.5 rounded-card border px-3.5 py-3 text-[13px]',
          toneClasses[item.tone],
        ]"
        :style="{ boxShadow: 'var(--shadow-popover)' }"
      >
        <CheckCircle2
          v-if="item.tone === 'success'"
          :class="['h-4 w-4 shrink-0 mt-0.5', iconClasses[item.tone]]"
          :stroke-width="1.75"
          aria-hidden="true"
        />
        <AlertTriangle
          v-else-if="item.tone === 'warning'"
          :class="['h-4 w-4 shrink-0 mt-0.5', iconClasses[item.tone]]"
          :stroke-width="1.75"
          aria-hidden="true"
        />
        <AlertCircle
          v-else-if="item.tone === 'danger'"
          :class="['h-4 w-4 shrink-0 mt-0.5', iconClasses[item.tone]]"
          :stroke-width="1.75"
          aria-hidden="true"
        />
        <Info
          v-else
          :class="['h-4 w-4 shrink-0 mt-0.5', iconClasses[item.tone]]"
          :stroke-width="1.75"
          aria-hidden="true"
        />
        <span class="flex-1 leading-snug text-ink">{{ item.message }}</span>
        <button
          type="button"
          class="flex h-5 w-5 shrink-0 items-center justify-center rounded text-ink-muted hover:text-ink"
          aria-label="关闭通知"
          @click="dismiss(item.id)"
        >
          <X class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
        </button>
      </div>
    </div>
  </Teleport>
</template>
