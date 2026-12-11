import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { EMPTY, of, throwError } from 'rxjs';
import { PedidoService } from '../../../core/services/pedido.service';
import { ImpressaoService } from '../../../core/services/impressao.service';
import { PedidosListagem } from './pedidos-listagem';



describe('PedidosListagem', () => {
  const etiquetas = vi.fn<PedidoService['etiquetas']>();
  const imprimirPdf = vi.fn<ImpressaoService['imprimirPdf']>();

  beforeEach(() => {
    etiquetas.mockReset();
    imprimirPdf.mockReset();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: ImpressaoService, useValue: { imprimirPdf } },
        {
          provide: PedidoService,
          useValue: { etiquetas, listar: () => EMPTY, indicadores: () => EMPTY, resumoStatus: () => EMPTY },
        },
      ],
    });
  });

  afterEach(() => vi.unstubAllGlobals());

  function montar() {
    const fixture = TestBed.createComponent(PedidosListagem);
    fixture.componentInstance.selecionados.set(new Set([7, 3]));
    fixture.detectChanges();
    const tela: HTMLElement = fixture.nativeElement;
    const botao = tela.querySelector<HTMLButtonElement>('button[aria-label^="Imprimir etiquetas"]')!;
    return { fixture, tela, botao };
  }

  it('manda o PDF das etiquetas selecionadas para a impressão', () => {
    const blob = new Blob(['%PDF'], { type: 'application/pdf' });
    etiquetas.mockReturnValue(of(blob));
    const { botao } = montar();

    botao.click();
    expect(etiquetas).toHaveBeenCalledExactlyOnceWith([7, 3]);
    expect(imprimirPdf).toHaveBeenCalledExactlyOnceWith('etiquetas.pdf', blob);
  });

  it('mantém a mensagem da API ao falhar a geração em lote', async () => {
    const detail = 'Pedidos sem endereço de entrega para a etiqueta: AER-000007.';
    etiquetas.mockReturnValue(throwError(() => new HttpErrorResponse({ status: 409, error: { detail } })));
    const { botao, fixture, tela } = montar();
    botao.click();
    await fixture.whenStable();
    fixture.detectChanges();

    expect(tela.querySelector('[role="alert"]')?.textContent).toContain(detail);
  });
});
