import { createApp } from 'vue';
import { createPinia } from 'pinia';
import ElementPlus, { ElMessage } from 'element-plus';
import 'element-plus/dist/index.css';
import '@/styles/tokens.css';
import '@/styles/global.css';
import App from '@/App.vue';
import router from '@/router';
import { registerAuthHandlers } from '@/api/http';
import { useAuthStore } from '@/stores/auth';

const app = createApp(App);
const pinia = createPinia();

app.use(pinia);
app.use(router);
app.use(ElementPlus);

const authStore = useAuthStore(pinia);

// 统一注册 HTTP 认证生命周期回调，避免 http.ts 与 Pinia/Router 之间产生循环依赖
registerAuthHandlers({
  onTokensRefreshed: (updatedTokens) => {
    authStore.syncTokensFromStorage(updatedTokens);
  },
  onSessionInvalidated: (reason) => {
    authStore.handleSessionInvalidated();
    const currentRoute = router.currentRoute.value;
    if (currentRoute.meta.requiresAuth) {
      ElMessage.warning(reason || '登录状态已失效，请重新登录');
      void router.replace({
        name: 'login',
        query:
          currentRoute.fullPath && currentRoute.fullPath !== '/dashboard'
            ? { redirect: currentRoute.fullPath }
            : undefined,
      });
    }
  },
});

app.mount('#app');
