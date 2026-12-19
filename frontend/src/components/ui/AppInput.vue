<script setup lang="ts">
import { computed, ref, useId } from 'vue';
import { Eye, EyeOff, X } from 'lucide-vue-next';

export type InputSize = 'sm' | 'md' | 'lg';

const props = withDefaults(
  defineProps<{
    modelValue: string | number | null | undefined;
    type?: 'text' | 'password' | 'search' | 'tel' | 'number' | 'email';
    label?: string;
    placeholder?: string;
    hint?: string;
    error?: string;
    required?: boolean;
    disabled?: boolean;
    readonly?: boolean;
    clearable?: boolean;
    numeric?: boolean;
    size?: InputSize;
    maxlength?: number;
    autocomplete?: string;
    id?: string;
  }>(),
  {
    type: 'text',
    label: '',
    placeholder: '',
    hint: '',
    error: '',
    required: false,
    disabled: false,
    readonly: false,
    clearable: false,
    numeric: false,
    size: 'md',
    maxlength: undefined,
    autocomplete: undefined,
    id: undefined,
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void;
  (e: 'enter'): void;
  (e: 'clear'): void;
  (e: 'blur', event: FocusEvent): void;
}>();

const autoId = useId();
const inputId = computed(() => props.id || `app-input-${autoId}`);
const passwordVisible = ref(false);

const stringValue = computed(() =>
  props.modelValue === null || props.modelValue === undefined ? '' : String(props.modelValue),
);

const nativeType = computed(() => {
  if (props.type === 'password') {
    return passwordVisible.value ? 'text' : 'password';
  }
  return props.type;
});

const showClear = computed(
  () => props.clearable && !props.disabled && !props.readonly && stringValue.value.length > 0,
);

const controlHeightStyle = computed(() => {
  if (props.size === 'sm') return { height: 'var(--control-height-sm)' };
  if (props.size === 'lg') return { height: 'var(--control-height-lg)' };
  return { height: 'var(--control-height-md)' };
});

function handleInput(event: Event): void {
  emit('update:modelValue', (event.target as HTMLInputElement).value);
}

function handleClear(): void {
  emit('update:modelValue', '');
  emit('clear');
}
</script>

<template>
  <div class="w-full">
    <label
      v-if="label"
      :for="inputId"
      class="mb-1.5 block text-xs font-medium text-ink"
    >
      <span>{{ label }}</span>
      <span v-if="required" class="ml-0.5 text-status-danger-text" aria-hidden="true">*</span>
    </label>

    <div
      :style="controlHeightStyle"
      :class="[
        'flex w-full items-center gap-2 rounded-control border bg-surface px-3 text-[13px] transition-colors duration-120',
        error
          ? 'border-status-danger-solid focus-within:border-status-danger-solid'
          : 'border-border-control hover:border-ink-secondary focus-within:border-brand',
        disabled ? 'bg-surface-subtle text-ink-disabled cursor-not-allowed' : 'text-ink',
      ]"
    >
      <span v-if="$slots.prefix" class="flex shrink-0 items-center text-ink-muted">
        <slot name="prefix" />
      </span>

      <input
        :id="inputId"
        :type="nativeType"
        :value="stringValue"
        :placeholder="placeholder"
        :disabled="disabled"
        :readonly="readonly"
        :maxlength="maxlength"
        :autocomplete="autocomplete"
        :aria-invalid="Boolean(error) || undefined"
        :aria-describedby="error ? `${inputId}-err` : hint ? `${inputId}-hint` : undefined"
        :class="[
          'h-full w-full min-w-0 bg-transparent text-[13px] text-inherit placeholder:text-ink-placeholder outline-none disabled:cursor-not-allowed',
          numeric ? 'num-tabular' : '',
        ]"
        @input="handleInput"
        @keydown.enter="emit('enter')"
        @blur="emit('blur', $event)"
      />

      <button
        v-if="showClear"
        type="button"
        class="flex h-5 w-5 shrink-0 items-center justify-center rounded text-ink-muted hover:bg-surface-hover hover:text-ink"
        aria-label="清空输入"
        @click="handleClear"
      >
        <X class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
      </button>

      <button
        v-if="type === 'password' && !disabled"
        type="button"
        class="flex h-5 w-5 shrink-0 items-center justify-center rounded text-ink-muted hover:bg-surface-hover hover:text-ink"
        :aria-label="passwordVisible ? '隐藏密码' : '显示密码'"
        @click="passwordVisible = !passwordVisible"
      >
        <EyeOff v-if="passwordVisible" class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
        <Eye v-else class="h-3.5 w-3.5" :stroke-width="1.5" aria-hidden="true" />
      </button>

      <span v-if="$slots.suffix" class="flex shrink-0 items-center text-ink-muted">
        <slot name="suffix" />
      </span>
    </div>

    <p v-if="error" :id="`${inputId}-err`" class="mt-1 text-xs text-status-danger-text leading-snug">
      {{ error }}
    </p>
    <p v-else-if="hint" :id="`${inputId}-hint`" class="mt-1 text-[11px] text-ink-muted leading-snug">
      {{ hint }}
    </p>
  </div>
</template>
