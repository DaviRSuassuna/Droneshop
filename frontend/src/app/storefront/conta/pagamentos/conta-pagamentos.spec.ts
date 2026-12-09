import { HttpErrorResponse } from '@angular/common/http';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { vi } from 'vitest';
import { AuthService } from '../../../core/services/auth.service';
import { ClienteService } from '../../../core/services/cliente.service';
import { ContaService } from '../../../core/services/conta.service';
import { EnderecoClienteService } from '../../../core/services/endereco-cliente.service';
import { ContaPagamentos } from './conta-pagamentos';

describe('ContaPagamentos', () => {
  const cartaoSalvo = { id: 1, ultimosDigitos: '1111', bandeira: 'Visa', validade: '12/99', padrao: true };
  const cartoes = vi.fn();
  const salvarCartao = vi.fn();
  let fixture: ComponentFixture<ContaPagamentos>;
  let pagina: HTMLElement;
  let dialogo: HTMLDialogElement;

  beforeEach(() => {
    vi.resetAllMocks();
    cartoes.mockReturnValue(of([]));
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { eu: () => of({ nome: 'Cliente Teste' }) } },
        { provide: ContaService, useValue: { cartoes, salvarCartao } },
        { provide: ClienteService, useValue: {
          perfil: () => of({ tipoPessoa: { id: 1 }, documento: '12345678909', telefone: '11900000000' }),
        } },
        { provide: EnderecoClienteService, useValue: {
          listar: () => of([
            { id: 3, apelido: 'Estúdio', logradouro: 'Rua de Teste', numero: '277', cep: '89223-005', cobranca: true },
            { id: 4, apelido: 'Entrega', logradouro: 'Outra Rua', numero: '42', cep: '89223-005', cobranca: false },
          ]),
        } },
      ],
    });
    fixture = TestBed.createComponent(ContaPagamentos);
    pagina = fixture.nativeElement;
    fixture.detectChanges();
    dialogo = pagina.querySelector('dialog')!;
    dialogo.showModal = vi.fn();
    dialogo.close = vi.fn();
    pagina.querySelector<HTMLButtonElement>('.acoes-topo button')!.click();
    fixture.detectChanges();
  });

  function preencherFormulario(): void {
    const campos = { cn: '4111 1111 1111 1111', cv: '12/99', cc: '123', cnm: ' Cliente Teste ' };
    for (const [id, valor] of Object.entries(campos)) {
      const campo = pagina.querySelector<HTMLInputElement>(`#${id}`)!;
      campo.value = valor;
      campo.dispatchEvent(new Event('input'));
    }
    const endereco = pagina.querySelector<HTMLSelectElement>('#cend')!;
    expect(endereco.options).toHaveLength(2);
    expect(endereco.options[1].textContent).toContain('Estúdio');
    endereco.selectedIndex = 1;
    endereco.dispatchEvent(new Event('change'));
  }

  function enviar(): void {
    pagina.querySelector('form')!.dispatchEvent(new Event('submit'));
    fixture.detectChanges();
  }

  it('envia os dados do cartão e do titular com o endereço de cobrança e atualiza a lista', () => {
    salvarCartao.mockReturnValue(of(cartaoSalvo));
    cartoes.mockReturnValue(of([cartaoSalvo]));
    preencherFormulario();
    enviar();

    expect(salvarCartao).toHaveBeenCalledExactlyOnceWith({
      cartao: {
        titular: 'Cliente Teste', numero: '4111111111111111', mesValidade: '12', anoValidade: '2099', cvv: '123',
      },
      titular: { cpf: '12345678909', cep: '89223005', numeroEndereco: '277', telefone: '11900000000' },
    });
    expect(dialogo.close).toHaveBeenCalledOnce();
    expect(cartoes).toHaveBeenCalledTimes(2);
    expect(pagina.textContent).toContain('•••• •••• •••• 1111');
  });

  it('exibe a recusa no formulário e mantém o diálogo aberto', () => {
    salvarCartao.mockReturnValue(throwError(() => new HttpErrorResponse({
      status: 400,
      error: { errors: [{ field: 'cartao', message: 'Cartão recusado (back)' }] },
    })));
    preencherFormulario();
    enviar();

    expect(pagina.querySelector('[role="alert"]')?.textContent).toContain('Cartão recusado (back)');
    expect(dialogo.close).not.toHaveBeenCalled();
    expect(cartoes).toHaveBeenCalledTimes(1);
  });
});
