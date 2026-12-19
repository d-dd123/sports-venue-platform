<script setup lang="ts">
import { computed, ref, watch } from 'vue';
import AppButton from './AppButton.vue';
import AppInlineAlert from './AppInlineAlert.vue';
import AppModal from './AppModal.vue';
import AppTextarea from './AppTextarea.vue';

const props = withDefaults(
  defineProps<{
    open: boolean;
    title: string;
    subtitle?: string;
    description?: string;
    impactWarning?: string;
    tone?: 'primary' | 'warning' | 'danger';
    confirmText?: string;
    cancelText?: string;
    busy?: boolean;
    requireReason?: boolean;
    reasonLabel?: string;
    reasonPlaceholder?: string;
    reasonMaxLength?: number;
    error?: string;
    width?: 'sm' | 'md';
  }>(),
  {
    subtitle: '',
    description: '',
    impactWarning: '',
    tone: 'primary',
    confirmText: '确认',
    cancelText: '取消',
    busy: false,
    requireReason: false,
    reasonLabel: '操作说明 / 审核理由',
    reasonPlaceholder: '请填写具体原因，系统将写入审计日志（非空白）',
    reasonMaxLength: 500,
    error: '',
    width: 'sm',
  },
);

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'confirm', reason: string): void;
}>();

const reason = ref('');
const localError = ref('');

watch(
  () => props.open,
  (isOpen) => {
    if (isOpen) {
      reason.value = '';
      localError.value = '';
    }
  },
);

const displayError = computed(() => props.error || localError.value);
const confirmVariant = computed(() => (props.tone === 'danger' ? 'danger' : 'primary'));
const alertTone = computed<'danger' | 'warning' | 'info'>(() => {
  if (props.tone === 'danger') return 'danger';
  if (props.tone === 'warning') return 'warning';
  return 'info';
});

function handleConfirm(): void {
  if (props.busy) return;
  localError.value = '';
  const trimmed = reason.value.trim();
  if (props.requireReason && !trimmed) {
    localError.value = `请填写${props.reasonLabel}`;
    return;
  }
  emit('confirm', trimmed);
}
</script>

<template>
  <AppModal
    :open="open"
    :title="title"
    :subtitle="subtitle"
    :width="width"
    :busy="busy"
    @update:open="emit('update:open', $event)"
  >
    <div class="space-y-4">
      <AppInlineAlert v-if="impactWarning" :tone="alertTone" compact :description="impactWarning" />

      <p v-if="description" class="text-[13px] text-ink-secondary leading-relaxed">
        {{ description }}
      </p>

      <slot />

      <AppTextarea
        v-if="requireReason"
        v-model="reason"
        :label="reasonLabel"
        :placeholder="reasonPlaceholder"
        :maxlength="reasonMaxLength"
        :rows="3"
        :disabled="busy"
        :error="localError"
        required
      />

      <AppInlineAlert
        v-if="displayError && (!requireReason || error)"
        tone="danger"
        compact
        :description="displayError"
      />
    </div>

    <template #footer>
      <AppButton variant="ghost" :disabled="busy" @click="emit('update:open', false)">
        {{ cancelText }}
      </AppButton>
      <AppButton :variant="confirmVariant" :loading="busy" @click="handleConfirm">
        {{ confirmText }}
      </AppButton>
    </template>
  </AppModal>
</template>
