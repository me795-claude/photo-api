export type Role = 'ADMIN' | 'VIEWER';

export const ROLE_TITLES: Record<Role, string> = {
  ADMIN: 'Администратор',
  VIEWER: 'Наблюдатель',
};

export interface CurrentUser {
  id: number;
  login: string;
  fullName: string;
  role: Role;
  mustChangePassword: boolean;
}

export interface User {
  id: number;
  login: string;
  fullName: string;
  role: Role;
  active: boolean;
  mustChangePassword: boolean;
  lockedUntil: string | null;
  createdAt: string;
  lastLoginAt: string | null;
}

export interface UserWithPassword {
  user: User;
  temporaryPassword: string;
}

/** Ошибка API в формате RFC 9457 (application/problem+json). */
export interface Problem {
  status: number;
  code: string;
  detail: string;
  fields?: Record<string, string>;
}

export type Verdict = 'successed' | 'failed';

/** Пункт результата проверки фото (формат ответа прототипа). */
export interface CheckItem {
  test_type: string;
  result: Verdict;
  comment: string;
}

/** Технические сведения о проверке (только для тестовой страницы и ?meta=true). */
export interface CheckMeta {
  model?: string;
  duration_ms?: number;
  llm_latency_ms?: number;
  attempts?: number;
  response_format?: string;
  llm_checks?: CheckItem[];
  local_checks?: CheckItem[];
  local_metrics?: Record<string, number>;
  gateway?: Record<string, string>;
}

export interface CheckResponse {
  requestId: string;
  overall: Verdict;
  checks: CheckItem[];
  meta?: CheckMeta;
}

export interface TestTypeInfo {
  test_type: string;
  title: string;
  description: string;
}
