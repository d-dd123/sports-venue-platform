<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { merchantApi } from '@/api/merchant';
import {
  formatFieldErrors,
  mapApiFieldErrors,
  validatePhoneValue,
  validateRequiredText,
} from '@/auth/validation';
import { AppButton, AppDrawer, AppInlineAlert, AppInput, StatusBadge } from '@/components/ui';
import { MERCHANT_STATUS_SPEC } from '@/domain/statusRegistry';
import { isApiRequestError } from '@/types/api';
import type { MerchantApplication } from '@/types/merchant';
import { formatDateTime } from '@/utils/formatters';

const props = defineProps<{
  modelValue: boolean;
  application: MerchantApplication | null;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [application: MerchantApplication];
}>();

const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  businessName: '',
  contactName: '',
  contactPhone: '',
});

const fieldErrors = reactive({
  businessName: '',
  contactName: '',
  contactPhone: '',
});

const isEditable = computed(
  () => !props.application || props.application.merchantStatus === 'REJECTED',
);

const drawerTitle = computed(() => {
  if (!props.application) return '申请成为场馆商家';
  if (props.application.merchantStatus === 'REJECTED') return '修改并重新提交入驻申请';
  return '商家入驻进度';
});

const drawerSubtitle = computed(() => {
  if (!props.application) {
    return '审核通过后将为当前账号开通商家工作台权限，无需另建商家登录账号。';
  }
  if (props.application.merchantStatus === 'REJECTED') {
    return '根据平台驳回说明完善资料后可直接在原记录上重新提交。';
  }
  return '查看您提交的经营主体信息与平台审核结果。';
});

function clearErrors(): void {
  errorBanner.value = '';
  fieldErrors.businessName = '';
  fieldErrors.contactName = '';
  fieldErrors.contactPhone = '';
}

watch(
  () => props.modelValue,
  (visible) => {
    clearErrors();
    if (!visible) return;
    form.businessName = props.application?.businessName ?? '';
    form.contactName = props.application?.contactName ?? '';
    form.contactPhone = props.application?.contactPhone ?? '';
  },
);

function validateBusinessName(): boolean {
  fieldErrors.businessName = validateRequiredText(form.businessName, '经营主体名称', 160);
  return !fieldErrors.businessName;
}

function validateContactName(): boolean {
  fieldErrors.contactName = validateRequiredText(form.contactName, '联系人姓名', 80);
  return !fieldErrors.contactName;
}

function validateContactPhone(): boolean {
  fieldErrors.contactPhone = validatePhoneValue(form.contactPhone, '请输入 11 位联系手机号');
  return !fieldErrors.contactPhone;
}

function handleClose(): void {
  if (submitting.value) return;
  emit('update:modelValue', false);
}

