<script setup lang="ts">
import { computed } from 'vue';
import { ChevronLeft, ChevronRight } from 'lucide-vue-next';
import AppButton from './AppButton.vue';

const props = withDefaults(
  defineProps<{
    page: number;
    pageSize: number;
    total: number;
    pageSizeOptions?: number[];
    showTotal?: boolean;
  }>(),
  {
    pageSizeOptions: undefined,
    showTotal: true,
  },
);

const emit = defineEmits<{
  (e: 'update:page', value: number): void;
  (e: 'update:pageSize', value: number): void;
  (e: 'change', payload: { page: number; pageSize: number }): void;
}>();

const totalPages = computed(() => Math.max(1, Math.ceil(props.total / Math.max(1, props.pageSize))));

const pageNumbers = computed<Array<number | 'ellipsis'>>(() => {
  const totalP = totalPages.value;
  const cur = props.page;
  if (totalP <= 7) {
    return Array.from({ length: totalP }, (_, i) => i + 1);
  }
  const result: Array<number | 'ellipsis'> = [1];
  if (cur > 3) result.push('ellipsis');
  const start = Math.max(2, cur - 1);
  const end = Math.min(totalP - 1, cur + 1);
  for (let p = start; p <= end; p += 1) {
    result.push(p);
  }
  if (cur < totalP - 2) result.push('ellipsis');
  result.push(totalP);
  return result;
});

function goToPage(nextPage: number): void {
  const clamped = Math.min(totalPages.value, Math.max(1, nextPage));
  if (clamped === props.page) return;
  emit('update:page', clamped);
  emit('change', { page: clamped, pageSize: props.pageSize });
}

function handlePageSizeChange(event: Event): void {
  const nextSize = Number((event.target as HTMLSelectElement).value);
  if (!Number.isFinite(nextSize) || nextSize <= 0) return;
  emit('update:pageSize', nextSize);
  emit('update:page', 1);
  emit('change', { page: 1, pageSize: nextSize });
}
</script>

<template>
  <div class="flex items-center justify-between gap-4 border-t border-border-subtle px-4 py-2.5 text-xs text-ink-muted">
    <div class="flex items-center gap-3">
      <span v-if="showTotal" class="num-tabular">
        第 {{ page }} / {{ totalPages }} 页（共 {{ total }} 条）
      </span>
      <label v-if="pageSizeOptions && pageSizeOptions.length > 0" class="inline-flex items-center gap-1.5">
        <span>每页</span>
        <select
          :value="pageSize"
          class="h-7 rounded-control border border-border-default bg-surface px-2 text-xs text-ink num-tabular"
          @change="handlePageSizeChange"
        >
          <option v-for="opt in pageSizeOptions" :key="opt" :value="opt">{{ opt }} 条</option>
        </select>
      </label>
    </div>

    <div class="flex items-center gap-1">
      <AppButton size="sm" variant="secondary" :disabled="page <= 1" @click="goToPage(page - 1)">
        <template #icon><ChevronLeft class="h-3.5 w-3.5" :stroke-width="1.5" /></template>
        上一页
      </AppButton>

      <template v-if="totalPages > 1">
        <template v-for="(item, idx) in pageNumbers" :key="`${item}-${idx}`">
          <span v-if="item === 'ellipsis'" class="px-1.5 text-ink-muted select-none">…</span>
          <button
            v-else
            type="button"
            :aria-current="item === page ? 'page' : undefined"
            :class="[
              'inline-flex h-7 min-w-[28px] items-center justify-center rounded-control px-2 text-xs font-medium num-tabular transition-colors',
              item === page
                ? 'bg-brand text-white font-semibold'
                : 'text-ink-secondary hover:bg-surface-hover hover:text-ink',
            ]"
            @click="goToPage(item)"
          >
            {{ item }}
          </button>
        </template>
      </template>

      <AppButton size="sm" variant="secondary" :disabled="page >= totalPages" @click="goToPage(page + 1)">
        下一页
        <ChevronRight class="h-3.5 w-3.5" :stroke-width="1.5" />
      </AppButton>
    </div>
  </div>
</template>
