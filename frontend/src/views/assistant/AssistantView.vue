<script setup lang="ts">
import { ref } from 'vue';
import { askAssistant, type AssistantAnswer } from '@/api/assistant';
import { isApiRequestError } from '@/types/api';

const question = ref('');
const submitted = ref('');
const result = ref<AssistantAnswer>();
const error = ref('');
const pending = ref(false);
const examples = ['最早可以提前几天订场？', '订单多久不付款会关闭？', '已经付款还能退款吗？'];

async function ask(text: string) {
  const value = text.trim();
  if (!value || pending.value) return;
  question.value = value;
  submitted.value = value;
  result.value = undefined;
  error.value = '';
  pending.value = true;
  try {
    result.value = await askAssistant(value);
  } catch (err) {
    error.value = isApiRequestError(err) ? err.message : '暂时无法回答，请稍后再试';
  } finally {
    pending.value = false;
  }
}
</script>

<template>
  <section class="assistant svp-card">
    <h1>预约助手</h1>
    <p>查询订场、付款和退款规则。实时余位请到 <router-link to="/venues">找场馆</router-link> 查看，个人交易进度请到 <router-link to="/orders">我的订单</router-link> 查看。</p>
    <div class="examples" aria-label="常见问题">
      <el-button v-for="item in examples" :key="item" round :disabled="pending" @click="ask(item)">
        {{ item }}
      </el-button>
    </div>
    <form @submit.prevent="ask(question)">
      <label for="assistant-question">你的问题</label>
      <el-input id="assistant-question" v-model="question" :rows="3" type="textarea"
        maxlength="500" show-word-limit placeholder="例如：取消预约后，什么时候释放时段？" />
      <el-button type="primary" native-type="submit" :loading="pending" :disabled="!question.trim() || pending">
        {{ pending ? '正在查询' : '提问' }}
      </el-button>
    </form>
    <p v-if="error" role="alert">{{ error }}</p>
    <article v-if="result" aria-live="polite">
      <h2>{{ submitted }}</h2>
      <p class="answer">{{ result.answer }}</p>
      <details v-for="(source, i) in result.sources" :key="source.title" :open="i === 0 && result.mode === 'references'">
        <summary>[{{ i + 1 }}] {{ source.title }}</summary>
        <p>{{ source.excerpt }}</p>
        <small>依据 · {{ source.reference }}</small>
      </details>
    </article>
  </section>
</template>

<style scoped>
.assistant { max-width: 780px; margin: 24px auto; padding: clamp(18px, 4vw, 40px); }
h1, h2, p { margin: 0 0 16px; }
h2 { font-size: 18px; overflow-wrap: anywhere; }
p, small { color: var(--svp-text-secondary); }
.examples { display: flex; flex-wrap: wrap; gap: 8px; margin: 20px 0; }
.examples .el-button { margin: 0; }
form { display: grid; justify-items: start; gap: 10px; }
article { margin-top: 24px; padding-top: 20px; border-top: 1px solid var(--svp-border); }
.answer { white-space: pre-wrap; overflow-wrap: anywhere; }
details { padding: 10px 0; }
details p { margin: 8px 0; }
summary { cursor: pointer; font-weight: 600; }
small { overflow-wrap: anywhere; }
[role="alert"] { color: var(--svp-danger); margin-top: 16px; }
</style>
