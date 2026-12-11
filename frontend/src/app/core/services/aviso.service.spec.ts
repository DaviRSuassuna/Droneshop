import { HttpErrorResponse } from '@angular/common/http';
import { AvisoService } from './aviso.service';

describe('AvisoService', () => {
  beforeEach(() => {
    vi.useFakeTimers();
  });

  afterEach(() => {
    vi.useRealTimers();
  });

  it('exibe o erro por cinco segundos e substitui o temporizador do aviso anterior', () => {
    const aviso = new AvisoService();
    aviso.mostrar('Adicionado à sacola');
    vi.advanceTimersByTime(1000);

    aviso.mostrar('Não foi possível atualizar o carrinho.', 'erro');

    expect(aviso.tipo()).toBe('erro');
    expect(aviso.mensagem()).toBe('Não foi possível atualizar o carrinho.');
    vi.advanceTimersByTime(4999);
    expect(aviso.visivel()).toBe(true);
    vi.advanceTimersByTime(1);
    expect(aviso.visivel()).toBe(false);
  });

  it('aceita a duração personalizada dos avisos informativos', () => {
    const aviso = new AvisoService();
    aviso.mostrar('Adicionado à sacola', 300);

    expect(aviso.tipo()).toBe('info');
    vi.advanceTimersByTime(299);
    expect(aviso.visivel()).toBe(true);
    vi.advanceTimersByTime(1);
    expect(aviso.visivel()).toBe(false);
  });

  it('envia o erro de campo para o formulário e avisa quando a conexão falha', () => {
    const aviso = new AvisoService();
    const mostrarCampo = vi.fn();
    aviso.mostrarErro(new HttpErrorResponse({
      status: 400,
      error: { errors: [{ field: 'cartao', message: 'Cartão recusado.' }] },
    }), 'Falha no pagamento.', mostrarCampo);

    expect(mostrarCampo).toHaveBeenCalledExactlyOnceWith('Cartão recusado.', 'cartao');
    expect(aviso.visivel()).toBe(false);

    aviso.mostrarErro(new HttpErrorResponse({ status: 0 }), 'Falha no pagamento.', mostrarCampo);

    expect(aviso.tipo()).toBe('erro');
    expect(aviso.mensagem()).toBe('Sem conexão com o servidor. Tente de novo em instantes.');
    expect(aviso.visivel()).toBe(true);
    expect(mostrarCampo).toHaveBeenCalledTimes(1);
  });
});
