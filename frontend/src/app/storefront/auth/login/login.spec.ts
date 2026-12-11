import { HttpErrorResponse } from '@angular/common/http';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of, throwError } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';
import { AvisoService } from '../../../core/services/aviso.service';
import { ContaService } from '../../../core/services/conta.service';
import { Login } from './login';

describe('Login', () => {
  const cadastro = vi.fn();
  const mostrar = vi.fn();

  beforeEach(() => {
    cadastro.mockReset();
    mostrar.mockReset();
    TestBed.configureTestingModule({
      imports: [Login],
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { cadastro } },
        { provide: ContaService, useValue: {} },
      ],
    });
    vi.spyOn(TestBed.inject(AvisoService), 'mostrar').mockImplementation(mostrar);
  });

  function cadastrar(resposta?: HttpErrorResponse): Login {
    cadastro.mockReturnValue(resposta ? throwError(() => resposta) : of({ id: 1, documento: null }));
    const login = TestBed.createComponent(Login).componentInstance;
    login.aba.set('criar');
    login.novo = {
      nome: 'Cliente Teste',
      email: 'cliente@example.test',
      senha: 'senha123',
      confirmar: 'senha123',
    };
    login.criarConta();
    return login;
  }

  it('mostra o erro geral do cadastro como aviso', () => {
    cadastrar(new HttpErrorResponse({ status: 500, error: { detail: 'Falha ao criar conta.' } }));

    expect(mostrar).toHaveBeenCalledExactlyOnceWith('Falha ao criar conta.', 'erro');
  });

  it('envia o cadastro sem documento e tipo de pessoa', () => {
    const login = cadastrar();

    expect(cadastro).toHaveBeenCalledExactlyOnceWith({
      nome: 'Cliente Teste',
      email: 'cliente@example.test',
      senha: 'senha123',
      telefone: '',
      consentimentos: [],
    });
    expect(login.aba()).toBe('entrar');
  });

  it('mantém o erro de e-mail no campo do cadastro', () => {
    const login = cadastrar(new HttpErrorResponse({
      status: 400,
      error: { errors: [{ field: 'email', message: 'E-mail já cadastrado.' }] },
    }));

    expect(login.erroCampo('email')).toBe('E-mail já cadastrado.');
    expect(mostrar).not.toHaveBeenCalled();
  });
});
