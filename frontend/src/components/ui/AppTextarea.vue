<script setup lang="ts">
import { computed, useId } from 'vue';

const props = withDefaults(
  defineProps<{
    modelValue: string | null | undefined;
    label?: string;
    placeholder?: string;
    hint?: string;
    error?: string;
    required?: boolean;
    disabled?: boolean;
    readonly?: boolean;
    rows?: number;
    maxlength?: number;
    showCount?: boolean;
    id?: string;
  }>(),
  {
    label: '',
    placeholder: '',
    hint: '',
    error: '',
    required: false,
    disabled: false,
    readonly: false,
    rows: 3,
    maxlength: undefined,
    showCount: true,
    id: undefined,
  },
);

const emit = defineEmits<{
  (e: 'update:modelValue', value: string): void;
  (e: 'blur', event: FocusEvent): void;
}>();

const autoId = useId();
const textareaId = computed(() => props.id || `app-textarea-${autoId}`);
const stringValue = computed(() => props.modelValue ?? '');

function handleInput(event: Event): void {
  emit('update:modelValue', (event.target as HTMLTextAreaElement).value);
}
</script>

<template>
  <div class="w-full">
    <div v-if="label || (showCount && maxlength)" class="mb-1.5 flex items-center justify-between gap-2">
      <label v-if="label" :for="textareaId" class="text-xs font-medium text-ink">
        <span>{{ label }}</span>
        <span v-if="required" class="ml-0.5 text-status-danger-text" aria-hidden="true">*</span>
      </label>
      <span
        v-if="showCount && maxlength"
        class="text-[11px] text-ink-muted num-tabular ml-auto"
      >
        {{ stringValue.length }} / {{ maxlength }}
      </span>
    </div>

    <textarea
      :id="textareaId"
      :value="stringValue"
      :rows="rows"
      :maxlength="maxlength"
      :placeholder="placeholder"
      :disabled="disabled"
      :readonly="readonly"
      :aria-invalid="Boolean(error) || undefined"
      :aria-describedby="error ? `${textareaId}-err` : hint ? `${textareaId}-hint` : undefined"
      :class="[
        'w-full rounded-control border bg-surface px-3 py-2 text-[13px] leading-relaxed text-ink placeholder:text-ink-placeholder transition-colors duration-120 resize-y outline-none',
        error
          ? 'border-status-danger-solid focus:border-status-danger-solid'
          : 'border-border-control hover:border-ink-secondary focus:border-brand',
        disabled ? 'bg-surface-subtle text-ink-disabled cursor-not-allowed resize-none' : '',
      ]"
      @input="handleInput"
      @blur="emit('blur', $event)"
    />

    <p v-if="error" :id="`${textareaId}-err`" class="mt-1 text-xs text-status-danger-text leading-snug">
      {{ error }}
    </p>
    <p v-else-if="hint" :id="`${textareaId}-hint`" class="mt-1 text-[11px] text-ink-muted leading-snug">
      {{ hint }}
    </p>
  </div>
</template>
