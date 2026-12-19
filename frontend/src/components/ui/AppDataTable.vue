<script setup lang="ts" generic="T extends Record<string, any>">
import { onBeforeUnmount, onMounted, ref, watch } from 'vue';
import { ArrowDown, ArrowUp, ArrowUpDown } from 'lucide-vue-next';
import AppEmptyState from './AppEmptyState.vue';
import AppErrorState from './AppErrorState.vue';
import AppLoadingState from './AppLoadingState.vue';
import AppPagination from './AppPagination.vue';

export type SortOrder = 'asc' | 'desc' | null;

export interface DataTableColumn {
  key: string;
  label: string;
  width?: string;
  minWidth?: string;
  align?: 'left' | 'center' | 'right';
  sortable?: boolean;
  fixed?: 'left' | 'right';
  numeric?: boolean;
  nowrap?: boolean;
}

const props = withDefaults(
  defineProps<{
    columns: DataTableColumn[];
    rows: T[];
    rowKey: keyof T | ((row: T) => string | number);
    loading?: boolean;
    skeletonRows?: number;
    error?: string;
    errorTitle?: string;
    emptyTitle?: string;
    emptyDescription?: string;
    minTableWidth?: string;
    sortKey?: string;
    sortOrder?: SortOrder;
    page?: number;
    pageSize?: number;
    total?: number;
    pageSizeOptions?: number[];
  }>(),
  {
    loading: false,
    skeletonRows: 5,
    error: '',
    errorTitle: '加载列表失败',
    emptyTitle: '暂无数据',
    emptyDescription: '',
    minTableWidth: '760px',
    sortKey: '',
    sortOrder: null,
    page: undefined,
    pageSize: undefined,
    total: undefined,
    pageSizeOptions: undefined,
  },
);

const emit = defineEmits<{
  (e: 'retry'): void;
  (e: 'sort-change', payload: { key: string; order: SortOrder }): void;
  (e: 'update:page', value: number): void;
  (e: 'update:pageSize', value: number): void;
  (e: 'page-change', payload: { page: number; pageSize: number }): void;
}>();

const scrollerRef = ref<HTMLDivElement | null>(null);
const scrolledLeft = ref(false);
const scrolledRight = ref(false);

function updateScrollShadows(): void {
  const el = scrollerRef.value;
  if (!el) {
    scrolledLeft.value = false;
    scrolledRight.value = false;
    return;
  }
  scrolledLeft.value = el.scrollLeft > 2;
  scrolledRight.value = el.scrollLeft + el.clientWidth < el.scrollWidth - 2;
}

function resolveRowKey(row: T, idx: number): string | number {
  if (typeof props.rowKey === 'function') return props.rowKey(row);
  const val = row[props.rowKey];
  return val !== undefined && val !== null ? String(val) : idx;
}

function handleSortClick(col: DataTableColumn): void {
  if (!col.sortable) return;
  let nextOrder: SortOrder = 'asc';
  if (props.sortKey === col.key) {
    if (props.sortOrder === 'asc') nextOrder = 'desc';
    else if (props.sortOrder === 'desc') nextOrder = null;
  }
  emit('sort-change', { key: nextOrder ? col.key : '', order: nextOrder });
}

function alignClass(align?: 'left' | 'center' | 'right'): string {
  if (align === 'right') return 'text-right';
  if (align === 'center') return 'text-center';
  return 'text-left';
}

function headerCellClasses(col: DataTableColumn): string[] {
  const classes = [
    'px-4 py-2.5 font-medium whitespace-nowrap bg-surface-subtle',
    alignClass(col.align),
  ];
  if (col.fixed === 'left') {
    classes.push('sticky left-0 z-20');
    if (scrolledLeft.value) classes.push('ui-v2-sticky-left-shadow');
  } else if (col.fixed === 'right') {
    classes.push('sticky right-0 z-20');
    if (scrolledRight.value) classes.push('ui-v2-sticky-right-shadow');
  }
  return classes;
}

