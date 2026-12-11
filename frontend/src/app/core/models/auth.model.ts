export type Papel = 'CLIENTE' | 'ADMINISTRATIVO' | 'ADMIN';

export const PAPEIS_PAINEL = ['ADMINISTRATIVO'] as const satisfies readonly Papel[];

export interface UsuarioAutenticado {
  id: number;
  nome: string;
  email: string;
  papeis: Papel[];
}

export interface LoginResponse {
  accessToken: string;
  expiraEm: number;
  papeis: Papel[];
}
