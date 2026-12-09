import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { environment } from '../../../environments/environment';
import { PagamentoCheckoutRequest, PagamentoCheckoutResponse } from '../models/pagamento-checkout.model';
import { PagamentoPedido } from '../models/pedido.model';
import { ContaPedidoService } from './conta-pedido.service';

describe('ContaPedidoService', () => {
  const api = environment.apiUrl;
  let service: ContaPedidoService;
  let http: HttpTestingController;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    service = TestBed.inject(ContaPedidoService);
    http = TestBed.inject(HttpTestingController);
  });

  afterEach(() => http.verify());

  it('lista os pedidos com page e pageSize', () => {
    service.listar(1, 5).subscribe();
    const req = http.expectOne((r) => r.url === `${api}/conta/pedidos`);
    expect(req.request.method).toBe('GET');
    expect(req.request.params.get('page')).toBe('1');
    expect(req.request.params.get('pageSize')).toBe('5');
    req.flush({ items: [], page: 1, pageSize: 5, totalItems: 0, totalPages: 0 });
  });

  it('busca pedido, rastreio e notas do cliente', () => {
    service.buscar(9).subscribe();
    expect(http.expectOne(`${api}/conta/pedidos/9`).request.method).toBe('GET');
    service.rastreio(9).subscribe();
    expect(http.expectOne(`${api}/conta/pedidos/9/rastreio`).request.method).toBe('GET');
    service.notas(9).subscribe();
    expect(http.expectOne(`${api}/conta/pedidos/9/nota-fiscal`).request.method).toBe('GET');
  });

  it('envia o cartão e os dados do titular ao checkout', () => {
    const dto: PagamentoCheckoutRequest = {
      metodo: 'CARTAO_CREDITO',
      parcelas: 2,
      cartao: {
        titular: 'Cliente Teste',
        numero: '4111111111111111',
        mesValidade: '05',
        anoValidade: '2099',
        cvv: '123',
      },
      salvarCartao: true,
      titular: { cpf: '00000000000', cep: '00000000', numeroEndereco: '25', telefone: '11900000000' },
    };
    const resposta: PagamentoCheckoutResponse = {
      status: { id: 2, nome: 'APROVADO' },
      idPagamentoGateway: 'pay_teste',
      detalheStatus: 'CONFIRMED',
    };

    service.pagarCheckout(9, dto).subscribe((r) => expect(r).toEqual(resposta));
    const req = http.expectOne(`${api}/pedidos/9/pagamentos/checkout`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(dto);
    req.flush(resposta);
  });

  it('envia o Pix sem dados de cartão e devolve o QR Code', () => {
    const dto: PagamentoCheckoutRequest = { metodo: 'PIX' };
    const resposta: PagamentoCheckoutResponse = {
      status: { id: 1, nome: 'PENDENTE' },
      idPagamentoGateway: 'pay_teste',
      detalheStatus: 'PENDING',
      qrCode: 'pix-copia-e-cola',
      qrCodeBase64: 'cGl4',
      ticketUrl: 'https://pagamento.example/pix',
    };

    service.pagarCheckout(9, dto).subscribe((r) => expect(r).toEqual(resposta));
    const req = http.expectOne(`${api}/pedidos/9/pagamentos/checkout`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(dto);
    req.flush(resposta);
  });

  it('simula o Pix do pedido com POST sem corpo', () => {
    const resposta: PagamentoPedido = {
      id: 3,
      metodo: { id: 1, nome: 'PIX' },
      status: { id: 2, nome: 'APROVADO' },
      valor: 100,
      vigente: true,
      gatewayTransacaoId: 'pay_teste',
      dataCadastro: '2026-12-04T12:30:00',
    };

    service.simularPix(9).subscribe((r) => expect(r).toEqual(resposta));
    const req = http.expectOne(`${api}/pedidos/9/pagamentos/simular-pix`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toBeNull();
    req.flush(resposta);
  });

  it('sincroniza o pagamento com o identificador do gateway', () => {
    const resposta: PagamentoPedido = {
      id: 3,
      metodo: { id: 1, nome: 'PIX' },
      status: { id: 2, nome: 'APROVADO' },
      valor: 100,
      vigente: true,
      gatewayTransacaoId: 'pay_teste',
      dataCadastro: '2026-12-04T12:30:00',
    };

    service.sincronizarPagamento(9, 'pay_teste').subscribe((r) => expect(r).toEqual(resposta));
    const req = http.expectOne(`${api}/pedidos/9/pagamentos/sincronizar`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual({ idPagamentoGateway: 'pay_teste' });
    req.flush(resposta);
  });

  it('lista e solicita devoluções', () => {
    service.devolucoes().subscribe();
    expect(http.expectOne(`${api}/conta/devolucoes`).request.method).toBe('GET');
    const dto = {
      idPedido: 9,
      idResolucao: 1,
      motivo: 'Arrependimento',
      itens: [{ idItemPedido: 15, quantidade: 1 }],
    };
    service.solicitarDevolucao(dto).subscribe();
    const req = http.expectOne(`${api}/conta/devolucoes`);
    expect(req.request.method).toBe('POST');
    expect(req.request.body).toEqual(dto);
  });

  it('baixa o arquivo da nota pelo caminho devolvido', () => {
    service.arquivo('/notas-fiscais/3/danfe').subscribe();
    const req = http.expectOne(`${api}/notas-fiscais/3/danfe`);
    expect(req.request.method).toBe('GET');
    expect(req.request.responseType).toBe('blob');
  });
});
