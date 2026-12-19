<script setup lang="ts">
import { computed, reactive, ref, watch } from 'vue';
import { venueApi } from '@/api/venue';
import AppButton from '@/components/ui/AppButton.vue';
import AppDrawer from '@/components/ui/AppDrawer.vue';
import AppInlineAlert from '@/components/ui/AppInlineAlert.vue';
import AppInput from '@/components/ui/AppInput.vue';
import AppSelect from '@/components/ui/AppSelect.vue';
import AppTextarea from '@/components/ui/AppTextarea.vue';
import { useAppToast } from '@/domain/portalTheme';
import { isApiRequestError } from '@/types/api';
import { SPORT_TYPE_OPTIONS, type SportType, type VenueSummary } from '@/types/venue';

const props = defineProps<{
  open: boolean;
  venue?: VenueSummary | null;
}>();

const emit = defineEmits<{
  (e: 'update:open', value: boolean): void;
  (e: 'success', venue: VenueSummary): void;
}>();

const toast = useAppToast();
const submitting = ref(false);
const formError = ref('');
const fieldErrors = reactive<Record<string, string>>({});

const TIMEZONE_OPTIONS = [
  { label: 'Asia/Shanghai（中国标准时间 UTC+8）', value: 'Asia/Shanghai' },
  { label: 'Asia/Hong_Kong（中国香港 UTC+8）', value: 'Asia/Hong_Kong' },
  { label: 'Asia/Taipei（中国台北 UTC+8）', value: 'Asia/Taipei' },
  { label: 'Asia/Tokyo（东京 UTC+9）', value: 'Asia/Tokyo' },
  { label: 'Asia/Singapore（新加坡 UTC+8）', value: 'Asia/Singapore' },
];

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
const drawerTitle = computed(() => (isEditMode.value ? '编辑场馆资料' : '新增场馆'));

function clearErrors(): void {
  formError.value = '';
  for (const key of Object.keys(fieldErrors)) {
    delete fieldErrors[key];
  }
}

