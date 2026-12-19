<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { appealApi } from '@/api/appeal';
import AppButton from '@/components/ui/AppButton.vue';
import AppInlineAlert from '@/components/ui/AppInlineAlert.vue';
import AppInput from '@/components/ui/AppInput.vue';
import AppModal from '@/components/ui/AppModal.vue';
import AppTextarea from '@/components/ui/AppTextarea.vue';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import type { AppealTargetType, GovernanceAppealSummary } from '@/types/appeal';

const props = defineProps<{
  open: boolean;
  targetType: AppealTargetType;
  targetName: string;
  venueId?: string | null;
  governanceReason?: string | null;
  defaultContactName?: string | null;
  defaultContactPhone?: string | null;
}>();

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'submitted', appeal: GovernanceAppealSummary): void;
}>();

const toast = useAppToast();
const submitting = ref(false);
const errorBanner = ref('');
const contentError = ref('');

const form = reactive({
  appealContent: '',
  contactName: '',
  contactPhone: '',
});

const modalTitle = computed(() =>
  props.targetType === 'MERCHANT' ? '提交商家主体恢复申诉' : '提交场馆整改申诉',
);

const outcomeHint = computed(() =>
  props.targetType === 'MERCHANT'
    ? '平台审核通过后，商家主体将自动恢复为「正常合作」状态并解除工作台只读限制。'
    : '平台审核通过后，场馆将自动解除强制下架并恢复为「未上架」状态，确认配置无误后即可手动开启营业。',
);

watch(
  () => props.open,
  (isOpen) => {
    if (isOpen) {
      errorBanner.value = '';
      contentError.value = '';
      form.appealContent = '';
      form.contactName = props.defaultContactName?.trim() || '';
      form.contactPhone = props.defaultContactPhone?.trim() || '';
    }
  },
  { immediate: true },
);

async function handleSubmit(): Promise<void> {
  if (submitting.value) return;
  submitting.value = true;
  errorBanner.value = '';
  contentError.value = '';

  const content = form.appealContent.trim();
  if (!content) {
    contentError.value = '请填写具体的整改或申诉说明（不可仅输入空格）';
    submitting.value = false;
    return;
  }
  if (content.length > 512) {
    contentError.value = '整改说明长度不能超过 512 个字符';
    submitting.value = false;
    return;
  }

  try {
    const created = await appealApi.submitAppeal({
      targetType: props.targetType,
      venueId: props.targetType === 'VENUE' ? (props.venueId ?? null) : null,
      appealContent: content,
      contactName: form.contactName.trim() || null,
      contactPhone: form.contactPhone.trim() || null,
    });
    toast.success('整改申诉已提交，请等待平台审核');
    emit('submitted', created);
    emit('update:open', false);
  } catch (error) {
    errorBanner.value = isApiRequestError(error) ? error.message : '提交申诉失败，请稍后重试';
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppModal
    :open="open"
    :title="modalTitle"
    :subtitle="targetName"
    width="md"
    :busy="submitting"
    @update:open="emit('update:open', $event)"
  >
    <form id="appeal-form-v2" class="space-y-4" novalidate @submit.prevent="handleSubmit">
      <div class="rounded-card border border-status-danger-border bg-status-danger-bg px-3.5 py-3 text-xs space-y-1">
        <div class="font-semibold text-status-danger-text">
          原平台治理原因（{{ targetType === 'MERCHANT' ? '商家主体停用' : '场馆强制下架' }}）
        </div>
        <div class="text-status-danger-text/90 leading-relaxed">
          {{ governanceReason || '平台未提供具体文字原因' }}
        </div>
      </div>

      <AppInlineAlert v-if="errorBanner" tone="danger" compact :description="errorBanner" />

      <AppTextarea
        id="appeal-content"
        v-model="form.appealContent"
        label="整改与申诉说明"
        placeholder="请具体说明已完成的问题整改措施与恢复运营依据"
        hint="平台审核员将对照原治理原因核查此说明"
        :error="contentError"
        :rows="4"
        :maxlength="512"
        required
        @update:model-value="contentError = ''"
      />

      <div class="grid grid-cols-2 gap-3">
        <AppInput
          id="appeal-contact-name"
          v-model="form.contactName"
          label="联系人（选填）"
          placeholder="便于审核员联系核实"
          :maxlength="64"
        />
        <AppInput
          id="appeal-contact-phone"
          v-model="form.contactPhone"
          label="联系电话（选填）"
          placeholder="手机号或座机"
          :maxlength="32"
          numeric
        />
      </div>

      <AppInlineAlert tone="info" compact :description="outcomeHint" />
    </form>

    <template #footer>
      <AppButton variant="ghost" :disabled="submitting" @click="emit('update:open', false)">
        取消
      </AppButton>
      <AppButton type="submit" form="appeal-form-v2" variant="primary" :loading="submitting">
        提交整改申诉
      </AppButton>
    </template>
  </AppModal>
</template>
