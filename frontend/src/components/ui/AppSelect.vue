<script setup lang="ts">
import { computed, nextTick, onBeforeUnmount, onMounted, ref, useId } from 'vue';
import { Check, ChevronDown, Search, X } from 'lucide-vue-next';

export interface SelectOption<T extends string | number = string> {
  label: string;
  value: T;
  description?: string;
  disabled?: boolean;
}

const props = withDefaults(
  defineProps<{
    modelValue: string | number | null | undefined;
    options: Array<SelectOption<string | number>>;
    label?: string;
    placeholder?: string;
    hint?: string;
    error?: string;
    required?: boolean;
    disabled?: boolean;
    clearable?: boolean;
    searchable?: boolean;
    size?: 'sm' | 'md' | 'lg';
    emptyText?: string;
    id?: string;
  }>(),
  {
    label: '',
    placeholder: '请选择',
    hint: '',
    error: '',
    required: false,
    disabled: false,
    clearable: false,
    searchable: false,
    size: 'md',
    emptyText: '无匹配选项',
    id: undefined,
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string | number | ''): void;
  (e: 'change', value: string | number | ''): void;
}>();

const autoId = useId();
const selectId = computed(() => props.id || `app-select-${autoId}`);
const rootRef = ref<HTMLElement | null>(null);
const searchInputRef = ref<HTMLInputElement | null>(null);
const open = ref(false);
const query = ref('');
const highlightedIndex = ref(-1);

const selectedOption = computed(
  () => props.options.find((opt) => opt.value === props.modelValue) ?? null,
);

const filteredOptions = computed(() => {
  const q = query.value.trim().toLowerCase();
  if (!q) return props.options;
  return props.options.filter(
    (opt) =>
      opt.label.toLowerCase().includes(q) ||
      String(opt.value).toLowerCase().includes(q) ||
      (opt.description?.toLowerCase().includes(q) ?? false),
  );
});

const controlHeightStyle = computed(() => {
  if (props.size === 'sm') return { height: 'var(--control-height-sm)' };
  if (props.size === 'lg') return { height: 'var(--control-height-lg)' };
  return { height: 'var(--control-height-md)' };
});

const showClear = computed(
  () =>
    props.clearable &&
    !props.disabled &&
    props.modelValue !== '' &&
    props.modelValue !== null &&
    props.modelValue !== undefined,
);

async function toggleOpen(): Promise<void> {
  if (props.disabled) return;
  open.value = !open.value;
  if (open.value) {
    query.value = '';
    const idx = filteredOptions.value.findIndex((o) => o.value === props.modelValue);
    highlightedIndex.value = idx >= 0 ? idx : 0;
    if (props.searchable) {
      await nextTick();
      searchInputRef.value?.focus();
    }
  }
}

function closeDropdown(): void {
  open.value = false;
  query.value = '';
}

function selectOption(opt: SelectOption<string | number>): void {
  if (opt.disabled) return;
  emit('update:modelValue', opt.value);
  emit('change', opt.value);
  closeDropdown();
}

function clearSelection(): void {
  emit('update:modelValue', '');
  emit('change', '');
  closeDropdown();
}

function handleKeydown(event: KeyboardEvent): void {
  if (props.disabled) return;
  if (event.key === 'Escape') {
    closeDropdown();
    return;
  }
  if (!open.value && (event.key === 'Enter' || event.key === ' ' || event.key === 'ArrowDown')) {
    event.preventDefault();
    void toggleOpen();
    return;
  }
  if (!open.value) return;

  const list = filteredOptions.value;
  if (event.key === 'ArrowDown') {
    event.preventDefault();
    if (list.length === 0) return;
    highlightedIndex.value = (highlightedIndex.value + 1) % list.length;
  } else if (event.key === 'ArrowUp') {
    event.preventDefault();
    if (list.length === 0) return;
    highlightedIndex.value = (highlightedIndex.value - 1 + list.length) % list.length;
  } else if (event.key === 'Enter') {
    event.preventDefault();
    const target = list[highlightedIndex.value];
    if (target && !target.disabled) {
      selectOption(target);
    }
  }
}

function handleDocumentClick(event: MouseEvent): void {
  if (rootRef.value && !rootRef.value.contains(event.target as Node)) {
    closeDropdown();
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
  <div ref="rootRef" class="relative w-full">
    <label v-if="label" :for="selectId" class="mb-1.5 block text-xs font-medium text-ink">
      <span>{{ label }}</span>
      <span v-if="required" class="ml-0.5 text-status-danger-text" aria-hidden="true">*</span>
    </label>

    <button
      :id="selectId"
      type="button"
      role="combobox"
      :aria-expanded="open"
      :aria-controls="`${selectId}-listbox`"
      :aria-invalid="Boolean(error) || undefined"
      :disabled="disabled"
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
      @keydown="handleKeydown"
    >
      <span :class="['truncate', selectedOption ? 'text-ink' : 'text-ink-placeholder']">
        {{ selectedOption ? selectedOption.label : placeholder }}
      </span>
      <span class="flex shrink-0 items-center gap-1">
        <span
          v-if="showClear"
          role="button"
          tabindex="-1"
          class="flex h-4 w-4 items-center justify-center rounded text-ink-muted hover:bg-surface-hover hover:text-ink"
          aria-label="清除选择"
          @click.stop="clearSelection"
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
      :id="`${selectId}-listbox`"
      role="listbox"
      class="absolute left-0 right-0 mt-1.5 rounded-card border border-border-default bg-surface py-1 overflow-hidden"
      :style="{ boxShadow: 'var(--shadow-popover)', zIndex: 'var(--z-popover)' }"
    >
      <div v-if="searchable" class="border-b border-border-subtle px-2 py-1.5">
        <div class="flex h-7 items-center gap-1.5 rounded-control border border-border-default bg-surface-subtle px-2">
          <Search class="h-3.5 w-3.5 text-ink-muted shrink-0" :stroke-width="1.5" aria-hidden="true" />
          <input
            ref="searchInputRef"
            v-model="query"
            type="text"
            placeholder="搜索选项..."
            class="h-full w-full bg-transparent text-xs text-ink placeholder:text-ink-placeholder outline-none"
            @keydown="handleKeydown"
          />
        </div>
      </div>

      <div class="max-h-60 overflow-y-auto py-0.5">
        <div
          v-if="filteredOptions.length === 0"
          class="px-3 py-4 text-center text-xs text-ink-muted"
        >
          {{ emptyText }}
        </div>
        <button
          v-for="(opt, idx) in filteredOptions"
          :key="String(opt.value)"
          type="button"
          role="option"
          :disabled="opt.disabled"
          :aria-selected="opt.value === modelValue"
          :class="[
            'flex w-full items-center justify-between gap-2 px-3 py-2 text-left text-[13px] transition-colors',
            opt.disabled
              ? 'text-ink-disabled cursor-not-allowed'
              : opt.value === modelValue
                ? 'bg-brand-soft text-brand font-medium'
                : idx === highlightedIndex
                  ? 'bg-surface-hover text-ink'
                  : 'text-ink hover:bg-surface-hover',
          ]"
          @mouseenter="highlightedIndex = idx"
          @click="selectOption(opt)"
        >
          <div class="min-w-0">
            <div class="truncate">{{ opt.label }}</div>
            <div v-if="opt.description" class="text-[11px] text-ink-muted truncate">
              {{ opt.description }}
            </div>
          </div>
          <Check
            v-if="opt.value === modelValue"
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