function hydrateForm(): void {
  clearErrors();
  if (props.venue) {
    form.venueName = props.venue.venueName;
    form.sportTypes = [...props.venue.sportTypes];
    form.contactPhone = props.venue.contactPhone;
    form.province = props.venue.province;
    form.city = props.venue.city;
    form.district = props.venue.district ?? '';
    form.address = props.venue.address;
    form.zoneId = props.venue.zoneId || 'Asia/Shanghai';
    form.description = props.venue.description ?? '';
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
}

watch(
  () => [props.open, props.venue] as const,
  ([isOpen]) => {
    if (isOpen) {
      hydrateForm();
    }
  },
  { immediate: true },
);

function toggleSport(sport: SportType): void {
  if (form.sportTypes.includes(sport)) {
    form.sportTypes = form.sportTypes.filter((item) => item !== sport);
  } else {
    form.sportTypes = [...form.sportTypes, sport];
  }
  if (form.sportTypes.length > 0) {
    delete fieldErrors.sportTypes;
  }
}

function validate(): boolean {
  clearErrors();
  if (!form.venueName.trim()) {
    fieldErrors.venueName = '请输入场馆名称';
  } else if (form.venueName.trim().length > 160) {
    fieldErrors.venueName = '场馆名称长度不能超过 160 个字符';
  }

  if (form.sportTypes.length === 0) {
    fieldErrors.sportTypes = '请至少选择 1 个运动项目';
  }

  const phone = form.contactPhone.trim();
  if (!phone) {
    fieldErrors.contactPhone = '请输入场馆联系电话';
  } else if (!/^[0-9-]{7,20}$/.test(phone)) {
    fieldErrors.contactPhone = '联系电话需为 7–20 位数字或短横线';
  }

  if (!form.province.trim()) {
    fieldErrors.province = '请输入省份';
  }
  if (!form.city.trim()) {
    fieldErrors.city = '请输入城市';
  }
  if (!form.address.trim()) {
    fieldErrors.address = '请输入详细地址';
  } else if (form.address.trim().length > 320) {
    fieldErrors.address = '详细地址长度不能超过 320 个字符';
  }

  if (form.description.trim().length > 1000) {
    fieldErrors.description = '场馆简介不能超过 1000 个字符';
  }

  return Object.keys(fieldErrors).length === 0;
}

async function handleSubmit(): Promise<void> {
  if (submitting.value) return;
  submitting.value = true;
  if (!validate()) {
    submitting.value = false;
    formError.value = '请先修正下方标红字段后再保存';
    return;
  }

  const payload = {
    venueName: form.venueName.trim(),
    sportTypes: form.sportTypes,
    contactPhone: form.contactPhone.trim(),
    province: form.province.trim(),
    city: form.city.trim(),
    district: form.district.trim() || undefined,
    address: form.address.trim(),
    zoneId: form.zoneId.trim() || 'Asia/Shanghai',
    description: form.description.trim() || undefined,
  };

  try {
    const saved =
      isEditMode.value && props.venue
        ? await venueApi.updateVenue(props.venue.venueId, payload)
        : await venueApi.createVenue(payload);

    toast.success(isEditMode.value ? '场馆资料已保存' : '场馆已创建并提交平台审核');
    emit('success', saved);
    emit('update:open', false);
  } catch (error) {
    if (isApiRequestError(error)) {
      formError.value = error.message;
      if (error.details) {
        for (const item of error.details) {
          if (item.field && item.message) {
            fieldErrors[item.field] = item.message;
          }
        }
      }
    } else {
      formError.value = '保存场馆信息失败，请稍后重试';
    }
  } finally {
    submitting.value = false;
  }
}
</script>

<template>
  <AppDrawer
    :open="open"
    :title="drawerTitle"
    subtitle="新建场馆默认处于未上架待审核状态，通过审核后可开启营业"
    size="lg"
    :busy="submitting"
    @update:open="emit('update:open', $event)"
  >
    <form id="venue-form-v2" class="space-y-5" novalidate @submit.prevent="handleSubmit">
      <AppInlineAlert
        v-if="isEditMode && venue?.reviewStatus === 'APPROVED'"
        tone="info"
        compact
        description="修改场馆名称、地址或运动项目会触发重新审核（原营业状态不变）；仅修改简介、电话或时区无需重审。"
      />
      <AppInlineAlert
        v-else-if="isEditMode && venue?.reviewStatus === 'REJECTED'"
        tone="warning"
        compact
        description="当前场馆审核已被驳回，保存修改后将自动重新提交平台审核。"
      />
      <AppInlineAlert v-if="formError" tone="danger" compact :description="formError" />

      <!-- Group 1: Basic Info -->
      <fieldset class="space-y-4 border-0 p-0 m-0">
        <legend class="text-xs font-semibold text-ink-secondary pb-2 border-b border-border-subtle w-full">
          基础资料
        </legend>

        <AppInput
          id="vf-name"
          v-model="form.venueName"
          label="场馆名称"
          placeholder="例如：星动奥体羽毛球中心"
          :maxlength="160"
          :error="fieldErrors.venueName"
          required
          @update:model-value="delete fieldErrors.venueName"
        />

        <div>
          <span class="block text-xs font-medium text-ink mb-1.5">
            运动项目（可多选） <span class="text-status-danger-text">*</span>
          </span>
          <div class="flex flex-wrap gap-2">
            <button
              v-for="item in SPORT_TYPE_OPTIONS"
              :key="item.value"
              type="button"
              :aria-pressed="form.sportTypes.includes(item.value)"
              :class="[
                'h-8 rounded-control border px-3 text-xs font-medium transition-colors',
                form.sportTypes.includes(item.value)
                  ? 'border-brand bg-brand-soft text-brand'
                  : 'border-border-default bg-surface text-ink-secondary hover:bg-surface-hover',
              ]"
              @click="toggleSport(item.value)"
            >
              {{ item.label }}
            </button>
          </div>
          <p v-if="fieldErrors.sportTypes" class="mt-1 text-xs text-status-danger-text">
            {{ fieldErrors.sportTypes }}
          </p>
        </div>

        <AppInput
          id="vf-phone"
          v-model="form.contactPhone"
          label="场馆联系电话"
          placeholder="手机号或座机号，如 021-55667788"
          :maxlength="20"
          :error="fieldErrors.contactPhone"
          numeric
          required
          @update:model-value="delete fieldErrors.contactPhone"
        />
      </fieldset>

      <!-- Group 2: Location & Timezone -->
      <fieldset class="space-y-4 border-0 p-0 m-0">
        <legend class="text-xs font-semibold text-ink-secondary pb-2 border-b border-border-subtle w-full">
          地址与营业时区
        </legend>

        <div class="grid grid-cols-3 gap-3">
          <AppInput
            id="vf-province"
            v-model="form.province"
            label="省份"
            placeholder="如：上海市"
            :maxlength="64"
            :error="fieldErrors.province"
            required
            @update:model-value="delete fieldErrors.province"
          />
          <AppInput
            id="vf-city"
            v-model="form.city"
            label="城市"
            placeholder="如：上海市"
            :maxlength="64"
            :error="fieldErrors.city"
            required
            @update:model-value="delete fieldErrors.city"
          />
          <AppInput
            id="vf-district"
            v-model="form.district"
            label="区县（选填）"
            placeholder="如：浦东新区"
            :maxlength="64"
          />
        </div>

        <AppInput
          id="vf-address"
          v-model="form.address"
          label="详细地址"
          placeholder="街道、门牌号或场馆园区位置"
          :maxlength="320"
          :error="fieldErrors.address"
          required
          @update:model-value="delete fieldErrors.address"
        />

        <AppSelect
          id="vf-zone"
          :model-value="form.zoneId"
          label="营业时区（IANA）"
          :options="TIMEZONE_OPTIONS"
          @update:model-value="(val) => { form.zoneId = String(val || 'Asia/Shanghai'); }"
        />
      </fieldset>

      <!-- Group 3: Description -->
      <AppTextarea
        id="vf-desc"
        v-model="form.description"
        label="场馆简介（选填）"
        placeholder="介绍场馆层高、地胶材质、灯光条件、停车及淋浴等设施信息"
        :rows="4"
        :maxlength="1000"
      />
    </form>

    <template #footer>
      <AppButton variant="ghost" :disabled="submitting" @click="emit('update:open', false)">
        取消
      </AppButton>
      <AppButton type="submit" form="venue-form-v2" variant="primary" :loading="submitting">
        {{ isEditMode ? '保存修改' : '创建并提交审核' }}
      </AppButton>
    </template>
  </AppDrawer>
</template>
