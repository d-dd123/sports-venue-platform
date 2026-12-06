<script setup lang="ts">
import { computed, nextTick, reactive, ref, watch } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { appealApi } from '@/api/appeal';
import { formatFieldErrors } from '@/auth/validation';
import { isApiRequestError } from '@/types/api';
import type { AppealTargetType, GovernanceAppealSummary } from '@/types/appeal';

const props = defineProps<{
  modelValue: boolean;
  targetType: AppealTargetType;
  targetName: string;
  venueId?: string | null;
  governanceReason?: string | null;
  defaultContactName?: string | null;
  defaultContactPhone?: string | null;
}>();

const emit = defineEmits<{
  'update:modelValue': [value: boolean];
  submitted: [appeal: GovernanceAppealSummary];
}>();

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorBanner = ref('');

const form = reactive({
  appealContent: '',
  contactName: '',
  contactPhone: '',
});

const dialogTitle = computed(() =>
  props.targetType === 'MERCHANT' ? '提交商家主体恢复申诉' : '提交场馆整改申诉',
);

const targetLabel = computed(() =>
  props.targetType === 'MERCHANT' ? '申诉商家主体' : '申诉目标场馆',
);

const rules: FormRules<typeof form> = {
  appealContent: [
    { required: true, message: '请填写整改措施与申诉说明', trigger: ['blur', 'change'] },
    { max: 512, message: '申诉说明不能超过 512 个字符', trigger: ['blur', 'change'] },
  ],
  contactName: [{ max: 64, message: '联系人姓名不能超过 64 个字符', trigger: ['blur', 'change'] }],
  contactPhone: [{ max: 32, message: '联系电话不能超过 32 个字符', trigger: ['blur', 'change'] }],
};

watch(
  () => props.modelValue,
  async (visible) => {
    errorBanner.value = '';
    if (!visible) {
      return;
    }
    form.appealContent = '';
    form.contactName = props.defaultContactName?.trim() || '';
    form.contactPhone = props.defaultContactPhone?.trim() || '';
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

async function handleSubmit(): Promise<void> {
  if (!formRef.value) {
    return;
  }
  errorBanner.value = '';

  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  submitting.value = true;
  try {
    const created = await appealApi.submitAppeal({
      targetType: props.targetType,
      venueId: props.targetType === 'VENUE' ? props.venueId ?? null : null,
      appealContent: form.appealContent.trim(),
      contactName: form.contactName.trim() || null,
      contactPhone: form.contactPhone.trim() || null,
    });
    ElMessage.success('申诉已提交，请耐心等待平台审核');
    emit('submitted', created);
    emit('update:modelValue', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      errorBanner.value = formatFieldErrors(error.details) || error.message;
    } else {
      errorBanner.value = '提交申诉失败，请稍后重试';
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
    width="560px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <div class="appeal-context-box">
      <div class="context-row">
        <span class="context-label">{{ targetLabel }}</span>
        <strong class="context-value">{{ targetName || '当前主体' }}</strong>
      </div>
      <div class="context-row is-reason">
        <span class="context-label">当前治理原因</span>
        <span class="context-reason">
          {{ governanceReason?.trim() || '平台暂无补充原因说明，请在下方填写核查或整改情况' }}
        </span>
      </div>
    </div>

    <el-alert
      v-if="errorBanner"
      :title="errorBanner"
      type="error"
      show-icon
      :closable="false"
      class="dialog-alert"
    />

    <el-form
      ref="formRef"
      :model="form"
      :rules="rules"
      label-position="top"
      require-asterisk-position="right"
    >
      <el-form-item label="整改措施与申诉说明" prop="appealContent">
        <el-input
          v-model="form.appealContent"
          type="textarea"
          :rows="4"
          maxlength="512"
          show-word-limit
          placeholder="请具体说明问题排查结果、已完成的整改措施或需平台核实的情况"
        />
      </el-form-item>

      <div class="contact-grid">
        <el-form-item label="补充联系人（选填）" prop="contactName">
          <el-input v-model="form.contactName" maxlength="64" placeholder="便于审核人员沟通" />
        </el-form-item>
        <el-form-item label="补充联系电话（选填）" prop="contactPhone">
          <el-input v-model="form.contactPhone" maxlength="32" placeholder="手机号或座机" />
        </el-form-item>
      </div>
    </el-form>

    <div class="appeal-hint">
      {{
        targetType === 'MERCHANT'
          ? '申诉通过后，商家主体将自动恢复为启用状态；若名下存在被单独强制下架的场馆，需待商家恢复后再逐一整改申诉。'
          : '申诉通过后，该场馆将恢复为「未上架」，确认无误后您可自行重新上架营业。'
      }}
    </div>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          提交申诉
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.appeal-context-box {
  margin-bottom: 16px;
  padding: 12px 16px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-warning-bg);
  border: 1px solid var(--svp-warning-border);
  display: flex;
  flex-direction: column;
  gap: 8px;
}

.context-row {
  display: flex;
  gap: 12px;
  align-items: flex-start;
  font-size: 13px;
}

.context-label {
  flex-shrink: 0;
  color: var(--svp-warning-text);
  font-weight: 600;
  min-width: 84px;
}

.context-value {
  color: var(--svp-text-primary);
}

.context-reason {
  color: var(--svp-warning-text);
  line-height: 1.5;
  white-space: pre-wrap;
}

.dialog-alert {
  margin-bottom: 16px;
}

.contact-grid {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 12px;
}

.appeal-hint {
  margin-top: 4px;
  padding: 12px;
  border-radius: var(--svp-radius-md);
  background: var(--svp-bg-subtle);
  color: var(--svp-text-secondary);
  font-size: 12px;
  line-height: 1.5;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 12px;
}

@media (max-width: 600px) {
  .contact-grid {
    grid-template-columns: 1fr;
  }
}
</style>
