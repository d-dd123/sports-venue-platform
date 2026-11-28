<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { ElMessage, type FormInstance, type FormRules } from 'element-plus';
import { venueApi } from '@/api/venue';
import { isApiRequestError } from '@/types/api';
import { SPORT_TYPE_OPTIONS, type SportType, type VenueSummary } from '@/types/venue';

const props = defineProps<{
  modelValue: boolean;
  venue?: VenueSummary | null;
}>();

const emit = defineEmits<{
  (e: 'update:modelValue', value: boolean): void;
  (e: 'success', venue: VenueSummary): void;
}>();

const formRef = ref<FormInstance>();
const submitting = ref(false);
const errorMessage = ref('');

const form = reactive<{
  venueName: string;
  sportTypes: SportType[];
  contactPhone: string;
  province: string;
  city: string;
  district: string;
  address: string;
  zoneId: string;
  description: string;
}>({
  venueName: '',
  sportTypes: [],
  contactPhone: '',
  province: '',
  city: '',
  district: '',
  address: '',
  zoneId: 'Asia/Shanghai',
  description: '',
});

const isEditMode = computed(() => Boolean(props.venue));

const dialogTitle = computed(() => (isEditMode.value ? '编辑场馆信息' : '新增场馆'));

const rules: FormRules<typeof form> = {
  venueName: [
    { required: true, message: '请输入场馆名称', trigger: 'blur' },
    { max: 160, message: '场馆名称长度不能超过 160 个字符', trigger: 'blur' },
  ],
  sportTypes: [
    {
      type: 'array',
      required: true,
      min: 1,
      message: '请至少选择一种运动类型',
      trigger: 'change',
    },
  ],
  contactPhone: [
    { required: true, message: '请输入场馆联系电话', trigger: 'blur' },
    {
      pattern: /^[0-9-]{7,20}$/,
      message: '联系电话仅支持 7 到 20 位数字或短横线',
      trigger: 'blur',
    },
  ],
  province: [
    { required: true, message: '请输入所在省份', trigger: 'blur' },
    { max: 64, message: '省份长度不能超过 64 个字符', trigger: 'blur' },
  ],
  city: [
    { required: true, message: '请输入所在城市', trigger: 'blur' },
    { max: 64, message: '城市长度不能超过 64 个字符', trigger: 'blur' },
  ],
  district: [{ max: 64, message: '区县长度不能超过 64 个字符', trigger: 'blur' }],
  address: [
    { required: true, message: '请输入详细地址', trigger: 'blur' },
    { max: 320, message: '详细地址长度不能超过 320 个字符', trigger: 'blur' },
  ],
  zoneId: [{ max: 64, message: '时区标识长度不能超过 64 个字符', trigger: 'blur' }],
  description: [{ max: 1000, message: '场馆简介长度不能超过 1000 个字符', trigger: 'blur' }],
};

watch(
  () => props.modelValue,
  (visible) => {
    if (!visible) {
      return;
    }
    errorMessage.value = '';
    if (props.venue) {
      form.venueName = props.venue.venueName;
      form.sportTypes = [...props.venue.sportTypes];
      form.contactPhone = props.venue.contactPhone;
      form.province = props.venue.province;
      form.city = props.venue.city;
      form.district = props.venue.district || '';
      form.address = props.venue.address;
      form.zoneId = props.venue.zoneId || 'Asia/Shanghai';
      form.description = props.venue.description || '';
    } else {
      form.venueName = '';
      form.sportTypes = [];
      form.contactPhone = '';
      form.province = '';
      form.city = '';
      form.district = '';
      form.address = '';
      form.zoneId = 'Asia/Shanghai';
      form.description = '';
    }
    formRef.value?.clearValidate();
  },
);

function handleClose(): void {
  if (!submitting.value) {
    emit('update:modelValue', false);
  }
}

