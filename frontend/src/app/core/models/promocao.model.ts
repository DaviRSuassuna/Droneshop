import { PageResponse } from './page.model';

/** Escopos disponibilizados por GET /escopos-promocao. */
export const ESCOPO_PROMOCAO = {
  PRODUTO: 1,
  CARRINHO: 2,
  FRETE: 3,
} as const;

export interface EscopoPromocaoRef {
  id: number;
  nome: 'PRODUTO' | 'CARRINHO' | 'FRETE' | string;
}

/** Produto associado a uma promoção na resposta de /promocoes (D40). */
export interface ProdutoPromocao {
  id: number;
  sku: string | null;
  nome: string | null;
  /** URL da imagem principal (#87) ou null sem imagem. */
  imagemPrincipal?: string | null;
}

/** Resposta de GET /promocoes e GET /promocoes/{id}. */
export interface Promocao {
  id: number;
  nome: string;
  escopo: EscopoPromocaoRef;
  dataInicio: string;
  dataFim: string;
  percentualDesconto: number | null;
  valorDesconto: number | null;
  valorMinimoCarrinho: number | null;
  ativa: boolean;
  encerrarSemEstoque: boolean;
  exibirEmOfertas: boolean;
  seloOferta: boolean;
  destaqueHome: boolean;
  situacao: 'VIGENTE' | 'AGENDADA' | 'ENCERRADA' | 'INATIVA' | string;
  produtos: ProdutoPromocao[];
}

/** Corpo de POST /promocoes e PUT /promocoes/{id}. */
export interface PromocaoDTO {
  nome: string;
  idEscopo: number;
  dataInicio: string;
  dataFim: string;
  percentualDesconto: number | null;
  valorDesconto: number | null;
  valorMinimoCarrinho: number | null;
  ativa: boolean;
  encerrarSemEstoque?: boolean;
  exibirEmOfertas?: boolean;
  seloOferta?: boolean;
  destaqueHome?: boolean;
  idsProdutos: number[];
}
