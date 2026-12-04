<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue';
import type { FormInstance, FormRules } from 'element-plus';
import { merchantApi } from '@/api/merchant';
import { formatFieldErrors, phoneRules } from '@/auth/validation';
import { isApiRequestError } from '@/types/api';
import type { MerchantApplication } from '@/types/merchant';

const props = defineProps<{
  modelValue: boolean;
  application: MerchantApplication | null;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  success: [application: MerchantApplication];
}>();

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  businessName: '',
  contactName: '',
  contactPhone: '',
});

const isEditable = computed(
  () => !props.application || props.application.merchantStatus === 'REJECTED',
);

const dialogTitle = computed(() => {
  if (!props.application) {
    return '申请成为商家';
  }
  if (props.application.merchantStatus === 'REJECTED') {
    return '修改并重新提交商家入驻申请';
  }
  return '商家入驻进度';
});

const rules: FormRules<typeof form> = {
  businessName: [
    { required: true, message: '请输入经营主体名称', trigger: ['blur', 'change'] },
    { max: 160, message: '经营主体名称不能超过 160 个字符', trigger: ['blur', 'change'] },
  ],
  contactName: [
    { required: true, message: '请输入联系人姓名', trigger: ['blur', 'change'] },
    { max: 80, message: '联系人姓名不能超过 80 个字符', trigger: ['blur', 'change'] },
  ],
  contactPhone: phoneRules,
};

watch(
  () => props.modelValue,
  async (visible) => {
    errorBanner.value = '';
    if (!visible) {
      return;
    }
    form.businessName = props.application?.businessName ?? '';
    form.contactName = props.application?.contactName ?? '';
    form.contactPhone = props.application?.contactPhone ?? '';
    await nextTick();
    formRef.value?.clearValidate();
  },
);

function handleClose(): void {
  if (submitting.value) {
    return;
  }
  emit('update:modelValue', false);
}

function formatDateTime(value?: string | null): string {
  if (!value) {
    return '-';
  }
  const date = new Date(value);
  return Number.isNaN(date.getTime()) ? value : date.toLocaleString();
}

async function handleSubmit(): Promise<void> {
  if (submitting.value || !formRef.value || !isEditable.value) {
    return;
  }

  errorBanner.value = '';
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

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
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="480px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="(val: boolean) => emit('update:modelValue', val)"
  >
    <el-alert
      v-if="application?.merchantStatus === 'PENDING'"
      title="您的商家入驻申请已提交，正在等待平台管理员审核，请耐心等待。"
      type="info"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-alert
      v-else-if="application?.merchantStatus === 'REJECTED'"
      :title="`上次申请未通过：${application.reviewReason || '未填写原因'}。您可以修改资料后重新提交。`"
      type="warning"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-alert
      v-else-if="application?.merchantStatus === 'DISABLED'"
      :title="`当前商家主体已停用${application.reviewReason ? `（原因：${application.reviewReason}）` : ''}，可前往商家工作台「申诉记录」提交恢复申诉。`"
      type="error"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-alert
      v-if="errorBanner"
      :title="errorBanner"
      type="error"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-form
      v-if="isEditable"
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      require-asterisk-position="right"
      @submit.prevent="handleSubmit"
    >
      <el-form-item label="经营主体名称" prop="businessName">
        <el-input
          v-model="form.businessName"
          placeholder="请输入球馆或运营企业名称"
          maxlength="160"
          clearable
        />
      </el-form-item>

      <el-form-item label="联系人姓名" prop="contactName">
        <el-input
          v-model="form.contactName"
          placeholder="请输入业务负责人姓名"
          maxlength="80"
          clearable
        />
      </el-form-item>

      <el-form-item label="联系手机号" prop="contactPhone">
        <el-input
          v-model.trim="form.contactPhone"
          placeholder="请输入 11 位中国大陆手机号"
          maxlength="11"
          inputmode="numeric"
          clearable
        />
      </el-form-item>
    </el-form>

    <el-descriptions v-else-if="application" :column="1" border>
      <el-descriptions-item label="经营主体名称">
        {{ application.businessName }}
      </el-descriptions-item>
      <el-descriptions-item label="联系人">
        {{ application.contactName }}
      </el-descriptions-item>
      <el-descriptions-item label="联系手机号">
        <span class="mono-text">{{ application.contactPhone }}</span>
      </el-descriptions-item>
      <el-descriptions-item label="当前状态">
        <el-tag
          size="small"
          :type="
            application.merchantStatus === 'ACTIVE'
              ? 'success'
              : application.merchantStatus === 'PENDING'
                ? 'warning'
                : 'danger'
          "
          effect="light"
        >
          {{
            application.merchantStatus === 'PENDING'
              ? '待审核'
              : application.merchantStatus === 'ACTIVE'
                ? '已通过'
                : '已停用'
          }}
        </el-tag>
      </el-descriptions-item>
      <el-descriptions-item label="最近更新时间">
        {{ formatDateTime(application.updatedAt) }}
      </el-descriptions-item>
    </el-descriptions>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">
          {{ isEditable ? '取消' : '关闭' }}
        </el-button>
        <el-button
          v-if="isEditable"
          type="primary"
          :loading="submitting"
          @click="handleSubmit"
        >
          {{ application?.merchantStatus === 'REJECTED' ? '修改并重新提交' : '提交入驻申请' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-alert {
  margin-bottom: 16px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}
</style>
