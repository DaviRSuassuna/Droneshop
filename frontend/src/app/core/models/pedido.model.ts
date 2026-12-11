import { StatusRef } from './status.model';

/** Ids de StatusPedido (D31, ordem do diagrama). */
export const STATUS_PEDIDO = {
  PENDENTE: 1,
  PAGO: 2,
  SEPARACAO: 3,
  ENVIADO: 4,
  ENTREGUE: 5,
  EM_DEVOLUCAO: 6,
  DEVOLVIDO: 7,
  CANCELADO: 8,
} as const;

/** Rótulo e cor do ponto de cada status, como no protótipo. */
export const EXIBICAO_STATUS_PEDIDO: Record<number, { rotulo: string; cor: string }> = {
  [STATUS_PEDIDO.PENDENTE]: { rotulo: 'Aguardando pagamento', cor: 'var(--amber)' },
  [STATUS_PEDIDO.PAGO]: { rotulo: 'Pago', cor: 'var(--ok)' },
  [STATUS_PEDIDO.SEPARACAO]: { rotulo: 'Em separação', cor: 'var(--info)' },
  [STATUS_PEDIDO.ENVIADO]: { rotulo: 'Enviado', cor: 'var(--info)' },
  [STATUS_PEDIDO.ENTREGUE]: { rotulo: 'Entregue', cor: 'var(--ok)' },
  [STATUS_PEDIDO.EM_DEVOLUCAO]: { rotulo: 'Em devolução', cor: 'var(--warn)' },
  [STATUS_PEDIDO.DEVOLVIDO]: { rotulo: 'Devolvido', cor: 'var(--mute)' },
  [STATUS_PEDIDO.CANCELADO]: { rotulo: 'Cancelado', cor: 'var(--warn)' },
};

/** Transições permitidas (#17), as mesmas de StatusPedido.podeIrPara no backend. */
export const TRANSICOES_STATUS_PEDIDO: Record<number, readonly number[]> = {
  [STATUS_PEDIDO.PENDENTE]: [STATUS_PEDIDO.PAGO, STATUS_PEDIDO.CANCELADO],
  [STATUS_PEDIDO.PAGO]: [STATUS_PEDIDO.SEPARACAO, STATUS_PEDIDO.CANCELADO],
  [STATUS_PEDIDO.SEPARACAO]: [STATUS_PEDIDO.ENVIADO, STATUS_PEDIDO.CANCELADO],
  [STATUS_PEDIDO.ENVIADO]: [STATUS_PEDIDO.ENTREGUE],
  [STATUS_PEDIDO.ENTREGUE]: [STATUS_PEDIDO.EM_DEVOLUCAO],
  [STATUS_PEDIDO.EM_DEVOLUCAO]: [STATUS_PEDIDO.DEVOLVIDO, STATUS_PEDIDO.ENTREGUE],
};

export function podeMudarStatus(atual: number, novo: number): boolean {
  return TRANSICOES_STATUS_PEDIDO[atual]?.includes(novo) ?? false;
}

/** Ids de OrigemRegistro (D11). */
export const ORIGEM_REGISTRO = { MANUAL: 1, SISTEMA: 2, INTEGRACAO: 3 } as const;

export interface ClientePedido {
  id: number;
  nome: string;
}

/** Item de GET /pedidos. quantidadeItens = linhas do pedido. */
export interface PedidoListagem {
  id: number;
  numero: string;
  status: StatusRef;
  cliente: ClientePedido;
  valorTotal: number;
  quantidadeItens: number;
  dataCadastro: string;
  /** Método do pagamento vigente (#89); null sem pagamento. */
  metodoPagamento: StatusRef | null;
  documentoPagador?: string | null;
  /** Nome e foto de cada item, para as miniaturas de "Meus pedidos". */
  itens?: { idProduto: number; nome: string; imagemPrincipal: string | null; quantidade: number }[];
}

/** GET /pedidos/indicadores (#89): números de agora. */
export interface IndicadoresPedidos {
  aSeparar: number;
  aguardandoPagamento: { quantidade: number; valorEmAberto: number };
  emTransito: { quantidade: number; prazoMedioDias: number | null };
  devolucoesAbertas: number;
}

