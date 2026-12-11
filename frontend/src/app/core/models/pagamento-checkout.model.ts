import { StatusRef } from './status.model';

export interface CartaoCheckout {
  titular: string;
  numero: string;
  mesValidade: string;
  anoValidade: string;
  cvv: string;
}

export interface TitularCheckout {
  cpf: string;
  cep: string;
  numeroEndereco: string;
  telefone: string;
}

export type PagamentoCheckoutRequest =
  | { metodo: 'PIX'; documentoPagador?: string }
  | {
      metodo: 'CARTAO_CREDITO';
      parcelas: number;
      cartao: CartaoCheckout;
      salvarCartao: boolean;
      titular: TitularCheckout;
    }
  | { metodo: 'CARTAO_CREDITO'; parcelas: number; idCartaoSalvo: number };

export interface PagamentoCheckoutResponse {
  status: StatusRef;
  idPagamentoGateway?: string;
  detalheStatus?: string;
  qrCode?: string;
  qrCodeBase64?: string;
  ticketUrl?: string;
}