async function handleSubmit(): Promise<void> {
  if (submitting.value || !isEditable.value) return;

  errorBanner.value = '';
  const ok1 = validateBusinessName();
  const ok2 = validateContactName();
  const ok3 = validateContactPhone();
  if (!ok1 || !ok2 || !ok3) return;

  submitting.value = true;
  try {
    const result = await merchantApi.submitApplication({
      businessName: form.businessName.trim(),
      contactName: form.contactName.trim(),
      contactPhone: form.contactPhone.trim(),
    });
    emit('success', result);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      const mapped = mapApiFieldErrors(error.details);
      if (mapped.businessName) fieldErrors.businessName = mapped.businessName;
      if (mapped.contactName) fieldErrors.contactName = mapped.contactName;
      if (mapped.contactPhone) fieldErrors.contactPhone = mapped.contactPhone;
      const detailText = formatFieldErrors(error.details);
      errorBanner.value = detailText ? `${error.message}：${detailText}` : error.message;
    } else {
      errorBanner.value = '提交商家申请失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppDrawer
    :open="modelValue"
    :title="drawerTitle"
    :subtitle="drawerSubtitle"
    size="md"
    :busy="submitting"
    @update:open="(val) => emit('update:modelValue', val)"
  >
    <div class="space-y-5">
      <AppInlineAlert
        v-if="application?.merchantStatus === 'PENDING'"
        tone="info"
        title="入驻申请审核中"
        description="您的商家入驻申请已提交，平台管理员审核通过后将为您开启商家工作台。"
      />

      <AppInlineAlert
        v-else-if="application?.merchantStatus === 'REJECTED'"
        tone="warning"
        title="上次申请未通过审核"
        :description="`驳回原因：${application.reviewReason || '平台未填写详细原因'}。您可以修改资料后重新提交。`"
      />

      <AppInlineAlert
        v-else-if="application?.merchantStatus === 'ACTIVE'"
        tone="success"
        title="入驻申请已通过"
        description="您的账号已具备场馆商家资格。若顶栏暂未出现商家工作台入口，请退出并重新登录以刷新权限会话。"
      />

      <AppInlineAlert
        v-else-if="application?.merchantStatus === 'DISABLED'"
        tone="danger"
        title="当前商家主体已停用"
        :description="`${application.reviewReason ? `停用原因：${application.reviewReason}。` : ''}可前往商家工作台「治理申诉记录」提交恢复申诉。`"
      />

      <AppInlineAlert
        v-if="errorBanner"
        tone="danger"
        :title="errorBanner"
        compact
      />

      <form v-if="isEditable" class="space-y-4" novalidate @submit.prevent="handleSubmit">
        <AppInput
          :model-value="form.businessName"
          label="经营主体名称"
          placeholder="请输入球馆或运营企业全称"
          hint="最多 160 个字符，审核通过后将作为场馆归属主体展示"
          :maxlength="160"
          required
          clearable
          :error="fieldErrors.businessName"
          :disabled="submitting"
          @update:model-value="(v) => { form.businessName = v; if (fieldErrors.businessName) validateBusinessName(); }"
          @blur="validateBusinessName"
        />

        <AppInput
          :model-value="form.contactName"
          label="联系人姓名"
          placeholder="请输入业务负责人姓名"
          :maxlength="80"
          required
          clearable
          :error="fieldErrors.contactName"
          :disabled="submitting"
          @update:model-value="(v) => { form.contactName = v; if (fieldErrors.contactName) validateContactName(); }"
          @blur="validateContactName"
        />

        <AppInput
          :model-value="form.contactPhone"
          label="联系手机号"
          type="tel"
          placeholder="请输入 11 位中国大陆手机号"
          hint="用于平台审核沟通与治理通知联系"
          :maxlength="11"
          numeric
          required
          clearable
          :error="fieldErrors.contactPhone"
          :disabled="submitting"
          @update:model-value="(v) => { form.contactPhone = v.trim(); if (fieldErrors.contactPhone) validateContactPhone(); }"
          @blur="validateContactPhone"
        />
      </form>

      <dl
        v-else-if="application"
        class="divide-y divide-border-subtle rounded-card border border-border-subtle bg-surface-subtle px-4"
      >
        <div class="flex items-center justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">当前状态</dt>
          <dd>
            <StatusBadge :spec="MERCHANT_STATUS_SPEC[application.merchantStatus]" />
          </dd>
        </div>
        <div class="flex items-start justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">经营主体名称</dt>
          <dd class="text-right font-medium text-ink break-words">{{ application.businessName }}</dd>
        </div>
        <div class="flex items-center justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">联系人</dt>
          <dd class="font-medium text-ink">{{ application.contactName }}</dd>
        </div>
        <div class="flex items-center justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">联系手机号</dt>
          <dd class="font-medium text-ink num-tabular">{{ application.contactPhone }}</dd>
        </div>
        <div v-if="application.reviewReason" class="flex items-start justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">平台审核说明</dt>
          <dd class="text-right text-ink-secondary break-words leading-relaxed">
            {{ application.reviewReason }}
          </dd>
        </div>
        <div class="flex items-center justify-between gap-4 py-3 text-xs">
          <dt class="text-ink-muted shrink-0">最近更新时间</dt>
          <dd class="text-ink-secondary num-tabular">{{ formatDateTime(application.updatedAt) }}</dd>
        </div>
      </dl>
    </div>

    <template #footer>
      <div class="flex items-center justify-end gap-3">
        <AppButton variant="secondary" :disabled="submitting" @click="handleClose">
          {{ isEditable ? '取消' : '关闭' }}
        </AppButton>
        <AppButton
          v-if="isEditable"
          variant="primary"
          :loading="submitting"
          @click="handleSubmit"
        >
          {{ application?.merchantStatus === 'REJECTED' ? '修改并重新提交' : '提交入驻申请' }}
        </AppButton>
      </div>
    </template>
  </AppDrawer>
</template>
