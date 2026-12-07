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
