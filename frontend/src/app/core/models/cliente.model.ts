import { StatusRef } from './status.model';
import { Municipio } from './endereco.model';

/** Ids do enum TipoPessoa (GET /tipos-pessoa). */
export const TIPO_PESSOA = { PF: 1, PJ: 2 } as const;

/** Documento e telefone podem ir com máscara. */
export interface ContaDTO {
  nome: string;
  email: string;
  senha: string;
  idTipoPessoa?: number;
  documento?: string;
  telefone: string;
  /** Termos e política na versão vigente de GET /loja/termos (#46). */
  consentimentos?: { tipo: string; versao: string }[];
}

/** id é o do usuário, o mesmo de /auth/eu. */
export interface Cliente {
  id: number;
  nome: string;
  email: string;
  tipoPessoa: StatusRef;
  documento: string | null;
  telefone: string | null;
}

/** GET /conta/perfil. */
export interface PerfilCliente {
  nome: string;
  email: string;
  tipoPessoa: StatusRef;
  documento: string | null;
  telefone: string | null;
  /** AAAA-MM-DD. */
  dataNascimento?: string | null;
  /** PROFISSIONAL, RECREATIVO ou CORPORATIVO (GET /perfis-piloto). */
  perfilPiloto?: StatusRef | null;
  /** Última troca de senha pela conta; nula se nunca trocou. */
  senhaAlteradaEm?: string | null;
}

/** Ids de PerfilPiloto. */
export const PERFIL_PILOTO = { PROFISSIONAL: 1, RECREATIVO: 2, CORPORATIVO: 3 } as const;

/** PUT /conta/perfil: documento e tipo de pessoa não mudam. */
export interface PerfilDTO {
  nome: string;
  telefone: string;
  dataNascimento?: string | null;
  idPerfilPiloto?: number | null;
}

/** PUT /conta/senha. */
export interface SenhaDTO {
  senhaAtual: string;
  senhaNova: string;
}

/** GET /conta/enderecos. */
export interface EnderecoCliente {
  id: number;
  apelido: string | null;
  cep: string;
  logradouro: string;
  numero: string;
  complemento: string | null;
  bairro: string;
  municipio: Municipio;
  principal: boolean;
  /** Quem recebe e telefone para a entrega; sem eles vale o do perfil. */
  destinatario?: string | null;
  telefone?: string | null;
  cobranca?: boolean;
}

/** POST e PUT /conta/enderecos. */
export interface EnderecoClienteDTO {
  apelido: string;
  cep: string;
  logradouro: string;
  numero: string;
  complemento: string;
  bairro: string;
  idMunicipio: number | null;
  principal: boolean;
  destinatario?: string | null;
  telefone?: string | null;
  cobranca?: boolean;
}
