import { httpClient } from '@/api/http';

export interface AssistantAnswer {
  mode: 'generated' | 'references' | 'no_match';
  answer: string;
  sources: Array<{ title: string; reference: string; excerpt: string }>;
}

export function askAssistant(question: string): Promise<AssistantAnswer> {
  return httpClient.post<AssistantAnswer>('/api/assistant/ask', { question }, { timeout: 55_000 });
}