function bodyCellClasses(col: DataTableColumn): string[] {
  const classes = ['px-4 py-3 align-top', alignClass(col.align)];
  if (col.numeric) classes.push('num-tabular');
  if (col.nowrap) classes.push('whitespace-nowrap');
  if (col.fixed === 'left') {
    classes.push('sticky left-0 z-10 bg-surface group-hover:bg-surface-hover transition-colors duration-120');
    if (scrolledLeft.value) classes.push('ui-v2-sticky-left-shadow');
  } else if (col.fixed === 'right') {
    classes.push('sticky right-0 z-10 bg-surface group-hover:bg-surface-hover transition-colors duration-120');
    if (scrolledRight.value) classes.push('ui-v2-sticky-right-shadow');
  }
  return classes;
}

function cellWidthStyle(col: DataTableColumn): Record<string, string> {
  const style: Record<string, string> = {};
  if (col.width) style.width = col.width;
  if (col.minWidth) style.minWidth = col.minWidth;
  return style;
}

watch(
  () => [props.rows.length, props.loading],
  () => {
    setTimeout(updateScrollShadows, 0);
  },
);

onMounted(() => {
  updateScrollShadows();
  window.addEventListener('resize', updateScrollShadows);
});

onBeforeUnmount(() => {
  window.removeEventListener('resize', updateScrollShadows);
});
</script>

<template>
  <div>
    <AppLoadingState v-if="loading" variant="skeleton-table" :rows="skeletonRows" />

    <AppErrorState
      v-else-if="error"
      :title="errorTitle"
      :description="error"
      @retry="emit('retry')"
    />

    <template v-else-if="rows.length === 0">
      <slot name="empty">
        <AppEmptyState :title="emptyTitle" :description="emptyDescription" />
      </slot>
    </template>

    <template v-else>
      <div ref="scrollerRef" class="overflow-x-auto" @scroll="updateScrollShadows">
        <table
          class="w-full border-collapse text-left text-[13px]"
          :style="{ minWidth: minTableWidth }"
        >
          <thead>
            <tr class="border-b border-border-subtle bg-surface-subtle text-xs text-ink-muted">
              <th
                v-for="col in columns"
                :key="col.key"
                scope="col"
                :class="headerCellClasses(col)"
                :style="cellWidthStyle(col)"
              >
                <button
                  v-if="col.sortable"
                  type="button"
                  :class="[
                    'inline-flex items-center gap-1 font-medium text-ink-muted hover:text-ink transition-colors',
                    col.align === 'right' ? 'flex-row-reverse' : '',
                  ]"
                  @click="handleSortClick(col)"
                >
                  <span>{{ col.label }}</span>
                  <ArrowUp
                    v-if="sortKey === col.key && sortOrder === 'asc'"
                    class="h-3.5 w-3.5 text-brand"
                    :stroke-width="1.75"
                  />
                  <ArrowDown
                    v-else-if="sortKey === col.key && sortOrder === 'desc'"
                    class="h-3.5 w-3.5 text-brand"
                    :stroke-width="1.75"
                  />
                  <ArrowUpDown v-else class="h-3 w-3 opacity-60" :stroke-width="1.5" />
                </button>
                <span v-else>{{ col.label }}</span>
              </th>
            </tr>
          </thead>
          <tbody>
            <tr
              v-for="(row, rowIndex) in rows"
              :key="resolveRowKey(row, rowIndex)"
              class="group border-b border-border-subtle last:border-b-0 hover:bg-surface-hover transition-colors duration-120"
            >
              <td
                v-for="col in columns"
                :key="col.key"
                :class="bodyCellClasses(col)"
                :style="cellWidthStyle(col)"
              >
                <slot :name="`cell-${col.key}`" :row="row" :value="row[col.key]" :index="rowIndex">
                  <span>{{ row[col.key] ?? '—' }}</span>
                </slot>
              </td>
            </tr>
          </tbody>
        </table>
      </div>

      <AppPagination
        v-if="page !== undefined && pageSize !== undefined && total !== undefined && total > 0"
        :page="page"
        :page-size="pageSize"
        :total="total"
        :page-size-options="pageSizeOptions"
        @update:page="emit('update:page', $event)"
        @update:page-size="emit('update:pageSize', $event)"
        @change="emit('page-change', $event)"
      />
    </template>
  </div>
</template>
