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

/** Подключённая система (раздел «Системы»). */
export interface ClientSystem {
  id: number;
  code: string;
  name: string;
  description: string;
  contact: string;
  active: boolean;
  rateLimitPerMin: number;
  secretPrefix: string | null;
  secretRotatedAt: string | null;
  createdAt: string;
  updatedAt: string;
  requests30d: number;
  lastRequestAt: string | null;
}

export interface ClientSystemWithSecret {
  system: ClientSystem;
  secret: string;
}

export interface SystemOption {
  id: number;
  code: string;
  name: string;
  active: boolean;
}

export type CheckStatus = 'SUCCESS' | 'ERROR';
export type CheckSource = 'API' | 'WEB_TEST';

export interface HistoryItem {
  id: string;
  createdAt: string;
  systemId: number | null;
  systemCode: string | null;
  systemName: string | null;
  source: CheckSource;
  status: CheckStatus;
  overall: Verdict | null;
  durationMs: number | null;
  fileName: string | null;
  fileSize: number | null;
  errorMessage: string | null;
  failedTypes: string[];
  hasPhoto: boolean;
}

export interface HistoryPage {
  items: HistoryItem[];
  total: number;
  page: number;
  size: number;
}

export interface HistoryStats {
  total: number;
  successed: number;
  failed: number;
  errors: number;
  avgDurationMs: number | null;
}

export interface HistoryDetail {
  id: string;
  createdAt: string;
  finishedAt: string | null;
  durationMs: number | null;
  systemId: number | null;
  systemCode: string | null;
  systemName: string | null;
  source: CheckSource;
  status: CheckStatus;
  overall: Verdict | null;
  checks: CheckItem[];
  llmChecks: unknown;
  localChecks: unknown;
  errorMessage: string | null;
  photoAvailable: boolean;
  photoExpired: boolean;
  photoSha256: string | null;
  fileName: string | null;
  fileSize: number | null;
  contentType: string | null;
  llmModel: string | null;
  llmRequestId: string | null;
  clientIp: string | null;
}
