<script setup lang="ts">
import type { SemanticTone } from '@/domain/statusRegistry';
import StatusBadge from '@/components/ui/StatusBadge.vue';

export interface AuditTimelineItem {
  id: string;
  title: string;
  timestamp: string;
  actor?: string;
  tone?: SemanticTone;
  statusLabel?: string;
  description?: string;
  meta?: Array<{ label: string; value: string; mono?: boolean }>;
}

withDefaults(
  defineProps<{
    items: AuditTimelineItem[];
    emptyText?: string;
  }>(),
  {
    emptyText: '暂无操作与审核轨迹记录',
  },
);

const dotToneClass: Record<SemanticTone, string> = {
  success: 'bg-status-success-dot',
  warning: 'bg-status-warning-dot',
  danger: 'bg-status-danger-dot',
  info: 'bg-status-info-dot',
  neutral: 'bg-status-neutral-dot',
};
</script>

<template>
  <div v-if="items.length === 0" class="py-6 text-center text-xs text-ink-muted">
    {{ emptyText }}
  </div>

  <ol v-else class="relative space-y-4 pl-5">
    <span
      class="pointer-events-none absolute left-[7px] top-2 bottom-2 w-px bg-border-default"
      aria-hidden="true"
    />

    <li v-for="item in items" :key="item.id" class="relative">
      <span
        :class="[
          'absolute -left-5 top-1.5 flex h-3.5 w-3.5 items-center justify-center rounded-full border-2 border-surface',
          dotToneClass[item.tone ?? 'neutral'],
        ]"
        aria-hidden="true"
      />

      <div class="rounded-card border border-border-subtle bg-surface px-3.5 py-2.5 space-y-1.5">
        <div class="flex items-center justify-between gap-3">
          <div class="flex items-center gap-2 min-w-0">
            <span class="text-[13px] font-semibold text-ink truncate">{{ item.title }}</span>
            <StatusBadge
              v-if="item.statusLabel"
              compact
              :label="item.statusLabel"
              :tone="item.tone ?? 'neutral'"
            />
          </div>
          <span class="shrink-0 text-[11px] text-ink-muted num-tabular">{{ item.timestamp }}</span>
        </div>

        <div v-if="item.actor" class="text-xs text-ink-muted">
          操作人：<span class="text-ink-secondary">{{ item.actor }}</span>
        </div>

        <p
          v-if="item.description"
          class="rounded-control bg-surface-subtle px-2.5 py-1.5 text-xs text-ink-secondary leading-relaxed whitespace-pre-wrap"
        >
          {{ item.description }}
        </p>

        <div v-if="item.meta && item.meta.length > 0" class="flex flex-wrap gap-x-4 gap-y-1 pt-0.5 text-[11px]">
          <span v-for="m in item.meta" :key="`${item.id}-${m.label}`" class="text-ink-muted">
            {{ m.label }}：
            <span :class="['text-ink-secondary', m.mono ? 'font-mono-code' : 'num-tabular']">
              {{ m.value }}
            </span>
          </span>
        </div>
      </div>
    </li>
  </ol>
</template>