async function handleSubmit(): Promise<void> {
  if (submitting.value || !formRef.value) {
    return;
  }
  errorMessage.value = '';
  const valid = await formRef.value.validate().catch(() => false);
  if (!valid) {
    return;
  }

  submitting.value = true;
  try {
    const payload = {
      venueName: form.venueName.trim(),
      sportTypes: [...form.sportTypes],
      contactPhone: form.contactPhone.trim(),
      province: form.province.trim(),
      city: form.city.trim(),
      district: form.district.trim(),
      address: form.address.trim(),
      zoneId: form.zoneId.trim() || 'Asia/Shanghai',
      description: form.description.trim(),
    };

    const result = props.venue
      ? await venueApi.updateVenue(props.venue.venueId, payload)
      : await venueApi.createVenue(payload);

    ElMessage.success(props.venue ? '场馆信息已更新' : '场馆已创建并提交平台审核');
    emit('success', result);
    emit('update:modelValue', false);
  } catch (error) {
    errorMessage.value = isApiRequestError(error) ? error.message : '保存场馆失败，请稍后重试';
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <el-dialog
    :model-value="modelValue"
    :title="dialogTitle"
    width="580px"
    :close-on-click-modal="false"
    :close-on-press-escape="!submitting"
    :show-close="!submitting"
    destroy-on-close
    @update:model-value="emit('update:modelValue', $event)"
  >
    <el-alert
      v-if="venue?.reviewStatus === 'APPROVED'"
      type="info"
      :closable="false"
      show-icon
      class="dialog-alert"
      title="修改简介、联系电话或时区将保持已通过审核状态；若修改场馆名称、地址或运动类型，将自动重新提审（原营业状态不变）。"
    />

    <el-alert
      v-else-if="venue?.reviewStatus === 'REJECTED'"
      type="warning"
      :closable="false"
      show-icon
      class="dialog-alert"
      title="当前场馆处于已驳回状态，保存修改后将自动重新进入待审核状态。"
    />

    <el-alert
      v-if="errorMessage"
      type="error"
      :title="errorMessage"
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
      <el-form-item label="场馆名称" prop="venueName">
        <el-input
          v-model="form.venueName"
          maxlength="160"
          placeholder="请输入场馆全称，例如：星跃羽毛球中心"
        />
      </el-form-item>

      <div class="two-cols">
        <el-form-item label="支持运动类型（可多选）" prop="sportTypes">
          <el-select
            v-model="form.sportTypes"
            multiple
            collapse-tags
            collapse-tags-tooltip
            placeholder="请选择支持的运动项目"
            style="width: 100%"
          >
            <el-option
              v-for="opt in SPORT_TYPE_OPTIONS"
              :key="opt.value"
              :label="opt.label"
              :value="opt.value"
            />
          </el-select>
        </el-form-item>

        <el-form-item label="联系电话" prop="contactPhone">
          <el-input
            v-model="form.contactPhone"
            maxlength="20"
            placeholder="手机号或座机（如 021-66668888）"
          />
        </el-form-item>
      </div>

      <div class="three-cols">
        <el-form-item label="省份" prop="province">
          <el-input v-model="form.province" maxlength="64" placeholder="例如：上海市" />
        </el-form-item>
        <el-form-item label="城市" prop="city">
          <el-input v-model="form.city" maxlength="64" placeholder="例如：上海市" />
        </el-form-item>
        <el-form-item label="区县（选填）" prop="district">
          <el-input v-model="form.district" maxlength="64" placeholder="例如：浦东新区" />
        </el-form-item>
      </div>

      <el-form-item label="详细地址" prop="address">
        <el-input
          v-model="form.address"
          maxlength="320"
          placeholder="请输入街道、门牌号等详细地址"
        />
      </el-form-item>

      <el-form-item label="场馆时区（IANA）" prop="zoneId">
        <el-input v-model="form.zoneId" maxlength="64" placeholder="默认 Asia/Shanghai" />
      </el-form-item>

      <el-form-item label="场馆简介（选填）" prop="description">
        <el-input
          v-model="form.description"
          type="textarea"
          :rows="3"
          maxlength="1000"
          show-word-limit
          placeholder="可填写场地设施、停车服务、营业特色等说明"
        />
      </el-form-item>
    </el-form>

    <template #footer>
      <div class="dialog-footer">
        <el-button :disabled="submitting" @click="handleClose">取消</el-button>
        <el-button type="primary" :loading="submitting" @click="handleSubmit">
          {{ isEditMode ? '保存修改' : '创建并提审' }}
        </el-button>
      </div>
    </template>
  </el-dialog>
</template>

<style scoped>
.dialog-alert {
  margin-bottom: 16px;
}

.two-cols {
  display: grid;
  grid-template-columns: 1fr 1fr;
  gap: 14px;
}

.three-cols {
  display: grid;
  grid-template-columns: 1fr 1fr 1fr;
  gap: 12px;
}

.dialog-footer {
  display: flex;
  justify-content: flex-end;
  gap: 10px;
}

@media (max-width: 640px) {
  .two-cols,
  .three-cols {
    grid-template-columns: 1fr;
    gap: 0;
  }
}
</style>
