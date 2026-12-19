<script setup lang="ts">
import { computed, onBeforeUnmount, onMounted, ref, useId } from 'vue';
import { Check, ChevronDown, ChevronRight, X } from 'lucide-vue-next';

export interface CascaderOption {
  label: string;
  value: string;
  disabled?: boolean;
  children?: CascaderOption[];
}

const props = withDefaults(
  defineProps<{
    modelValue: string[];
    options: CascaderOption[];
    label?: string;
    placeholder?: string;
    hint?: string;
    error?: string;
    required?: boolean;
    disabled?: boolean;
    clearable?: boolean;
    separator?: string;
    size?: 'sm' | 'md' | 'lg';
    id?: string;
  }>(),
  {
    label: '',
    placeholder: '请选择级联项',
    hint: '',
    error: '',
    required: false,
    disabled: false,
    clearable: true,
    separator: ' / ',
    size: 'md',
    id: undefined,
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string[]): void;
  (e: 'change', value: string[], labels: string[]): void;
}>();

const autoId = useId();
const cascaderId = computed(() => props.id || `app-cascader-${autoId}`);
const rootRef = ref<HTMLElement | null>(null);
const open = ref(false);
const activePath = ref<string[]>([]);

const controlHeightStyle = computed(() => {
  if (props.size === 'sm') return { height: 'var(--control-height-sm)' };
  if (props.size === 'lg') return { height: 'var(--control-height-lg)' };
  return { height: 'var(--control-height-md)' };
});

function resolveLabels(values: string[]): string[] {
  const labels: string[] = [];
  let level = props.options;
  for (const val of values) {
    const found = level.find((item) => item.value === val);
    if (!found) break;
    labels.push(found.label);
    level = found.children ?? [];
  }
  return labels;
}

const displayLabels = computed(() => resolveLabels(props.modelValue));
const displayText = computed(() => displayLabels.value.join(props.separator));

const columns = computed<CascaderOption[][]>(() => {
  const result: CascaderOption[][] = [props.options];
  let currentLevel = props.options;
  for (const val of activePath.value) {
    const match = currentLevel.find((item) => item.value === val);
    if (match?.children && match.children.length > 0) {
      result.push(match.children);
      currentLevel = match.children;
    } else {
      break;
    }
  }
  return result;
});

function toggleOpen(): void {
  if (props.disabled) return;
  open.value = !open.value;
  if (open.value) {
    activePath.value = [...props.modelValue];
  }
}

function handleNodeClick(levelIdx: number, node: CascaderOption): void {
  if (node.disabled) return;
  const nextPath = [...activePath.value.slice(0, levelIdx), node.value];
  activePath.value = nextPath;

  if (!node.children || node.children.length === 0) {
    emit('update:modelValue', nextPath);
    emit('change', nextPath, resolveLabels(nextPath));
    open.value = false;
  }
}

function handleClear(): void {
  activePath.value = [];
  emit('update:modelValue', []);
  emit('change', [], []);
  open.value = false;
}

function handleDocumentClick(event: MouseEvent): void {
  if (rootRef.value && !rootRef.value.contains(event.target as Node)) {
    open.value = false;
  }
}

function handleKeydown(event: KeyboardEvent): void {
  if (event.key === 'Escape') {
    open.value = false;
  }
}

onMounted(() => {
  document.addEventListener('click', handleDocumentClick);
});

onBeforeUnmount(() => {
  document.removeEventListener('click', handleDocumentClick);
});
</script>

<template>
  <div ref="rootRef" class="relative w-full" @keydown="handleKeydown">
    <label v-if="label" :for="cascaderId" class="mb-1.5 block text-xs font-medium text-ink">
      <span>{{ label }}</span>
      <span v-if="required" class="ml-0.5 text-status-danger-text" aria-hidden="true">*</span>
    </label>

    <button
      :id="cascaderId"
      type="button"
      :disabled="disabled"
      :aria-expanded="open"
      :style="controlHeightStyle"
      :class="[
        'flex w-full items-center justify-between gap-2 rounded-control border bg-surface px-3 text-left text-[13px] transition-colors duration-120',
        error
          ? 'border-status-danger-solid'
          : open
            ? 'border-brand'
            : 'border-border-control hover:border-ink-secondary',
        disabled ? 'bg-surface-subtle text-ink-disabled cursor-not-allowed' : 'text-ink',
      ]"
      @click="toggleOpen"
    >
      <span :class="['truncate', displayText ? 'text-ink' : 'text-ink-placeholder']">
        {{ displayText || placeholder }}
      </span>
      <span class="flex shrink-0 items-center gap-1">
        <span
          v-if="clearable && !disabled && modelValue.length > 0"
          role="button"
          tabindex="-1"
          class="flex h-4 w-4 items-center justify-center rounded text-ink-muted hover:bg-surface-hover hover:text-ink"
          aria-label="清除选择"
          @click.stop="handleClear"
        >
          <X class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
        </span>
        <ChevronDown
          class="h-3.5 w-3.5 text-ink-muted transition-transform duration-120"
          :class="open ? 'rotate-180' : ''"
          :stroke-width="1.5"
          aria-hidden="true"
        />
      </span>
    </button>

    <div
      v-if="open"
      class="absolute left-0 mt-1.5 inline-flex rounded-card border border-border-default bg-surface overflow-hidden"
      :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
    >
      <div
        v-for="(col, colIdx) in columns"
        :key="`col-${colIdx}`"
        class="w-[168px] max-h-64 overflow-y-auto py-1 border-r border-border-subtle last:border-r-0"
      >
        <div v-if="col.length === 0" class="px-3 py-4 text-center text-xs text-ink-muted">
          暂无选项
        </div>
        <button
          v-for="node in col"
          :key="node.value"
          type="button"
          :disabled="node.disabled"
          :class="[
            'flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-[13px] transition-colors',
            node.disabled
              ? 'text-ink-disabled cursor-not-allowed'
              : activePath[colIdx] === node.value
                ? 'bg-brand-soft text-brand font-medium'
                : 'text-ink hover:bg-surface-hover',
          ]"
          @click="handleNodeClick(colIdx, node)"
        >
          <span class="truncate">{{ node.label }}</span>
          <ChevronRight
            v-if="node.children && node.children.length > 0"
            class="h-3.5 w-3.5 shrink-0 text-ink-muted"
            :stroke-width="1.5"
            aria-hidden="true"
          />
          <Check
            v-else-if="modelValue[colIdx] === node.value && modelValue.length === colIdx + 1"
            class="h-3.5 w-3.5 shrink-0 text-brand"
            :stroke-width="2"
            aria-hidden="true"
          />
        </button>
      </div>
    </div>

    <p v-if="error" class="mt-1 text-xs text-status-danger-text leading-snug">{{ error }}</p>
    <p v-else-if="hint" class="mt-1 text-[11px] text-ink-muted leading-snug">{{ hint }}</p>
  </div>
</template>
