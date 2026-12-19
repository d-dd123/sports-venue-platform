import { inject, provide, readonly, ref, type InjectionKey, type Ref } from 'vue';

export type PortalType = 'consumer' | 'merchant' | 'admin';

const PORTAL_KEY: InjectionKey<Ref<PortalType>> = Symbol('svp-portal-theme');

export function providePortalTheme(initial: PortalType): Ref<PortalType> {
  const portal = ref<PortalType>(initial);
  provide(PORTAL_KEY, portal);
  return portal;
}

export function usePortalTheme(): Ref<PortalType> {
  return inject(PORTAL_KEY, ref<PortalType>('consumer'));
}

export type ToastTone = 'success' | 'warning' | 'danger' | 'info';

export interface AppToastItem {
  id: number;
  tone: ToastTone;
  message: string;
}

let toastSeq = 0;
const toastList = ref<AppToastItem[]>([]);

function pushToast(tone: ToastTone, message: string, durationMs = 3200): void {
  const id = ++toastSeq;
  toastList.value = [...toastList.value.slice(-3), { id, tone, message }];
  if (durationMs > 0) {
    setTimeout(() => {
      dismissToast(id);
    }, durationMs);
  }
}

export function dismissToast(id: number): void {
  toastList.value = toastList.value.filter((item) => item.id !== id);
}

export function useAppToast() {
  return {
    toasts: readonly(toastList),
    dismiss: dismissToast,
    success: (message: string) => pushToast('success', message),
    warning: (message: string) => pushToast('warning', message, 4000),
    error: (message: string) => pushToast('danger', message, 4500),
    info: (message: string) => pushToast('info', message),
  };
}
