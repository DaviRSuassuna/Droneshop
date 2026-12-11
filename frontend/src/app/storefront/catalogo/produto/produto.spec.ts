import { HttpErrorResponse } from '@angular/common/http';
import { Component } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { Router, provideRouter } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { Subject, of, throwError } from 'rxjs';
import { ItemListaDesejos } from '../../../core/models/compra.model';
import { ProdutoLojaDetalhe } from '../../../core/models/loja.model';
import { AvisoService } from '../../../core/services/aviso.service';
import { AnexoService } from '../../../core/services/anexo.service';
import { AuthService } from '../../../core/services/auth.service';
import { AvaliacaoService } from '../../../core/services/avaliacao.service';
import { CarrinhoService } from '../../../core/services/carrinho.service';
import { ListaDesejosService } from '../../../core/services/lista-desejos.service';
import { LojaService } from '../../../core/services/loja.service';
import { PerguntaService } from '../../../core/services/pergunta.service';
import { Produto } from './produto';

@Component({ template: '' })
class EntrarTeste {}

const ACESSORIO: ProdutoLojaDetalhe = {
  id: 31,
  nome: 'Bateria extra',
  slug: 'bateria-extra',
  tipo: { id: 2, nome: 'ACESSORIO' },
  descricao: null,
  marca: null,
  subcategoria: null,
  garantiaMeses: 12,
  sku: 'BATERIA',
  preco: 120,
  disponivel: 5,
  grupo: null,
  midias: [],
};

describe('Produto: favoritos', () => {
  const rota = '/produto/bateria-extra';
  const autenticado = vi.fn(() => true);
  const listar = vi.fn(() => of<ItemListaDesejos[]>([]));
  const adicionar = vi.fn(() => of<void>(undefined));
  const remover = vi.fn(() => of<void>(undefined));

  function botaoFavorito(tela: RouterTestingHarness): HTMLButtonElement {
    return tela.routeNativeElement!.querySelector<HTMLButtonElement>('button.btn.sq')!;
  }

  beforeEach(() => {
    autenticado.mockReset().mockReturnValue(true);
    listar.mockReset().mockReturnValue(of([]));
    adicionar.mockReset().mockReturnValue(of(undefined));
    remover.mockReset().mockReturnValue(of(undefined));

    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'produto/:slug', component: Produto },
          { path: 'entrar', component: EntrarTeste },
        ]),
        { provide: AuthService, useValue: { autenticado, temPapel: autenticado } },
        { provide: ListaDesejosService, useValue: { listar, adicionar, remover } },
        {
          provide: LojaService,
          useValue: { buscarProduto: () => of(ACESSORIO), listarCompativeis: () => of([]) },
        },
        { provide: CarrinhoService, useValue: {} },
        { provide: AnexoService, useValue: {} },
        {
          provide: AvaliacaoService,
          useValue: { doProduto: () => of({ media: null, quantidade: 0, itens: [] }) },
        },
        { provide: PerguntaService, useValue: { aprovadas: () => of([]) } },
      ],
    });
  });

  it('salva o produto e atualiza o coração após a resposta', async () => {
    const resposta = new Subject<void>();
    adicionar.mockReturnValue(resposta);
    const tela = await RouterTestingHarness.create(rota);
    const botao = botaoFavorito(tela);
    expect(botao.getAttribute('aria-label')).toBe('Salvar nos favoritos');
    expect(botao.getAttribute('aria-pressed')).toBe('false');

    botao.click();
    tela.detectChanges();
    expect(adicionar).toHaveBeenCalledWith(ACESSORIO.id);
    expect(botao.disabled).toBe(true);
    expect(botao.getAttribute('aria-pressed')).toBe('false');

    resposta.next();
    resposta.complete();
    tela.detectChanges();
    expect(botao.disabled).toBe(false);
    expect(botao.getAttribute('aria-pressed')).toBe('true');
    expect(botao.getAttribute('aria-label')).toBe('Remover dos favoritos');
  });

  it('remove o produto identificado na lista inicial', async () => {
    listar.mockReturnValue(of([
      {
        produto: {
          id: ACESSORIO.id,
          nome: ACESSORIO.nome,
          slug: ACESSORIO.slug,
          sku: 'BATERIA',
          preco: 120,
          disponivel: true,
        },
        adicionadoEm: '2026-01-01T00:00:00',
        precoAoAdicionar: 120,
        quedaDePreco: false,
      },
    ]));
    const tela = await RouterTestingHarness.create(rota);
    const botao = botaoFavorito(tela);
    expect(listar).toHaveBeenCalledOnce();
    expect(botao.getAttribute('aria-pressed')).toBe('true');
    expect(botao.getAttribute('aria-label')).toBe('Remover dos favoritos');

    botao.click();
    tela.detectChanges();
    expect(remover).toHaveBeenCalledWith(ACESSORIO.id);
    expect(botao.getAttribute('aria-pressed')).toBe('false');
    expect(botao.getAttribute('aria-label')).toBe('Salvar nos favoritos');
  });

  it('leva o visitante para entrar com a URL do produto em volta', async () => {
    autenticado.mockReturnValue(false);
    const urlProduto = `${rota}?origem=vitrine`;
    const tela = await RouterTestingHarness.create(urlProduto);

    botaoFavorito(tela).click();
    await tela.fixture.whenStable();
    const router = TestBed.inject(Router);
    expect(router.url).toMatch(/^\/entrar\?/);
    expect(router.parseUrl(router.url).queryParamMap.get('volta')).toBe(urlProduto);
    expect(listar).not.toHaveBeenCalled();
    expect(adicionar).not.toHaveBeenCalled();
    expect(remover).not.toHaveBeenCalled();
  });

  it('mantém o coração desmarcado e envia o erro geral da API ao aviso', async () => {
    adicionar.mockReturnValue(
      throwError(() => new HttpErrorResponse({
        status: 400,
        error: { detail: 'Produto indisponível.' },
      })),
    );
    const tela = await RouterTestingHarness.create(rota);
    const botao = botaoFavorito(tela);

    botao.click();
    tela.detectChanges();
    expect(botao.getAttribute('aria-pressed')).toBe('false');
    const aviso = TestBed.inject(AvisoService);
    expect(aviso.mensagem()).toBe('Produto indisponível.');
    expect(aviso.tipo()).toBe('erro');
    expect(tela.routeNativeElement!.querySelector('.formnote[role="alert"]')).toBeNull();
  });
});