export interface UnidadeDoItemPedido {
  id: number;
  numeroSerie: string;
}

export interface ItemPedido {
  id: number;
  /** imagemPrincipal é a imagem atual do produto, não congelada (#87). */
  produto: { id: number; sku: string; nome: string; imagemPrincipal?: string | null };
  quantidade: number;
  precoUnitarioCongelado: number;
  subtotal: number;
  exigeNumeroSerie?: boolean;
  unidades?: UnidadeDoItemPedido[];
}

/** Endereço congelado no pedido (D12). */
export interface EnderecoPedido {
  destinatario: string;
  logradouro: string;
  numero: string;
  complemento: string | null;
  bairro: string;
  cidade: string;
  uf: string;
  cep: string;
}

/** Entrega com custo e prazo congelados (#30, RN07). */
export interface EntregaPedido {
  modalidade: StatusRef;
  origemCalculo: StatusRef;
  transportadora: string | null;
  codigoServicoTransportadora: string | null;
  custoCongelado: number;
  prazoCongeladoDias: number;
  codigoRastreio: string | null;
  urlEtiquetaFrete: string | null;
}

/** Desconto do pedido por origem, cupom ou promoção (#29, RN13). */
export interface DescontoPedido {
  origem: StatusRef;
  descricao: string;
  valor: number;
}

/** Pagamento dentro do pedido (#27); só um é vigente. */
export interface PagamentoPedido {
  id: number;
  metodo: StatusRef;
  status: StatusRef;
  valor: number;
  vigente: boolean;
  gatewayTransacaoId: string | null;
  dataCadastro: string;
}

export interface SincronizarPagamentoRequest {
  idPagamentoGateway: string;
}

/** GET /pedidos/{id} e GET /conta/pedidos/{id}. valorTotal = valorProdutos + valorFrete - valorDesconto (RN16). */
export interface Pedido {
  id: number;
  numero: string;
  status: StatusRef;
  cliente: ClientePedido;
  valorProdutos: number;
  valorTotal: number;
  valorFrete: number;
  valorDesconto: number;
  itens: ItemPedido[];
  enderecoEntrega: EnderecoPedido | null;
  descontos: DescontoPedido[];
  metodoPagamento: StatusRef | null;
  documentoPagador?: string | null;
  /** Parcelas sem juros no cartão; 1 nos outros métodos. */
  parcelas?: number | null;
  pagamentos: PagamentoPedido[];
  entrega: EntregaPedido | null;
  dataCadastro?: string;
}

/** GET /conta/pedidos/{id}/rastreio (#31). */
export interface Rastreio {
  codigoRastreio: string | null;
  transportadora: string | null;
  eventos: { id: number; descricao: string; localizacao: string | null; dataHora: string }[];
}

export const TIPO_ORIGEM_NOTA = { VENDA: 1, DEVOLUCAO: 2 } as const;

export const SITUACAO_NOTA_FISCAL = { PROCESSANDO: 1, AUTORIZADA: 2, REJEITADA: 3 } as const;

/** NF-e simulada (#35) ou emitida pelo PlugNotas. */
export interface NotaFiscal {
  id: number;
  tipoOrigem: StatusRef;
  situacao: StatusRef;
  numero: string | null;
  serie: string | null;
  chaveAcesso: string | null;
  xmlUrl: string;
  danfeUrl: string;
  dataEmissao: string | null;
}

/** Item de GET /pedidos/{id}/historico, em ordem cronológica. autor só quando a origem é MANUAL. */
export interface HistoricoStatusPedido {
  statusAnterior: StatusRef | null;
  statusNovo: StatusRef;
  origem: StatusRef;
  autor: { id: number; nome: string } | null;
  observacao: string | null;
  dataCadastro: string;
}

export interface ResumoStatusPedido {
  status: StatusRef;
  quantidade: number;
}

/** Filtros de GET /pedidos; datas AAAA-MM-DD, inclusivas. */
export interface FiltroPedidos {
  idStatus?: number | null;
  dataInicio?: string | null;
  dataFim?: string | null;
  busca?: string | null;
  /** Método do pagamento vigente (#89). */
  idMetodoPagamento?: number | null;
}
