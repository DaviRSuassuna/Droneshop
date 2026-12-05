import { StatusRef } from './status.model';

export interface PagamentoBrickRequest {
  token?: string | null;
  paymentMethodId: string;
  issuerId?: string | null;
  installments?: number | null;
  payer: {
    email: string;
    identification?: { type: string; number: string } | null;
  };
}

export interface PagamentoBrickResponse {
  status: StatusRef;
  idPagamentoGateway: string;
  detalheStatus?: string;
  qrCode?: string;
  qrCodeBase64?: string;
  ticketUrl?: string;
  codigoBarras?: string;
}
